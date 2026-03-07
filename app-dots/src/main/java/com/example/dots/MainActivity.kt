package com.example.dots

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.romb.core.model.BackgroundStyle
import com.example.romb.core.model.GameMode
import com.example.romb.core.model.Player
import com.example.romb.core.model.PlayerColors
import com.example.romb.core.model.VisualSettings
import com.example.dots.online.OnlineScreen
import com.example.romb.core.model.backgroundBrush
import com.example.romb.core.model.colorChoices
import com.example.romb.core.model.defaultSettings
import com.example.romb.ui.theme.CellFill
import com.example.romb.ui.theme.LineEmpty
import com.example.romb.ui.theme.RombTheme
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.MobileAds
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

// directions for adjacency (shared with game logic)
private val neighborOffsets = listOf(
    -1 to -1, -1 to 0, -1 to 1,
    0 to -1, 0 to 1,
    1 to -1, 1 to 0, 1 to 1
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MobileAds.initialize(this)
        setContent { DotsApp() }
    }
}

@Composable
private fun DotsApp() {
    RombTheme {
        var size by remember { mutableStateOf(15) }
        var mode by remember { mutableStateOf(GameMode.PVP) }
        var aiDifficulty by remember { mutableStateOf(AiDifficulty.MEDIUM) }
        var settings by remember { mutableStateOf<VisualSettings>(defaultSettings) }
        var state by remember { mutableStateOf(buildInitialState(size, mode, aiDifficulty)) }
        val bonusText = stringResource(id = R.string.capture_bonus)
        var captureMessage by remember { mutableStateOf<String?>(null) }
        var showSettings by remember { mutableStateOf(false) }
        var showOnline by remember { mutableStateOf(false) }
        var showRules by remember { mutableStateOf(false) }

        if (showOnline) {
            androidx.compose.foundation.layout.Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(brush = backgroundBrush(settings))
            ) {
                OnlineScreen(
                    colors = settings.playerColors,
                    onBack = { showOnline = false }
                )
            }
            return@RombTheme
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(brush = backgroundBrush(settings))
        ) {
            // ── Компактная шапка ────────────────────────────────────────────
            CompactHeader(
                state = state,
                colors = settings.playerColors,
                onReset = { state = buildInitialState(size, mode, aiDifficulty) },
                onShowSettings = { showSettings = true },
                onShowOnline = { showOnline = true },
                onShowRules = { showRules = true }
            )

            // ── Режим игры ──────────────────────────────────────────────────
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(
                    GameMode.PVP to stringResource(id = R.string.mode_pvp),
                    GameMode.VS_AI to stringResource(id = R.string.mode_ai)
                ).forEach { (m, label) ->
                    Button(
                        onClick = { mode = m; state = buildInitialState(size, m, aiDifficulty) },
                        enabled = mode != m,
                        modifier = Modifier.weight(1f)
                    ) { Text(label, fontSize = 12.sp) }
                }
            }

            // ── Размер доски + сложность AI ─────────────────────────────────
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(id = R.string.board_size_label, size),
                    color = Color.White,
                    fontSize = 12.sp,
                    modifier = Modifier.width(72.dp)
                )
                Slider(
                    value = size.toFloat(),
                    onValueChange = {
                        size = it.toInt().coerceIn(10, 40)
                        state = buildInitialState(size, mode, aiDifficulty)
                    },
                    valueRange = 10f..40f,
                    steps = 29,
                    modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(
                        thumbColor = Color.White,
                        activeTrackColor = Color.White,
                        inactiveTrackColor = LineEmpty
                    )
                )
            }

            // ── Сложность AI (только если VS_AI) ────────────────────────────
            if (mode == GameMode.VS_AI) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        AiDifficulty.EASY to R.string.ai_easy,
                        AiDifficulty.MEDIUM to R.string.ai_medium,
                        AiDifficulty.HARD to R.string.ai_hard
                    ).forEach { (level, labelId) ->
                        Button(
                            onClick = { aiDifficulty = level; state = buildInitialState(size, mode, level) },
                            enabled = aiDifficulty != level,
                            modifier = Modifier.weight(1f)
                        ) { Text(stringResource(id = labelId), fontSize = 11.sp) }
                    }
                }
            }

            // ── Завершить партию ────────────────────────────────────────────
            if (!state.finished) {
                androidx.compose.material3.OutlinedButton(
                    onClick = { state = forceFinish(state) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text("Завершить партию", fontSize = 12.sp)
                }
            }

            // ── Игровое поле занимает весь остаток экрана ───────────────────
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp)
            ) {
                Board(
                    state = state,
                    colors = settings.playerColors,
                    modifier = Modifier
                        .fillMaxSize()
                        .border(1.dp, Color.White.copy(alpha = 0.15f), RoundedCornerShape(8.dp)),
                    onPlaceDot = { r, c ->
                        val next = placeDot(state, r, c)
                        if (next !== state) {
                            if (next.bonusTurn) {
                                captureMessage = bonusText
                                state = next
                            } else {
                                state = endTurn(next)
                            }
                        }
                    }
                )
                // Оверлей: бонусный ход
                captureMessage?.let { msg ->
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 8.dp)
                            .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(20.dp))
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                    ) {
                        Text(text = msg, color = Color.Yellow, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                    LaunchedEffect(msg) { delay(1200); captureMessage = null }
                }
                // Оверлей: победитель
                if (state.finished) {
                    val p1Score = state.areaScore[Player.P1] ?: 0
                    val p2Score = state.areaScore[Player.P2] ?: 0
                    val winnerColor = when {
                        p1Score > p2Score -> settings.playerColors.p1
                        p2Score > p1Score -> settings.playerColors.p2
                        else -> null
                    }
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .background(Color.Black.copy(alpha = 0.75f), RoundedCornerShape(16.dp))
                            .padding(24.dp)
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (winnerColor != null) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .background(winnerColor, CircleShape)
                                )
                                Text(
                                    text = "Победитель!",
                                    color = winnerColor,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 20.sp
                                )
                            } else {
                                Text(
                                    text = "Ничья!",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 20.sp
                                )
                            }
                            Text(
                                text = "${p1Score} — ${p2Score}",
                                color = Color.White.copy(alpha = 0.85f),
                                fontSize = 16.sp
                            )
                            Button(onClick = { state = buildInitialState(size, mode, aiDifficulty) }) {
                                Text("Новая игра")
                            }
                        }
                    }
                }
            }

            BannerAd(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
            )
        }

        if (showRules) { RulesDialog(onDismiss = { showRules = false }) }

        if (showSettings) {
            SettingsDialog(
                current = settings,
                onDismiss = { showSettings = false },
                onApply = { newSettings ->
                    settings = newSettings
                    showSettings = false
                }
            )
        }
    }
}

@Composable
private fun CompactHeader(
    state: DotsState,
    colors: PlayerColors,
    onReset: () -> Unit,
    onShowSettings: () -> Unit,
    onShowOnline: () -> Unit,
    onShowRules: () -> Unit
) {
    val currentColor = colors.forPlayer(state.current)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Цветная точка текущего игрока
        Box(modifier = Modifier.size(14.dp).background(currentColor, CircleShape))
        Spacer(Modifier.width(6.dp))
        // Счёт
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Box(Modifier.size(10.dp).background(colors.p1, CircleShape))
            Text("${state.areaScore[Player.P1] ?: 0}", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.width(4.dp))
            Box(Modifier.size(10.dp).background(colors.p2, CircleShape))
            Text("${state.areaScore[Player.P2] ?: 0}", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
        if (state.bonusTurn) {
            Spacer(Modifier.width(4.dp))
            Text("+", color = Color.Yellow, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.weight(1f))
        // Правила
        IconButton(onClick = onShowRules, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Default.Info, contentDescription = "Правила", tint = Color.White, modifier = Modifier.size(20.dp))
        }
        IconButton(onClick = onShowOnline, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Default.Wifi, contentDescription = "Онлайн", tint = Color.White, modifier = Modifier.size(20.dp))
        }
        IconButton(onClick = onShowSettings, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Default.Settings, contentDescription = stringResource(id = R.string.settings), tint = Color.White, modifier = Modifier.size(20.dp))
        }
        IconButton(onClick = onReset, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Default.Refresh, contentDescription = stringResource(id = R.string.start_game), tint = Color.White, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
internal fun Board(
    state: DotsState,
    colors: PlayerColors,
    modifier: Modifier = Modifier,
    onPlaceDot: (Int, Int) -> Unit
) {
    BoxWithConstraints(modifier = modifier) {
        val side = if (maxWidth < maxHeight) maxWidth else maxHeight
        val step = side / (state.size + 1)
        val offset = step
        val density = LocalDensity.current
        val stepPx = with(density) { step.toPx() }
        val offsetPx = with(density) { offset.toPx() }
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(state) {
                    detectTapGestures { offsetTap ->
                        val r = ((offsetTap.y - offsetPx) / stepPx).roundToInt().coerceIn(0, state.size - 1)
                        val c = ((offsetTap.x - offsetPx) / stepPx).roundToInt().coerceIn(0, state.size - 1)
                        onPlaceDot(r, c)
                    }
                }
        ) {
            drawGrid(state, offset, step)
            drawTerritory(state, colors, offset, step)
            drawConnections(state, colors, offset, step)
            drawTerritoryBorders(state, colors, offset, step)
            drawDots(state, colors, offset, step)
        }
    }
}

private fun DrawScope.drawGrid(state: DotsState, offset: Dp, step: Dp) {
    val stepPx = step.toPx()
    val offsetPx = offset.toPx()
    val maxX = offsetPx + (state.size - 1) * stepPx
    val maxY = offsetPx + (state.size - 1) * stepPx

    for (i in 0 until state.size) {
        val y = offsetPx + i * stepPx
        drawLine(color = LineEmpty.copy(alpha = 0.4f), start = Offset(offsetPx, y), end = Offset(maxX, y))
        val x = offsetPx + i * stepPx
        drawLine(color = LineEmpty.copy(alpha = 0.4f), start = Offset(x, offsetPx), end = Offset(x, maxY))
    }
}

private fun DrawScope.drawDots(state: DotsState, colors: PlayerColors, offset: Dp, step: Dp) {
    val stepPx = step.toPx()
    val offsetPx = offset.toPx()
    for (r in 0 until state.size) {
        for (c in 0 until state.size) {
            val owner = state.nodes[r][c]
            val center = Offset(offsetPx + c * stepPx, offsetPx + r * stepPx)
            val color = when (owner) {
                Player.P1 -> colors.p1
                Player.P2 -> colors.p2
                null -> CellFill
            }
            val radius = when (owner) {
                null -> stepPx * 0.08f
                else -> stepPx * 0.18f
            }
            drawCircle(color = color, radius = radius, center = center)
        }
    }
}

private fun DrawScope.drawConnections(state: DotsState, colors: PlayerColors, offset: Dp, step: Dp) {
    val stepPx = step.toPx()
    val offsetPx = offset.toPx()
    val stroke = stepPx * 0.09f

    for (r in 0 until state.size) {
        for (c in 0 until state.size) {
            neighborOffsets.forEachIndexed { dirIdx, (dr, dc) ->
                val edgeOwner = state.edges[r][c][dirIdx] ?: return@forEachIndexed
                val nr = r + dr
                val nc = c + dc
                if (nr !in 0 until state.size || nc !in 0 until state.size) return@forEachIndexed
                // draw each edge once
                if (nr < r || (nr == r && nc < c)) return@forEachIndexed
                if (state.nodes[r][c] != edgeOwner || state.nodes[nr][nc] != edgeOwner) return@forEachIndexed

                val start = Offset(offsetPx + c * stepPx, offsetPx + r * stepPx)
                val end = Offset(offsetPx + nc * stepPx, offsetPx + nr * stepPx)
                drawLine(
                    color = colors.forPlayer(edgeOwner).copy(alpha = 0.9f),
                    start = start,
                    end = end,
                    strokeWidth = stroke
                )
            }
        }
    }
}

private fun DrawScope.drawTerritory(state: DotsState, colors: PlayerColors, offset: Dp, step: Dp) {
    val stepPx = step.toPx()
    val offsetPx = offset.toPx()
    val cell = stepPx * 0.6f
    for (r in 0 until state.size) {
        for (c in 0 until state.size) {
            when (state.territory[r][c]) {
                Player.P1 -> drawRect(
                    color = colors.p1.copy(alpha = 0.25f),
                    topLeft = Offset(offsetPx + c * stepPx - cell / 2, offsetPx + r * stepPx - cell / 2),
                    size = androidx.compose.ui.geometry.Size(cell, cell)
                )
                Player.P2 -> drawRect(
                    color = colors.p2.copy(alpha = 0.25f),
                    topLeft = Offset(offsetPx + c * stepPx - cell / 2, offsetPx + r * stepPx - cell / 2),
                    size = androidx.compose.ui.geometry.Size(cell, cell)
                )
                null -> Unit
            }
        }
    }
}

private fun DrawScope.drawTerritoryBorders(state: DotsState, colors: PlayerColors, offset: Dp, step: Dp) {
    val stepPx = step.toPx()
    val offsetPx = offset.toPx()
    val half = stepPx * 0.35f
    val stroke = stepPx * 0.1f

    for (r in 0 until state.size) {
        for (c in 0 until state.size) {
            val owner = state.territory[r][c] ?: continue
            val center = Offset(offsetPx + c * stepPx, offsetPx + r * stepPx)
            val topLeft = center + Offset(-half, -half)
            val topRight = center + Offset(half, -half)
            val bottomLeft = center + Offset(-half, half)
            val bottomRight = center + Offset(half, half)

            val neighborSame = { nr: Int, nc: Int ->
                nr in 0 until state.size && nc in 0 until state.size && state.territory[nr][nc] == owner
            }

            if (!neighborSame(r - 1, c)) {
                drawLine(color = colors.forPlayer(owner), start = topLeft, end = topRight, strokeWidth = stroke)
            }
            if (!neighborSame(r + 1, c)) {
                drawLine(color = colors.forPlayer(owner), start = bottomLeft, end = bottomRight, strokeWidth = stroke)
            }
            if (!neighborSame(r, c - 1)) {
                drawLine(color = colors.forPlayer(owner), start = topLeft, end = bottomLeft, strokeWidth = stroke)
            }
            if (!neighborSame(r, c + 1)) {
                drawLine(color = colors.forPlayer(owner), start = topRight, end = bottomRight, strokeWidth = stroke)
            }
        }
    }
}

@Composable
private fun BannerAd(modifier: Modifier = Modifier, adUnitId: String = "ca-app-pub-3940256099942544/6300978111") {
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            AdView(ctx).apply {
                setAdSize(AdSize.BANNER)
                this.adUnitId = adUnitId
                loadAd(AdRequest.Builder().build())
            }
        }
    )
}

@Composable
private fun SettingsDialog(
    current: VisualSettings,
    onDismiss: () -> Unit,
    onApply: (VisualSettings) -> Unit
) {
    var draft by remember { mutableStateOf(current) }

    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(id = R.string.settings)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(text = stringResource(id = R.string.color_p1), fontWeight = FontWeight.SemiBold)
                ColorRow(selected = draft.playerColors.p1) { chosen ->
                    draft = draft.copy(playerColors = draft.playerColors.copy(p1 = chosen))
                }
                Text(text = stringResource(id = R.string.color_p2), fontWeight = FontWeight.SemiBold)
                ColorRow(selected = draft.playerColors.p2) { chosen ->
                    draft = draft.copy(playerColors = draft.playerColors.copy(p2 = chosen))
                }
                androidx.compose.material3.HorizontalDivider()
                Text("Фон поля", fontWeight = FontWeight.SemiBold)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    listOf(
                        BackgroundStyle.NEON   to "Неон",
                        BackgroundStyle.SUNSET to "Закат",
                        BackgroundStyle.FOREST to "Лес",
                        BackgroundStyle.DEEP   to "Море"
                    ).forEach { (style, label) ->
                        Button(
                            onClick = { draft = draft.copy(background = style) },
                            enabled = draft.background != style,
                            modifier = Modifier.weight(1f)
                        ) { Text(label, fontSize = 10.sp) }
                    }
                }
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = { onApply(draft) }) {
                Text(text = stringResource(id = R.string.apply))
            }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss) {
                Text(text = stringResource(id = R.string.cancel))
            }
        }
    )
}

@Composable
private fun RulesDialog(onDismiss: () -> Unit) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Правила игры", fontWeight = FontWeight.Bold) },
        text = {
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        RuleSection("Цель",
                            "Получить наибольшую захваченную территорию, окружив точки соперника.")
                        RuleSection("Ход",
                            "Игроки ходят по очереди. За один ход можно поставить одну точку своего цвета на любое свободное пересечение линий. Нельзя ставить точку туда, где уже стоит другая точка или внутрь чужой захваченной территории.")
                        RuleSection("Захват территории",
                            "Когда точки игрока полностью окружают зону с точками соперника, эта зона захватывается. Точки соперника внутри убираются с поля. Окружение работает по 8 направлениям — в том числе по диагонали.")
                        RuleSection("Бонусный ход",
                            "При захвате игрок получает дополнительный ход — можно поставить ещё одну точку сразу.")
                        RuleSection("Защита краеж (заземление)",
                            "Точки соперника, которые соприкасаются с краем поля, захватить нельзя — они ‘заземлены’.")
                        RuleSection("Окончание игры",
                            "Игра заканчивается, когда на поле не остаётся свободных клеток. Побеждает тот, кто захватил больше территории.")
                    }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss) {
                Text("Понятно")
            }
        }
    )
}

@Composable
private fun RuleSection(title: String, text: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        Text(text, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ColorRow(selected: Color, onSelect: (Color) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        colorChoices.forEach { color ->
            ColorSwatch(color = color, selected = selected == color) { onSelect(color) }
        }
    }
}

@Composable
private fun ColorSwatch(color: Color, selected: Boolean, onClick: () -> Unit) {
    androidx.compose.foundation.Canvas(
        modifier = Modifier
            .size(32.dp)
            .background(color, RoundedCornerShape(16.dp))
            .border(
                width = if (selected) 2.dp else 0.dp,
                color = if (selected) Color.White else Color.Transparent,
                shape = RoundedCornerShape(16.dp)
            )
            .pointerInput(Unit) { detectTapGestures { onClick() } }
    ) {}
}
