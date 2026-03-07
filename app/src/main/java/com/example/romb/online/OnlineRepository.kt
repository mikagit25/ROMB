package com.example.romb.online

import com.example.romb.EdgeKey
import com.example.romb.GameState
import com.example.romb.NodeId
import com.example.romb.buildInitialState
import com.example.romb.core.model.GameMode
import com.example.romb.core.model.Player
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.ktx.auth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.ktx.firestore
import com.google.firebase.firestore.ktx.snapshots
import com.google.firebase.ktx.Firebase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Minimal Firestore repository for turn-based online sync. */
class OnlineRepository {
    private val firestore = Firebase.firestore
    private val auth = Firebase.auth

    suspend fun ensureUser(): FirebaseUser {
        val current = auth.currentUser
        if (current != null) return current
        return auth.signInAnonymously().await().user
            ?: error("Failed to sign in anonymously")
    }

    suspend fun createGame(initial: GameState): OnlineSession {
        val user = ensureUser()
        val saved = initial.toSaved()
        val doc = firestore.collection(COLLECTION).document()
        val version = 1L
        doc.set(
            mapOf(
                "version" to version,
                "state" to json.encodeToString(saved),
                "hostUid" to user.uid,
                "guestUid" to null,
                "updatedAt" to FieldValue.serverTimestamp(),
                "mode" to initial.mode.name,
                "size" to initial.size
            )
        ).await()
        return OnlineSession(gameId = doc.id, uid = user.uid, isHost = true, version = version)
    }

    suspend fun joinGame(gameId: String): OnlineSession {
        val user = ensureUser()
        val doc = firestore.collection(COLLECTION).document(gameId)
        firestore.runTransaction { tx ->
            val snap = tx.get(doc)
            if (!snap.exists()) throw IllegalStateException("Game not found")
            val hostUid = snap.getString("hostUid")
            val guestUid = snap.getString("guestUid")
            if (guestUid == null && hostUid != user.uid) {
                tx.update(doc, mapOf("guestUid" to user.uid, "updatedAt" to FieldValue.serverTimestamp()))
            }
        }.await()
        val version = doc.get().await().getLong("version") ?: 1L
        return OnlineSession(gameId = gameId, uid = user.uid, isHost = false, version = version)
    }

    fun listenGame(gameId: String): Flow<RemoteGame> {
        val doc = firestore.collection(COLLECTION).document(gameId)
        return doc.snapshots().map { snap ->
            val stateJson = snap.getString("state") ?: error("Missing state")
            val version = snap.getLong("version") ?: 0L
            val hostUid = snap.getString("hostUid")
            val guestUid = snap.getString("guestUid")
            val modeName = snap.getString("mode") ?: GameMode.PVP.name
            val size = (snap.getLong("size") ?: 4L).toInt()
            RemoteGame(
                gameId = snap.id,
                state = json.decodeFromString<SavedGame>(stateJson).toGameState(),
                version = version,
                hostUid = hostUid,
                guestUid = guestUid,
                mode = runCatching { GameMode.valueOf(modeName) }.getOrDefault(GameMode.PVP),
                size = size
            )
        }
    }

    suspend fun pushState(session: OnlineSession, state: GameState): Long {
        val saved = state.toSaved()
        val doc = firestore.collection(COLLECTION).document(session.gameId)
        return firestore.runTransaction { tx ->
            val snap = tx.get(doc)
            val currentVersion = snap.getLong("version") ?: 0L
            val nextVersion = currentVersion + 1
            tx.update(
                doc,
                mapOf(
                    "version" to nextVersion,
                    "state" to json.encodeToString(saved),
                    "updatedAt" to FieldValue.serverTimestamp(),
                    "mode" to state.mode.name,
                    "size" to state.size
                )
            )
            nextVersion
        }.await()
    }

    companion object {
        private const val COLLECTION = "games"
    }
}

@Serializable
private data class SavedEdge(val aR: Int, val aC: Int, val bR: Int, val bC: Int, val owner: String)

@Serializable
private data class SavedGame(
    val size: Int,
    val mode: String,
    val current: String,
    val edges: List<SavedEdge>,
    val cellOwners: List<String?>,
    val finished: Boolean
)

private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

private fun edgeOf(a: NodeId, b: NodeId): EdgeKey = if (a < b) EdgeKey(a, b) else EdgeKey(b, a)

private fun GameState.toSaved(): SavedGame {
    val edges = edgeOwners.mapNotNull { (key, owner) ->
        owner?.let { SavedEdge(key.a.r, key.a.c, key.b.r, key.b.c, it.name) }
    }
    val cellOwners = cells.map { it.owner?.name }
    return SavedGame(
        size = size,
        mode = mode.name,
        current = current.name,
        edges = edges,
        cellOwners = cellOwners,
        finished = finished
    )
}

private fun SavedGame.toGameState(): GameState {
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

data class OnlineSession(
    val gameId: String,
    val uid: String,
    val isHost: Boolean,
    val version: Long
)

data class RemoteGame(
    val gameId: String,
    val state: GameState,
    val version: Long,
    val hostUid: String?,
    val guestUid: String?,
    val mode: GameMode,
    val size: Int
)
