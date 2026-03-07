package com.example.romb.online

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.romb.EdgeKey
import com.example.romb.GameState
import com.example.romb.buildInitialState
import com.example.romb.core.model.GameMode
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException

const val MIN_BOARD_SIZE = 3
const val MAX_BOARD_SIZE = 7

data class OnlineUiState(
    val boardSize: Int = 4,
    val gameIdInput: String = "",
    val activeGameId: String? = null,
    val snapshot: RemoteGameSnapshot? = null,
    val loading: Boolean = false,
    val error: String? = null,
    val myRole: PlayerRole? = null,
    val myUid: String? = null,
    val isCreator: Boolean = false,
    val offline: Boolean = false
)

class OnlineGameViewModel(
    private val repository: OnlineGameRepository = OnlineGameRepository()
) : ViewModel() {

    private val _uiState = MutableStateFlow(OnlineUiState())
    val uiState: StateFlow<OnlineUiState> = _uiState

    private var listener: ListenerRegistration? = null

    init {
        viewModelScope.launch {
            runCatching { repository.currentUserId() }
                .onSuccess { uid -> _uiState.update { it.copy(myUid = uid, offline = false) } }
                .onFailure { err ->
                    _uiState.update { it.copy(error = err.message ?: "Offline", offline = isOfflineError(err)) }
                }
        }
    }

    fun setBoardSize(size: Int) {
        _uiState.update { it.copy(boardSize = size.coerceIn(MIN_BOARD_SIZE, MAX_BOARD_SIZE)) }
    }

    fun setGameIdInput(value: String) {
        _uiState.update { it.copy(gameIdInput = value.trim(), error = null) }
    }

    fun clearError() {
        _uiState.update { it.copy(error = null) }
    }

    fun leaveGame() {
        listener?.remove()
        listener = null
        _uiState.update {
            it.copy(
                activeGameId = null,
                snapshot = null,
                myRole = null,
                isCreator = false,
                loading = false,
                error = null
            )
        }
    }

    fun createGame() {
        viewModelScope.launch {
            val size = _uiState.value.boardSize
            _uiState.update { it.copy(loading = true, error = null, offline = false) }
            val initial = buildInitialState(size, GameMode.PVP)
            runCatching { repository.createGame(initial) }
                .onSuccess { snapshot ->
                    _uiState.update {
                        it.copy(
                            activeGameId = snapshot.gameId,
                            snapshot = snapshot,
                            isCreator = true,
                            loading = false,
                            offline = false
                        )
                    }
                    startListening(snapshot.gameId)
                }
                .onFailure { e ->
                    _uiState.update {
                        it.copy(
                            loading = false,
                            error = e.message ?: "Failed to create game",
                            offline = isOfflineError(e)
                        )
                    }
                }
        }
    }

    fun joinGame() {
        val requestedId = _uiState.value.gameIdInput.ifBlank { _uiState.value.activeGameId } ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(loading = true, error = null, offline = false) }
            runCatching { repository.joinGame(requestedId) }
                .onSuccess { snapshot ->
                    if (snapshot == null) {
                        _uiState.update { it.copy(loading = false, error = "Game not found") }
                    } else {
                        _uiState.update {
                            it.copy(
                                activeGameId = snapshot.gameId,
                                snapshot = snapshot,
                                isCreator = false,
                                loading = false,
                                offline = false
                            )
                        }
                        startListening(snapshot.gameId)
                    }
                }
                .onFailure { e ->
                    _uiState.update {
                        it.copy(
                            loading = false,
                            error = e.message ?: "Failed to join game",
                            offline = isOfflineError(e)
                        )
                    }
                }
        }
    }

    fun submitMove(edge: EdgeKey) {
        val gameId = _uiState.value.activeGameId ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(error = null, offline = false) }
            when (val result = repository.submitMove(gameId, edge)) {
                is MoveResult.Success -> {
                    _uiState.update { it.copy(snapshot = result.snapshot, offline = false) }
                }
                MoveResult.NotYourTurn -> _uiState.update { it.copy(error = "Not your turn") }
                MoveResult.EdgeTaken -> _uiState.update { it.copy(error = "Edge already taken") }
                MoveResult.GameMissing -> _uiState.update { it.copy(error = "Game missing") }
                MoveResult.Conflict -> _uiState.update { it.copy(error = "Conflict, try again") }
                is MoveResult.Error -> _uiState.update {
                    it.copy(
                        error = result.throwable.message ?: "Move failed",
                        offline = isOfflineError(result.throwable)
                    )
                }
            }
        }
    }

    private fun startListening(gameId: String) {
        listener?.remove()
        listener = repository.listenGame(
            gameId,
            onSnapshot = { snap ->
                viewModelScope.launch {
                    applySnapshot(snap)
                }
            },
            onError = { err -> _uiState.update { it.copy(error = err.message ?: "Connection error", offline = isOfflineError(err)) } }
        )
    }

    private suspend fun applySnapshot(snapshot: RemoteGameSnapshot) {
        val uid = _uiState.value.myUid ?: runCatching { repository.currentUserId() }
            .onSuccess { fetched ->
                _uiState.update { state -> state.copy(myUid = fetched, offline = false) }
            }
            .onFailure { err ->
                _uiState.update { state -> state.copy(error = err.message ?: "Connection error", offline = isOfflineError(err)) }
            }
            .getOrNull()
            ?: return
        val myRole = snapshot.players.entries.firstOrNull { it.value == uid }?.key
        _uiState.update {
            it.copy(
                snapshot = snapshot,
                activeGameId = snapshot.gameId,
                myRole = myRole,
                loading = false,
                error = null,
                offline = false
            )
        }
    }

    private fun isOfflineError(throwable: Throwable): Boolean =
        throwable is FirebaseNetworkException || throwable is IOException

    override fun onCleared() {
        listener?.remove()
        super.onCleared()
    }
}
