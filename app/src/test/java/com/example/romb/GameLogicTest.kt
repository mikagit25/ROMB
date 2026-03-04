package com.example.romb

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class GameLogicTest {

    @Test
    fun `playEdge switches player when no capture`() {
        val state = buildInitialState(3, GameMode.PVP)
        val edge = state.cells.first().edges.first()
        val next = playEdge(state, edge)
        assertEquals(Player.P2, next.current)
    }

    @Test
    fun `capturing a cell grants extra turn and score`() {
        val initial = buildInitialState(3, GameMode.PVP)
        val cell = initial.cells.first()
        var state = initial
        // Claim three sides without closing the cell
        cell.edges.take(3).forEach { edge -> state = playEdge(state, edge) }
        val beforePlayer = state.current
        val beforeScore = state.scores[beforePlayer] ?: 0

        val closingEdge = cell.edges.last()
        val after = playEdge(state, closingEdge)

        assertEquals("Player keeps turn after capture", beforePlayer, after.current)
        assertEquals("Score increments on capture", beforeScore + 1, after.scores[beforePlayer])
    }

    @Test
    fun `playing occupied edge has no effect`() {
        val state = buildInitialState(3, GameMode.PVP)
        val edge = state.cells.first().edges.first()
        val once = playEdge(state, edge)
        val twice = playEdge(once, edge)
        assertEquals(once, twice)
    }

    @Test
    fun `ai returns an available move`() {
        val state = buildInitialState(3, GameMode.VS_AI)
        val move = chooseAiMove(state)
        assertNotNull(move)
    }
}
