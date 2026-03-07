package com.example.romb.core.model

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.example.romb.ui.theme.IndigoPrimary
import com.example.romb.ui.theme.IndigoSecondary

enum class Player(val label: String) {
    P1("X"),
    P2("O");

    fun other(): Player = if (this == P1) P2 else P1
}

enum class GameMode { PVP, VS_AI }

data class PlayerColors(val p1: Color, val p2: Color) {
    fun forPlayer(player: Player): Color = if (player == Player.P1) p1 else p2
}

enum class BackgroundStyle { NEON, SUNSET, FOREST, DEEP }

data class VisualSettings(
    val background: BackgroundStyle,
    val playerColors: PlayerColors,
    val soundEnabled: Boolean,
    val effectsEnabled: Boolean
)

val defaultSettings = VisualSettings(
    background = BackgroundStyle.NEON,
    playerColors = PlayerColors(p1 = IndigoSecondary, p2 = IndigoPrimary),
    soundEnabled = true,
    effectsEnabled = true
)

val colorChoices = listOf(
    Color(0xFF8BC34A), // green
    Color(0xFFE91E63), // pink
    Color(0xFF3F51B5), // indigo
    Color(0xFFFF9800), // orange
    Color(0xFF00BCD4), // cyan
    Color(0xFFFDD835)  // yellow
)

fun backgroundBrush(settings: VisualSettings): Brush = when (settings.background) {
    BackgroundStyle.NEON -> Brush.verticalGradient(
        listOf(Color(0xFF0B1224), Color(0xFF141E3A), Color(0xFF0C1833))
    )
    BackgroundStyle.SUNSET -> Brush.verticalGradient(
        listOf(Color(0xFF2B0B3A), Color(0xFF7A2E52), Color(0xFFF4A261))
    )
    BackgroundStyle.FOREST -> Brush.verticalGradient(
        listOf(Color(0xFF0B1C18), Color(0xFF0F3B2F), Color(0xFF144D35))
    )
    BackgroundStyle.DEEP -> Brush.verticalGradient(
        listOf(Color(0xFF040404), Color(0xFF0F0F0F), Color(0xFF040404))
    )
}
