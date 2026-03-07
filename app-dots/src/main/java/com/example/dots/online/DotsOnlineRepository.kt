package com.example.dots.online

import com.example.dots.AiDifficulty
import com.example.dots.DotsState
import com.example.dots.buildInitialState
import com.example.dots.placeDot
import com.example.romb.core.model.GameMode
import com.example.romb.core.model.Player
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
private const val COLLECTION = "dots_games"

enum class PlayerRole { P1, P2 }

// ── Сетевое представление состояния ──────────────────────────────────────────

@Serializable
data class NetDots(
    val size: Int,
    /** flat size*size: "" / "P1" / "P2" */
    val nodes: List<String>,
    /** flat size*size: "" / "P1" / "P2" */
    val territory: List<String>,
    val current: String,
    val areaP1: Int,
    val areaP2: Int,
    val capturedP1: Int,
    val capturedP2: Int,
    val bonusTurn: Boolean,
    val finished: Boolean
)

@Serializable
data class NetDotsMove(val r: Int, val c: Int)

// ── Снапшот удалённой игры ────────────────────────────────────────────────────

data class DotsRemoteSnapshot(
    val gameId: String,
    val state: DotsState,
    val currentTurn: PlayerRole,
    val players: Map<PlayerRole, String>,
    val version: Long
)

// ── Результаты хода ───────────────────────────────────────────────────────────

sealed interface DotsMoveResult {
    data class Success(val snapshot: DotsRemoteSnapshot) : DotsMoveResult
    object NotYourTurn : DotsMoveResult
    object CellTaken : DotsMoveResult
    object GameMissing : DotsMoveResult
    data class Error(val throwable: Throwable) : DotsMoveResult
}

// ── Репозиторий ───────────────────────────────────────────────────────────────

class DotsOnlineRepository(
    private val auth: FirebaseAuth = FirebaseAuth.getInstance(),
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance()
) {

    suspend fun currentUserId(): String {
        val existing = auth.currentUser
        if (existing != null) return existing.uid
        val result = auth.signInAnonymously().await()
        return result.user?.uid ?: error("Auth failed")
    }

    suspend fun createGame(size: Int): DotsRemoteSnapshot {
        val uid = currentUserId()
        val initial = buildInitialState(size, GameMode.PVP)
        val docRef = db.collection(COLLECTION).document()
        val data = mapOf(
            "state" to json.encodeToString(initial.toNet()),
            "currentTurn" to PlayerRole.P1.name,
            "players" to mapOf(PlayerRole.P1.name to uid),
            "version" to 0L,
            "size" to size,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        docRef.set(data).await()
        return DotsRemoteSnapshot(
            gameId = docRef.id,
            state = initial,
            currentTurn = PlayerRole.P1,
            players = mapOf(PlayerRole.P1 to uid),
            version = 0L
        )
    }

    suspend fun joinGame(gameId: String): DotsRemoteSnapshot? {
        val uid = currentUserId()
        val docRef = db.collection(COLLECTION).document(gameId)
        var snap: DotsRemoteSnapshot? = null
        db.runTransaction { tx ->
            val doc = tx.get(docRef)
            if (!doc.exists()) return@runTransaction
            val playersMap = doc.get("players") as? Map<*, *> ?: emptyMap<String, String>()
            val p1 = playersMap[PlayerRole.P1.name] as? String
            val p2 = playersMap[PlayerRole.P2.name] as? String
            val updated = buildMap<String, String> {
                when {
                    p1 == null -> put(PlayerRole.P1.name, uid)
                    p2 == null && p1 != uid -> { put(PlayerRole.P1.name, p1); put(PlayerRole.P2.name, uid) }
                    else -> { p1?.let { put(PlayerRole.P1.name, it) }; p2?.let { put(PlayerRole.P2.name, it) } }
                }
            }
            if (updated != playersMap) tx.update(docRef, "players", updated)
            val stateJson = doc.getString("state") ?: return@runTransaction
            val turn = doc.getString("currentTurn") ?: PlayerRole.P1.name
            val version = doc.getLong("version") ?: 0L
            val state = runCatching { json.decodeFromString(NetDots.serializer(), stateJson).toDotsState() }.getOrNull() ?: return@runTransaction
            snap = DotsRemoteSnapshot(
                gameId = gameId,
                state = state,
                currentTurn = PlayerRole.valueOf(turn),
                players = updated.mapKeys { PlayerRole.valueOf(it.key) },
                version = version
            )
        }.await()
        return snap
    }

    fun listenGame(
        gameId: String,
        onSnapshot: (DotsRemoteSnapshot) -> Unit,
        onError: (Throwable) -> Unit
    ): ListenerRegistration {
        return db.collection(COLLECTION).document(gameId)
            .addSnapshotListener { doc, err ->
                if (err != null) { onError(err); return@addSnapshotListener }
                if (doc == null || !doc.exists()) return@addSnapshotListener
                val playersMap = (doc.get("players") as? Map<*, *>)
                    ?.mapNotNull { (k, v) ->
                        val role = runCatching { PlayerRole.valueOf(k as String) }.getOrNull()
                        val uid = v as? String
                        if (role != null && uid != null) role to uid else null
                    }?.toMap() ?: emptyMap()
                val stateJson = doc.getString("state") ?: return@addSnapshotListener
                val turn = doc.getString("currentTurn") ?: PlayerRole.P1.name
                val version = doc.getLong("version") ?: 0L
                val state = runCatching { json.decodeFromString(NetDots.serializer(), stateJson).toDotsState() }.getOrNull() ?: return@addSnapshotListener
                onSnapshot(DotsRemoteSnapshot(gameId, state, PlayerRole.valueOf(turn), playersMap, version))
            }
    }

    suspend fun submitMove(gameId: String, r: Int, c: Int): DotsMoveResult {
        val uid = currentUserId()
        val docRef = db.collection(COLLECTION).document(gameId)
        return try {
            val result = db.runTransaction { tx ->
                val doc = tx.get(docRef)
                if (!doc.exists()) return@runTransaction DotsMoveResult.GameMissing
                val playersMap = doc.get("players") as? Map<*, *> ?: emptyMap<String, String>()
                val p1 = playersMap[PlayerRole.P1.name] as? String
                val p2 = playersMap[PlayerRole.P2.name] as? String
                val myRole = when (uid) { p1 -> PlayerRole.P1; p2 -> PlayerRole.P2; else -> null }
                    ?: return@runTransaction DotsMoveResult.NotYourTurn
                val currentTurn = runCatching { PlayerRole.valueOf(doc.getString("currentTurn") ?: "P1") }.getOrDefault(PlayerRole.P1)
                if (currentTurn != myRole) return@runTransaction DotsMoveResult.NotYourTurn
                val stateJson = doc.getString("state") ?: return@runTransaction DotsMoveResult.GameMissing
                val state = runCatching { json.decodeFromString(NetDots.serializer(), stateJson).toDotsState() }.getOrNull()
                    ?: return@runTransaction DotsMoveResult.GameMissing
                if (state.nodes[r][c] != null || state.territory[r][c] != null) return@runTransaction DotsMoveResult.CellTaken

                // Применяем ход
                val afterDot = placeDot(state, r, c)
                // Если не бонусный ход — переключаем игрока
                val finalState = if (!afterDot.bonusTurn) {
                    afterDot.copy(current = afterDot.current.other(), pointPlaced = false, bonusTurn = false)
                } else {
                    afterDot.copy(pointPlaced = false)
                }
                val nextTurn = if (finalState.current == Player.P1) PlayerRole.P1 else PlayerRole.P2
                val version = doc.getLong("version") ?: 0L
                tx.update(docRef, mapOf(
                    "state" to json.encodeToString(finalState.toNet()),
                    "currentTurn" to nextTurn.name,
                    "version" to version + 1,
                    "updatedAt" to FieldValue.serverTimestamp()
                ))
                DotsMoveResult.Success(DotsRemoteSnapshot(
                    gameId = gameId,
                    state = finalState,
                    currentTurn = nextTurn,
                    players = buildMap { p1?.let { put(PlayerRole.P1, it) }; p2?.let { put(PlayerRole.P2, it) } },
                    version = version + 1
                ))
            }.await()
            result
        } catch (e: Exception) {
            DotsMoveResult.Error(e)
        }
    }
}

// ── Сериализация / десериализация ─────────────────────────────────────────────

private fun Player?.toStr() = this?.name ?: ""
private fun String.toPlayer() = if (this == "") null else runCatching { Player.valueOf(this) }.getOrNull()

fun DotsState.toNet(): NetDots {
    val flat = { arr: Array<Array<Player?>> ->
        arr.flatMap { row -> row.map { it.toStr() } }
    }
    return NetDots(
        size = size,
        nodes = flat(nodes),
        territory = flat(territory),
        current = current.name,
        areaP1 = areaScore[Player.P1] ?: 0,
        areaP2 = areaScore[Player.P2] ?: 0,
        capturedP1 = capturedDots[Player.P1] ?: 0,
        capturedP2 = capturedDots[Player.P2] ?: 0,
        bonusTurn = bonusTurn,
        finished = finished
    )
}

fun NetDots.toDotsState(): DotsState {
    val unflatten = { list: List<String> ->
        Array(size) { r -> Array(size) { c -> list.getOrNull(r * size + c)?.toPlayer() } }
    }
    val restoredCurrent = runCatching { Player.valueOf(current) }.getOrDefault(Player.P1)
    return buildInitialState(size, GameMode.PVP, AiDifficulty.MEDIUM).copy(
        nodes = unflatten(nodes),
        territory = unflatten(territory),
        current = restoredCurrent,
        areaScore = mapOf(Player.P1 to areaP1, Player.P2 to areaP2),
        capturedDots = mapOf(Player.P1 to capturedP1, Player.P2 to capturedP2),
        bonusTurn = bonusTurn,
        finished = finished,
        pointPlaced = false
    )
}
