package com.example.dots.online

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException

data class DotsOnlineUiState(
    val boardSize: Int = 15,
    val gameIdInput: String = "",
    val activeGameId: String? = null,
    val snapshot: DotsRemoteSnapshot? = null,
    val loading: Boolean = false,
    val error: String? = null,
    val myRole: PlayerRole? = null,
    val myUid: String? = null,
    val offline: Boolean = false
)

class DotsOnlineViewModel(
    private val repo: DotsOnlineRepository = DotsOnlineRepository()
) : ViewModel() {

    private val _ui = MutableStateFlow(DotsOnlineUiState())
    val ui: StateFlow<DotsOnlineUiState> = _ui

    private var listener: ListenerRegistration? = null

    init {
        viewModelScope.launch {
            runCatching { repo.currentUserId() }
                .onSuccess { uid -> _ui.update { it.copy(myUid = uid) } }
                .onFailure { err -> _ui.update { it.copy(error = err.message, offline = isOffline(err)) } }
        }
    }

    fun setBoardSize(size: Int) = _ui.update { it.copy(boardSize = size.coerceIn(10, 40)) }
    fun setGameIdInput(v: String) = _ui.update { it.copy(gameIdInput = v.trim(), error = null) }
    fun clearError() = _ui.update { it.copy(error = null) }

    fun leaveGame() {
        listener?.remove(); listener = null
        _ui.update { it.copy(activeGameId = null, snapshot = null, myRole = null, loading = false, error = null) }
    }

    fun createGame() {
        viewModelScope.launch {
            _ui.update { it.copy(loading = true, error = null) }
            runCatching { repo.createGame(_ui.value.boardSize) }
                .onSuccess { snap ->
                    _ui.update { it.copy(
                        activeGameId = snap.gameId, snapshot = snap,
                        loading = false, myRole = PlayerRole.P1
                    ) }
                    startListening(snap.gameId)
                }
                .onFailure { e -> _ui.update { it.copy(loading = false, error = e.message, offline = isOffline(e)) } }
        }
    }

    fun joinGame() {
        val id = _ui.value.gameIdInput.ifBlank { _ui.value.activeGameId } ?: return
        viewModelScope.launch {
            _ui.update { it.copy(loading = true, error = null) }
            runCatching { repo.joinGame(id) }
                .onSuccess { snap ->
                    if (snap == null) {
                        _ui.update { it.copy(loading = false, error = "Игра не найдена") }
                    } else {
                        _ui.update { it.copy(
                            activeGameId = snap.gameId, snapshot = snap,
                            loading = false
                        ) }
                        startListening(snap.gameId)
                    }
                }
                .onFailure { e -> _ui.update { it.copy(loading = false, error = e.message, offline = isOffline(e)) } }
        }
    }

    fun submitMove(r: Int, c: Int) {
        val gameId = _ui.value.activeGameId ?: return
        viewModelScope.launch {
            when (val res = repo.submitMove(gameId, r, c)) {
                is DotsMoveResult.Success -> _ui.update { it.copy(snapshot = res.snapshot, error = null) }
                DotsMoveResult.NotYourTurn -> _ui.update { it.copy(error = "Не ваш ход") }
                DotsMoveResult.CellTaken -> _ui.update { it.copy(error = "Клетка занята") }
                DotsMoveResult.GameMissing -> _ui.update { it.copy(error = "Игра не найдена") }
                is DotsMoveResult.Error -> _ui.update { it.copy(error = res.throwable.message, offline = isOffline(res.throwable)) }
            }
        }
    }

    private fun startListening(gameId: String) {
        listener?.remove()
        listener = repo.listenGame(
            gameId,
            onSnapshot = { snap ->
                viewModelScope.launch {
                    val uid = _ui.value.myUid ?: runCatching { repo.currentUserId() }.getOrNull() ?: return@launch
                    val myRole = snap.players.entries.firstOrNull { it.value == uid }?.key
                    _ui.update { it.copy(snapshot = snap, myRole = myRole, loading = false, error = null) }
                }
            },
            onError = { err -> _ui.update { it.copy(error = err.message, offline = isOffline(err)) } }
        )
    }

    private fun isOffline(t: Throwable) = t is IOException

    override fun onCleared() { listener?.remove(); super.onCleared() }
}
