package com.example.dots

import com.example.romb.core.model.GameMode
import com.example.romb.core.model.Player
import kotlin.random.Random

// ── Difficulty ────────────────────────────────────────────────────────────────

enum class AiDifficulty { EASY, MEDIUM, HARD }

// ── State ─────────────────────────────────────────────────────────────────────

/**
 * Полное состояние игры "Точки".
 *
 * nodes[r][c]     = кто поставил точку (P1 / P2 / null)
 * territory[r][c] = чья захваченная территория (P1 / P2 / null)
 * edges           = визуальные рёбра контура захвата (только для отрисовки)
 *
 * bonusTurn = true → текущий игрок только что захватил территорию
 *             и имеет право на дополнительный ход.
 */
data class DotsState(
    val size: Int,
    val nodes: Array<Array<Player?>>,
    val territory: Array<Array<Player?>>,
    val edges: Array<Array<Array<Player?>>>,
    val current: Player = Player.P1,
    val mode: GameMode = GameMode.PVP,
    val aiDifficulty: AiDifficulty = AiDifficulty.MEDIUM,
    val areaScore: Map<Player, Int> = mapOf(Player.P1 to 0, Player.P2 to 0),
    val capturedDots: Map<Player, Int> = mapOf(Player.P1 to 0, Player.P2 to 0),
    val pointPlaced: Boolean = false,
    val bonusTurn: Boolean = false,
    val finished: Boolean = false
)

// ── 8 направлений ─────────────────────────────────────────────────────────────

private val DIRS = listOf(
    -1 to -1, -1 to 0, -1 to 1,
     0 to -1,           0 to 1,
     1 to -1,  1 to 0,  1 to 1
)

private fun dirIdx(dr: Int, dc: Int): Int = DIRS.indexOf(dr to dc)

// ── Инициализация ─────────────────────────────────────────────────────────────

fun buildInitialState(
    size: Int,
    mode: GameMode = GameMode.PVP,
    aiDifficulty: AiDifficulty = AiDifficulty.MEDIUM
): DotsState {
    val sz = size.coerceIn(10, 40)
    return DotsState(
        size = sz,
        nodes = Array(sz) { arrayOfNulls(sz) },
        territory = Array(sz) { arrayOfNulls(sz) },
        edges = Array(sz) { Array(sz) { arrayOfNulls(8) } },
        mode = mode,
        aiDifficulty = aiDifficulty
    )
}

// ── Публичный API ─────────────────────────────────────────────────────────────

fun placeDot(state: DotsState, r: Int, c: Int): DotsState = applyDot(state, r, c)

/**
 * Форсированное завершение партии — победитель определяется по текущим очкам захваченной территории.
 */
fun forceFinish(state: DotsState): DotsState {
    if (state.finished) return state
    return state.copy(finished = true, pointPlaced = false, bonusTurn = false)
}

fun endTurn(state: DotsState): DotsState {
    if (state.finished) return state
    if (!state.pointPlaced) return state
    val next = state.copy(
        current = state.current.other(),
        pointPlaced = false,
        bonusTurn = false
    )
    return if (state.mode == GameMode.VS_AI && next.current == Player.P2 && !next.finished) {
        aiTurn(next)
    } else {
        next
    }
}

// ── Постановка точки + захват ─────────────────────────────────────────────────

private fun applyDot(state: DotsState, r: Int, c: Int): DotsState {
    if (state.finished) return state
    if (state.pointPlaced) return state
    if (r !in 0 until state.size || c !in 0 until state.size) return state
    if (state.nodes[r][c] != null) return state
    if (state.territory[r][c] != null) return state

    val attacker = state.current
    val sz = state.size

    val nodes = state.nodes.map { it.copyOf() }.toTypedArray()
    val territory = state.territory.map { it.copyOf() }.toTypedArray()
    val edges = cloneEdges(state.edges)

    nodes[r][c] = attacker

    val captured = findCaptures(nodes, territory, attacker, sz)

    var dotsCount = 0
    var areaCount = 0

    if (captured.isNotEmpty()) {
        for ((cr, cc) in captured) {
            if (nodes[cr][cc] == attacker.other()) {
                nodes[cr][cc] = null
                dotsCount++
            }
            if (territory[cr][cc] != attacker) {
                territory[cr][cc] = attacker
                areaCount++
            }
        }
        buildPerimeterEdges(nodes, captured, edges, attacker, sz)
    }

    val newArea = state.areaScore.toMutableMap()
    val newCaptured = state.capturedDots.toMutableMap()
    if (areaCount > 0) {
        newArea[attacker] = (newArea[attacker] ?: 0) + areaCount
        newCaptured[attacker] = (newCaptured[attacker] ?: 0) + dotsCount
    }

    val finished = (0 until sz).all { rr ->
        (0 until sz).all { cc -> nodes[rr][cc] != null || territory[rr][cc] != null }
    }

    val gotBonus = areaCount > 0

    return state.copy(
        nodes = nodes,
        territory = territory,
        edges = edges,
        areaScore = newArea,
        capturedDots = newCaptured,
        pointPlaced = !gotBonus,
        bonusTurn = gotBonus,
        finished = finished
    )
}

// ── BFS flood-fill: алгоритм захвата ─────────────────────────────────────────
//
// Правило захвата:
//   Компонент захватывается, если:
//     1) Не касается края доски (edge-защита для «заземлённых» точек)
//     2) Содержит хотя бы одну точку соперника
//
// BFS идёт через: пустые клетки + точки/территорию соперника.
// Стены (непроходимо): точки атакующего + его территория.
// ─────────────────────────────────────────────────────────────────────────────

private fun findCaptures(
    nodes: Array<Array<Player?>>,
    territory: Array<Array<Player?>>,
    attacker: Player,
    sz: Int
): Set<Pair<Int, Int>> {
    val defender = attacker.other()
    val visited = Array(sz) { BooleanArray(sz) }
    val result = mutableSetOf<Pair<Int, Int>>()

    for (startR in 0 until sz) {
        for (startC in 0 until sz) {
            if (visited[startR][startC]) continue
            if (nodes[startR][startC] == attacker) continue
            if (territory[startR][startC] == attacker) continue

            val queue = ArrayDeque<Pair<Int, Int>>()
            val component = mutableListOf<Pair<Int, Int>>()
            var touchesEdge = false
            var hasDefenderDot = false

            visited[startR][startC] = true
            queue.add(startR to startC)

            while (queue.isNotEmpty()) {
                val (cr, cc) = queue.removeFirst()
                component.add(cr to cc)

                if (cr == 0 || cc == 0 || cr == sz - 1 || cc == sz - 1) touchesEdge = true
                if (nodes[cr][cc] == defender) hasDefenderDot = true

                for ((dr, dc) in DIRS) {
                    val nr = cr + dr
                    val nc = cc + dc
                    if (nr !in 0 until sz || nc !in 0 until sz) continue
                    if (visited[nr][nc]) continue
                    // Сосед занят атакующим — стена
                    if (nodes[nr][nc] == attacker) continue
                    if (territory[nr][nc] == attacker) continue
                    // Диагональный шаг: блокируем если оба прямых соседа — точки атакующего.
                    // Это позволяет 4 точкам в крест захватывать центр через диагональные щели.
                    if (dr != 0 && dc != 0) {
                        val side1R = cr + dr; val side1C = cc
                        val side2R = cr;      val side2C = cc + dc
                        val blocked1 = (nodes.getOrNull(side1R)?.getOrNull(side1C) == attacker)
                                    || (territory.getOrNull(side1R)?.getOrNull(side1C) == attacker)
                        val blocked2 = (nodes.getOrNull(side2R)?.getOrNull(side2C) == attacker)
                                    || (territory.getOrNull(side2R)?.getOrNull(side2C) == attacker)
                        if (blocked1 && blocked2) continue
                    }
                    visited[nr][nc] = true
                    queue.add(nr to nc)
                }
            }

            if (!touchesEdge && hasDefenderDot) {
                result.addAll(component)
            }
        }
    }
    return result
}

// ── Визуальные рёбра контура (только для отрисовки) ──────────────────────────

private fun buildPerimeterEdges(
    nodes: Array<Array<Player?>>,
    captured: Set<Pair<Int, Int>>,
    edges: Array<Array<Array<Player?>>>,
    owner: Player,
    sz: Int
) {
    if (captured.isEmpty()) return

    val boundary = mutableSetOf<Pair<Int, Int>>()
    for (r in 0 until sz) {
        for (c in 0 until sz) {
            if (nodes[r][c] != owner) continue
            for ((dr, dc) in DIRS) {
                if ((r + dr to c + dc) in captured) {
                    boundary.add(r to c)
                    break
                }
            }
        }
    }

    for ((r, c) in boundary) {
        DIRS.forEachIndexed { idx, (dr, dc) ->
            val nr = r + dr
            val nc = c + dc
            if ((nr to nc) in boundary) {
                val ridx = dirIdx(-dr, -dc)
                if (edges[r][c][idx] == null) edges[r][c][idx] = owner
                if (ridx >= 0 && edges[nr][nc][ridx] == null) edges[nr][nc][ridx] = owner
            }
        }
    }
}

private fun cloneEdges(src: Array<Array<Array<Player?>>>): Array<Array<Array<Player?>>> =
    Array(src.size) { r -> Array(src[r].size) { c -> src[r][c].copyOf() } }

// ── AI ────────────────────────────────────────────────────────────────────────

private fun aiTurn(state: DotsState): DotsState {
    if (state.finished) return state
    var s = state.copy(current = Player.P2, pointPlaced = false, bonusTurn = false)
    repeat(15) {
        if (s.finished) return@repeat
        s = aiSingleMove(s)
        if (!s.bonusTurn) return@repeat
        s = s.copy(pointPlaced = false, bonusTurn = false)
    }
    return s.copy(current = Player.P1, pointPlaced = false, bonusTurn = false)
}

private fun aiSingleMove(state: DotsState): DotsState {
    val candidates = mutableListOf<Pair<Int, Int>>()
    for (r in 0 until state.size) {
        for (c in 0 until state.size) {
            if (state.nodes[r][c] == null && state.territory[r][c] == null) {
                candidates.add(r to c)
            }
        }
    }
    if (candidates.isEmpty()) return state.copy(finished = true)

    return when (state.aiDifficulty) {
        AiDifficulty.EASY -> {
            val (r, c) = candidates.random(Random)
            applyDot(state, r, c)
        }
        AiDifficulty.MEDIUM, AiDifficulty.HARD -> {
            val pool = if (candidates.size > 120) candidates.shuffled(Random).take(120) else candidates
            var best = -1
            val bestList = mutableListOf<Pair<Int, Int>>()
            for ((r, c) in pool) {
                val gain = simulateCaptureGain(state, r, c)
                when {
                    gain > best -> { best = gain; bestList.clear(); bestList.add(r to c) }
                    gain == best -> bestList.add(r to c)
                }
            }
            val (r, c) = if (best > 0) bestList.random(Random) else candidates.random(Random)
            applyDot(state, r, c)
        }
    }
}

private fun simulateCaptureGain(state: DotsState, r: Int, c: Int): Int {
    val nodes = state.nodes.map { it.copyOf() }.toTypedArray()
    val territory = state.territory.map { it.copyOf() }.toTypedArray()
    nodes[r][c] = state.current
    return findCaptures(nodes, territory, state.current, state.size).size
}
