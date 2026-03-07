package com.example.romb.online

import com.example.romb.EdgeKey
import com.example.romb.GameState
import com.example.romb.NodeId
import com.example.romb.buildInitialState
import com.example.romb.core.model.GameMode
import com.example.romb.core.model.Player
import com.example.romb.playEdge
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
private const val COLLECTION_GAMES = "games"

enum class PlayerRole { P1, P2 }

@Serializable
private data class NetSavedEdge(val aR: Int, val aC: Int, val bR: Int, val bC: Int, val owner: String)

@Serializable
private data class NetSavedGame(
    val size: Int,
    val mode: String,
    val current: String,
    val edges: List<NetSavedEdge>,
    val cellOwners: List<String?>,
    val finished: Boolean
)

data class RemoteGameSnapshot(
    val gameId: String,
    val state: GameState,
    val currentTurn: PlayerRole,
    val players: Map<PlayerRole, String>,
    val version: Long
)

sealed interface MoveResult {
    data class Success(val snapshot: RemoteGameSnapshot) : MoveResult
    object NotYourTurn : MoveResult
    object EdgeTaken : MoveResult
    object GameMissing : MoveResult
    object Conflict : MoveResult
    data class Error(val throwable: Throwable) : MoveResult
}

class OnlineGameRepository(
    private val auth: FirebaseAuth = FirebaseAuth.getInstance(),
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance()
) {

    suspend fun currentUserId(): String = ensureUserUid()

    private suspend fun ensureUserUid(): String {
        val existing = auth.currentUser
        if (existing != null) return existing.uid
        val result = auth.signInAnonymously().await()
        return result.user?.uid ?: error("Anonymous auth failed")
    }

    suspend fun createGame(initial: GameState): RemoteGameSnapshot {
        val uid = ensureUserUid()
        val docRef = firestore.collection(COLLECTION_GAMES).document()
        val saved = initial.toNetSaved()
        val data = mapOf(
            "state" to json.encodeToString(saved),
            "currentTurn" to PlayerRole.P1.name,
            "players" to mapOf(PlayerRole.P1.name to uid),
            "version" to 0L,
            "size" to initial.size,
            "mode" to initial.mode.name,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        docRef.set(data).await()
        return RemoteGameSnapshot(
            gameId = docRef.id,
            state = initial,
            currentTurn = PlayerRole.P1,
            players = mapOf(PlayerRole.P1 to uid),
            version = 0L
        )
    }

    suspend fun joinGame(gameId: String): RemoteGameSnapshot? {
        val uid = ensureUserUid()
        val docRef = firestore.collection(COLLECTION_GAMES).document(gameId)
        var snapshot: RemoteGameSnapshot? = null
        firestore.runTransaction { tx ->
            val snap = tx.get(docRef)
            if (!snap.exists()) return@runTransaction null
            val playersMap = snap.get("players") as? Map<*, *> ?: emptyMap<String, String>()
            val p1 = playersMap[PlayerRole.P1.name] as? String
            val p2 = playersMap[PlayerRole.P2.name] as? String
            val updatedPlayers = buildMap<String, String> {
                when {
                    p1 == null -> put(PlayerRole.P1.name, uid)
                    p2 == null && p1 != uid -> {
                        put(PlayerRole.P1.name, p1)
                        put(PlayerRole.P2.name, uid)
                    }
                    else -> {
                        p1?.let { put(PlayerRole.P1.name, it) }
                        p2?.let { put(PlayerRole.P2.name, it) }
                    }
                }
            }
            if (updatedPlayers != playersMap) {
                tx.update(docRef, "players", updatedPlayers)
            }
            val stateJson = snap.getString("state") ?: return@runTransaction null
            val currentTurn = snap.getString("currentTurn") ?: PlayerRole.P1.name
            val version = snap.getLong("version") ?: 0L
            val state = json.decodeFromString<NetSavedGame>(stateJson).toGameState()
            snapshot = RemoteGameSnapshot(
                gameId = gameId,
                state = state,
                currentTurn = PlayerRole.valueOf(currentTurn),
                players = updatedPlayers.mapKeys { PlayerRole.valueOf(it.key) },
                version = version
            )
            null
        }.await()
        return snapshot
    }

    fun listenGame(gameId: String, onSnapshot: (RemoteGameSnapshot) -> Unit, onError: (Throwable) -> Unit): ListenerRegistration {
        val docRef = firestore.collection(COLLECTION_GAMES).document(gameId)
        return docRef.addSnapshotListener { snap, err ->
            if (err != null) {
                onError(err)
                return@addSnapshotListener
            }
            if (snap == null || !snap.exists()) return@addSnapshotListener
            val playersMap = (snap.get("players") as? Map<*, *>)
                ?.mapNotNull { (k, v) ->
                    val role = runCatching { PlayerRole.valueOf(k as String) }.getOrNull()
                    val uid = v as? String
                    if (role != null && uid != null) role to uid else null
                }?.toMap() ?: emptyMap()
            val stateJson = snap.getString("state") ?: return@addSnapshotListener
            val currentTurn = snap.getString("currentTurn") ?: PlayerRole.P1.name
            val version = snap.getLong("version") ?: 0L
            val state = runCatching { json.decodeFromString<NetSavedGame>(stateJson).toGameState() }.getOrNull() ?: return@addSnapshotListener
            val snapshot = RemoteGameSnapshot(
                gameId = gameId,
                state = state,
                currentTurn = PlayerRole.valueOf(currentTurn),
                players = playersMap,
                version = version
            )
            onSnapshot(snapshot)
        }
    }

    suspend fun submitMove(gameId: String, move: EdgeKey): MoveResult {
        val uid = ensureUserUid()
        val docRef = firestore.collection(COLLECTION_GAMES).document(gameId)
        return try {
            val result = firestore.runTransaction { tx ->
                val snap = tx.get(docRef)
                if (!snap.exists()) return@runTransaction MoveResult.GameMissing
                val playersMap = snap.get("players") as? Map<*, *> ?: emptyMap<String, String>()
                val p1 = playersMap[PlayerRole.P1.name] as? String
                val p2 = playersMap[PlayerRole.P2.name] as? String
                val currentTurnRole = runCatching { PlayerRole.valueOf(snap.getString("currentTurn") ?: PlayerRole.P1.name) }.getOrDefault(PlayerRole.P1)
                val version = snap.getLong("version") ?: 0L

                val myRole = when (uid) {
                    p1 -> PlayerRole.P1
                    p2 -> PlayerRole.P2
                    else -> null
                } ?: return@runTransaction MoveResult.NotYourTurn

                if (currentTurnRole != myRole) return@runTransaction MoveResult.NotYourTurn

                val stateJson = snap.getString("state") ?: return@runTransaction MoveResult.GameMissing
                val state = json.decodeFromString<NetSavedGame>(stateJson).toGameState()

                if (state.edgeOwners[move] != null) return@runTransaction MoveResult.EdgeTaken

                val nextState = playEdge(state, move)
                val nextTurnRole = if (nextState.current == Player.P1) PlayerRole.P1 else PlayerRole.P2

                val updatedDoc = mapOf(
                    "state" to json.encodeToString(nextState.toNetSaved()),
                    "currentTurn" to nextTurnRole.name,
                    "version" to version + 1,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                tx.update(docRef, updatedDoc)

                MoveResult.Success(
                    RemoteGameSnapshot(
                        gameId = gameId,
                        state = nextState,
                        currentTurn = nextTurnRole,
                        players = buildMap {
                            p1?.let { put(PlayerRole.P1, it) }
                            p2?.let { put(PlayerRole.P2, it) }
                        },
                        version = version + 1
                    )
                )
            }.await()
            result
        } catch (e: Exception) {
            MoveResult.Error(e)
        }
    }
}

private fun GameState.toNetSaved(): NetSavedGame {
    val edges = edgeOwners.mapNotNull { (key, owner) ->
        owner?.let { NetSavedEdge(key.a.r, key.a.c, key.b.r, key.b.c, it.name) }
    }
    val cellOwners = cells.map { it.owner?.name }
    return NetSavedGame(
        size = size,
        mode = mode.name,
        current = current.name,
        edges = edges,
        cellOwners = cellOwners,
        finished = finished
    )
}

private fun NetSavedGame.toGameState(): GameState {
    val restoredMode = runCatching { GameMode.valueOf(mode) }.getOrDefault(GameMode.PVP)
    var state = buildInitialState(size, restoredMode)
    val updatedEdges = state.edgeOwners.toMutableMap()
    edges.forEach { e ->
        val key = edgeOf(NodeId(e.aR, e.aC), NodeId(e.bR, e.bC))
        val owner = runCatching { Player.valueOf(e.owner) }.getOrNull()
        if (updatedEdges.containsKey(key)) updatedEdges[key] = owner
    }
    val updatedCells = state.cells.mapIndexed { idx, cell ->
        val ownerName = cellOwners.getOrNull(idx)
        val owner = ownerName?.let { runCatching { Player.valueOf(it) }.getOrNull() }
        if (owner != null) cell.copy(owner = owner) else cell
    }
    val scoreP1 = updatedCells.count { it.owner == Player.P1 }
    val scoreP2 = updatedCells.count { it.owner == Player.P2 }
    val restoredCurrent = runCatching { Player.valueOf(current) }.getOrDefault(Player.P1)
    return state.copy(
        edgeOwners = updatedEdges,
        cells = updatedCells,
        current = restoredCurrent,
        scores = mapOf(Player.P1 to scoreP1, Player.P2 to scoreP2),
        finished = finished
    )
}

private fun edgeOf(a: NodeId, b: NodeId): EdgeKey = if (a < b) EdgeKey(a, b) else EdgeKey(b, a)
