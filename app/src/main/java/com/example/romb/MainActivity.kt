package com.example.romb

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import androidx.compose.ui.unit.sp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.util.fastForEach
import androidx.compose.ui.viewinterop.AndroidView
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.romb.ui.theme.CellFill
import com.example.romb.ui.theme.DeepBackground
import com.example.romb.ui.theme.IndigoPrimary
import com.example.romb.ui.theme.IndigoSecondary
import com.example.romb.ui.theme.LineEmpty
import com.example.romb.ui.theme.RombTheme
import com.example.romb.online.MAX_BOARD_SIZE
import com.example.romb.online.MIN_BOARD_SIZE
import com.example.romb.online.OnlineGameViewModel
import com.example.romb.online.PlayerRole
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
private val Context.dataStore by preferencesDataStore(name = "romb_prefs")

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MobileAds.initialize(this)
        setContent { RombApp() }
    }
}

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

private val defaultSettings = VisualSettings(
    background = BackgroundStyle.NEON,
    playerColors = PlayerColors(p1 = IndigoSecondary, p2 = IndigoPrimary),
    soundEnabled = true,
    effectsEnabled = true
)

private const val TEST_BANNER_AD_UNIT = "ca-app-pub-3940256099942544/6300978111"
private const val TEST_INTERSTITIAL_AD_UNIT = "ca-app-pub-3940256099942544/1033173712"

private val colorChoices = listOf(
    Color(0xFF8BC34A), // green
    Color(0xFFE91E63), // pink
    Color(0xFF3F51B5), // indigo
    Color(0xFFFF9800), // orange
    Color(0xFF00BCD4), // cyan
    Color(0xFFFDD835)  // yellow
)

data class NodeId(val r: Int, val c: Int) : Comparable<NodeId> {
    override fun compareTo(other: NodeId): Int = if (r == other.r) c - other.c else r - other.r
}

data class EdgeKey(val a: NodeId, val b: NodeId) {
    init { require(a != b) { "Edge cannot have identical nodes" } }
}

data class CellState(
    val row: Int,
    val col: Int,
    val edges: List<EdgeKey>,
    val owner: Player? = null
)

data class GameState(
    val size: Int,
    val mode: GameMode,
    val cells: List<CellState>,
    val edgeOwners: Map<EdgeKey, Player?>,
    val edgeToCells: Map<EdgeKey, List<Int>>,
    val current: Player = Player.P1,
    val scores: Map<Player, Int> = mapOf(Player.P1 to 0, Player.P2 to 0),
    val finished: Boolean = false
)

private data class Geometry(
    val nodePositions: Map<NodeId, Offset>,
    val edgeSegments: Map<EdgeKey, Pair<Offset, Offset>>,
    val cellRects: Map<Int, Rect>,
    val step: Float
)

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

private val KEY_SIZE = intPreferencesKey("size")
private val KEY_MODE = stringPreferencesKey("mode")
private val KEY_GAME = stringPreferencesKey("game_state")
private val KEY_BG = stringPreferencesKey("bg_style")
private val KEY_P1_COLOR = intPreferencesKey("p1_color")
private val KEY_P2_COLOR = intPreferencesKey("p2_color")
private val KEY_SOUND = booleanPreferencesKey("sound_enabled")
private val KEY_EFFECTS = booleanPreferencesKey("effects_enabled")

private suspend fun loadSavedGame(context: Context): GameState? {
    val prefs = context.dataStore.data.first()
    val blob = prefs[KEY_GAME] ?: return null
    return runCatching { json.decodeFromString<SavedGame>(blob).toGameState() }.getOrNull()
}

private suspend fun persistGame(context: Context, state: GameState) {
    val saved = state.toSaved()
    context.dataStore.edit { prefs ->
        prefs[KEY_SIZE] = state.size
        prefs[KEY_MODE] = state.mode.name
        prefs[KEY_GAME] = json.encodeToString(saved)
    }
}

private fun storedColor(value: Int?, fallback: Color): Color = value?.let { Color(it) } ?: fallback
private fun Color.toStoredInt(): Int = this.toArgb()

private suspend fun loadSettings(context: Context): VisualSettings {
    val prefs = context.dataStore.data.first()
    return VisualSettings(
        background = runCatching { BackgroundStyle.valueOf(prefs[KEY_BG] ?: "") }.getOrDefault(defaultSettings.background),
        playerColors = PlayerColors(
            p1 = storedColor(prefs[KEY_P1_COLOR], defaultSettings.playerColors.p1),
            p2 = storedColor(prefs[KEY_P2_COLOR], defaultSettings.playerColors.p2)
        ),
        soundEnabled = prefs[KEY_SOUND] ?: defaultSettings.soundEnabled,
        effectsEnabled = prefs[KEY_EFFECTS] ?: defaultSettings.effectsEnabled
    )
}

private suspend fun persistSettings(context: Context, settings: VisualSettings) {
    context.dataStore.edit { prefs ->
        prefs[KEY_BG] = settings.background.name
        prefs[KEY_P1_COLOR] = settings.playerColors.p1.toStoredInt()
        prefs[KEY_P2_COLOR] = settings.playerColors.p2.toStoredInt()
        prefs[KEY_SOUND] = settings.soundEnabled
        prefs[KEY_EFFECTS] = settings.effectsEnabled
    }
}

private fun backgroundBrush(settings: VisualSettings): Brush = when (settings.background) {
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

@Composable
fun RombApp() {
    RombTheme {
        Surface(modifier = Modifier.fillMaxSize(), color = DeepBackground) {
            GameScreen()
        }
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun GameScreen() {
    var showOnline by remember { mutableStateOf(false) }

    val activity = LocalContext.current.findActivity()
    val interstitialAd = rememberInterstitialAd(activity)
    var hasShownFinishAd by remember { mutableStateOf(false) }
    var showFinishDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        interstitialAd.load()
    }

    if (showOnline) {
        OnlineGameScreen(onBack = { showOnline = false })
        return
    }

    var boardSize by remember { mutableStateOf(4) }
    var mode by remember { mutableStateOf(GameMode.PVP) }
    var gameState by remember { mutableStateOf(buildInitialState(boardSize, mode)) }
    var settings by remember { mutableStateOf(defaultSettings) }
    val haptics = LocalHapticFeedback.current
    val context = LocalContext.current
    val scrollState = rememberScrollState()
    var showRules by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }

    val toneGen = remember { ToneGenerator(AudioManager.STREAM_MUSIC, 70) }
    DisposableEffect(Unit) {
        onDispose { toneGen.release() }
    }

    fun playSound(captured: Boolean) {
        if (!settings.soundEnabled) return
        val tone = if (captured) ToneGenerator.TONE_PROP_ACK else ToneGenerator.TONE_PROP_BEEP
        toneGen.startTone(tone, 120)
    }

    LaunchedEffect(Unit) {
        settings = loadSettings(context)
        loadSavedGame(context)?.let { loaded ->
            boardSize = loaded.size
            mode = loaded.mode
            gameState = loaded
        }
    }

    LaunchedEffect(gameState) {
        persistGame(context, gameState)
    }

    LaunchedEffect(settings) {
        persistSettings(context, settings)
    }

    fun resetGame() {
        showFinishDialog = false
        hasShownFinishAd = false
        gameState = buildInitialState(boardSize, mode)
    }

    LaunchedEffect(gameState.finished) {
        if (gameState.finished) {
            showFinishDialog = true
        } else {
            showFinishDialog = false
            hasShownFinishAd = false
        }
    }

    LaunchedEffect(gameState.current, gameState.finished, gameState.mode) {
        if (gameState.mode == GameMode.VS_AI && gameState.current == Player.P2 && !gameState.finished) {
            delay(220)
            var next = gameState
            while (next.mode == GameMode.VS_AI && next.current == Player.P2 && !next.finished) {
                val move = chooseAiMove(next) ?: break
                next = playEdge(next, move)
                gameState = next
                if (next.current == Player.P2 && !next.finished) {
                    delay(170)
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .background(brush = backgroundBrush(settings))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        HeaderSection(
            boardSize,
            mode,
            gameState,
            playerColors = settings.playerColors,
            onSizeChange = {
            boardSize = it
            resetGame()
        }, onModeChange = {
            mode = it
            resetGame()
        }, onReset = { resetGame() }, onShowRules = { showRules = true }, onShowSettings = { showSettings = true }, onShowOnline = { showOnline = true })

        BoardSection(
            modifier = Modifier.weight(1f),
            gameState = gameState,
            playerColors = settings.playerColors,
            effectsEnabled = settings.effectsEnabled,
            onEdgeTap = { edge ->
            if (!gameState.finished && gameState.edgeOwners[edge] == null &&
                !(gameState.mode == GameMode.VS_AI && gameState.current == Player.P2)
            ) {
                val before = gameState
                val prevScore = before.scores[before.current] ?: 0
                val nextState = playEdge(before, edge)
                val newScore = nextState.scores[before.current] ?: prevScore
                val captured = newScore - prevScore
                if (captured > 0) {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    playSound(true)
                } else {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    playSound(false)
                }
                gameState = nextState
            }
        })

        Spacer(modifier = Modifier.height(8.dp))
        FooterSection()
    }

    if (showFinishDialog && gameState.finished) {
        val p1 = gameState.scores[Player.P1] ?: 0
        val p2 = gameState.scores[Player.P2] ?: 0
        val winner = when {
            p1 > p2 -> Player.P1
            p2 > p1 -> Player.P2
            else -> null
        }
        val message = winner?.let { player ->
            stringResource(id = R.string.finish_winner_message, player.label)
        } ?: stringResource(id = R.string.finish_draw_message)

        AlertDialog(
            onDismissRequest = {},
            title = { Text(text = stringResource(id = R.string.finish_title)) },
            text = { Text(text = message) },
            confirmButton = {
                TextButton(onClick = {
                    showFinishDialog = false
                    if (!hasShownFinishAd) {
                        hasShownFinishAd = true
                        interstitialAd.show { interstitialAd.load() }
                    }
                }) {
                    Text(text = stringResource(id = R.string.finish_continue))
                }
            }
        )
    }

    if (showRules) {
        AlertDialog(
            onDismissRequest = { showRules = false },
            title = { Text(text = stringResource(id = R.string.rules)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(text = stringResource(id = R.string.rules_body))
                    Text(text = stringResource(id = R.string.hint_text))
                }
            },
            confirmButton = {
                TextButton(onClick = { showRules = false }) {
                    Text(text = stringResource(id = R.string.rules_ok))
                }
            }
        )
    }

    if (showSettings) {
        SettingsDialog(
            current = settings,
            onDismiss = { showSettings = false },
            onApply = {
                settings = it
                showSettings = false
            },
            onReset = {
                settings = defaultSettings
                showSettings = false
            }
        )
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun OnlineGameScreen(
    onBack: () -> Unit,
    viewModel: OnlineGameViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val scrollState = rememberScrollState()
    val playerColors = PlayerColors(p1 = IndigoSecondary, p2 = IndigoPrimary)
    val snapshot = uiState.snapshot
    val gameState = snapshot?.state

    val statusText = when {
        uiState.offline -> stringResource(id = R.string.online_offline_status)
        snapshot == null -> stringResource(id = R.string.online_not_ready)
        snapshot.players.size < 2 -> stringResource(id = R.string.online_waiting)
        else -> stringResource(id = R.string.online_connected)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .background(brush = backgroundBrush(defaultSettings))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            IconButton(onClick = {
                viewModel.leaveGame()
                onBack()
            }) {
                Icon(imageVector = Icons.Default.ArrowBack, contentDescription = stringResource(id = R.string.online_back))
            }
            Text(
                text = stringResource(id = R.string.online_title),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f),
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.width(48.dp))
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(id = R.string.board_size_label, uiState.boardSize),
                color = MaterialTheme.colorScheme.onBackground
            )
            Slider(
                value = uiState.boardSize.toFloat(),
                onValueChange = { viewModel.setBoardSize(it.toInt()) },
                valueRange = MIN_BOARD_SIZE.toFloat()..MAX_BOARD_SIZE.toFloat(),
                steps = (MAX_BOARD_SIZE - MIN_BOARD_SIZE - 1).coerceAtLeast(0),
                enabled = uiState.activeGameId == null,
                colors = SliderDefaults.colors(
                    thumbColor = playerColors.p2,
                    activeTrackColor = playerColors.p2,
                    inactiveTrackColor = LineEmpty
                )
            )

            OutlinedTextField(
                value = uiState.gameIdInput,
                onValueChange = { viewModel.setGameIdInput(it) },
                label = { Text(text = stringResource(id = R.string.online_enter_code)) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { viewModel.createGame() },
                    enabled = !uiState.loading && uiState.activeGameId == null && !uiState.offline
                ) { Text(text = stringResource(id = R.string.online_create)) }

                Button(
                    onClick = { viewModel.joinGame() },
                    enabled = !uiState.loading && uiState.gameIdInput.isNotBlank() && !uiState.offline
                ) { Text(text = stringResource(id = R.string.online_join)) }
            }
        }

        uiState.activeGameId?.let { code ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(text = stringResource(id = R.string.online_game_code), color = MaterialTheme.colorScheme.onBackground)
                Text(
                    text = code,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = playerColors.p1,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center
                )
                Text(text = stringResource(id = R.string.online_code_help), color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.8f), textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Badge(text = statusText, color = LineEmpty)
            snapshot?.let {
                Badge(text = stringResource(id = R.string.online_turn, it.currentTurn.name), color = playerColors.forPlayer(if (it.currentTurn == PlayerRole.P1) Player.P1 else Player.P2))
            }
            Badge(text = stringResource(id = R.string.online_role, uiState.myRole?.name ?: "-"), color = playerColors.p2.copy(alpha = 0.7f))
        }

        if (uiState.offline) {
            Text(text = stringResource(id = R.string.online_offline_message), color = MaterialTheme.colorScheme.error)
        }

        uiState.error?.let { err ->
            Text(text = err, color = MaterialTheme.colorScheme.error)
        }

        if (uiState.loading) {
            CircularProgressIndicator()
        }

        if (gameState != null) {
            BoardSection(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 240.dp)
                    .padding(top = 8.dp),
                gameState = gameState,
                playerColors = playerColors,
                effectsEnabled = true,
                onEdgeTap = { edge -> viewModel.submitMove(edge) }
            )
        } else {
            Text(text = stringResource(id = R.string.online_not_ready), color = MaterialTheme.colorScheme.onBackground)
        }

        if (uiState.activeGameId != null) {
            TextButton(onClick = { viewModel.leaveGame() }) {
                Text(text = stringResource(id = R.string.online_leave))
            }
        }
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun HeaderSection(
    boardSize: Int,
    mode: GameMode,
    gameState: GameState,
    playerColors: PlayerColors,
    onSizeChange: (Int) -> Unit,
    onModeChange: (GameMode) -> Unit,
    onReset: () -> Unit,
    onShowRules: () -> Unit,
    onShowSettings: () -> Unit,
    onShowOnline: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                text = stringResource(id = R.string.game_title),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onShowOnline) {
                    Text(text = stringResource(id = R.string.online))
                }
                IconButton(onClick = onShowSettings) {
                    Icon(imageVector = Icons.Default.Settings, contentDescription = stringResource(id = R.string.settings))
                }
                TextButton(onClick = onShowRules) {
                    Text(text = stringResource(id = R.string.rules))
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(id = R.string.board_size_label, boardSize),
                    color = MaterialTheme.colorScheme.onBackground
                )
                Slider(
                    value = boardSize.toFloat(),
                    onValueChange = { onSizeChange(it.toInt().coerceIn(3, 7)) },
                    valueRange = 3f..7f,
                    steps = 3,
                    colors = SliderDefaults.colors(
                        thumbColor = playerColors.p2,
                        activeTrackColor = playerColors.p2,
                        inactiveTrackColor = LineEmpty
                    )
                )
            }
            IconButton(onClick = onReset) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = stringResource(id = R.string.reset_game),
                    tint = MaterialTheme.colorScheme.onBackground
                )
            }
        }

        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxSize()) {
            SegmentedButton(
                selected = mode == GameMode.PVP,
                onClick = { onModeChange(GameMode.PVP) },
                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                colors = SegmentedButtonDefaults.colors(activeContainerColor = playerColors.p1)
            ) { Text(text = stringResource(id = R.string.mode_pvp)) }
            SegmentedButton(
                selected = mode == GameMode.VS_AI,
                onClick = { onModeChange(GameMode.VS_AI) },
                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                colors = SegmentedButtonDefaults.colors(activeContainerColor = playerColors.p2)
            ) { Text(text = stringResource(id = R.string.mode_ai)) }
        }

        Button(onClick = onReset, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(id = R.string.start_game))
        }

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Badge(text = stringResource(id = R.string.turn_label, gameState.current.label), color = playerColors.forPlayer(gameState.current))
            Badge(
                text = stringResource(
                    id = R.string.score_label,
                    gameState.scores[Player.P1] ?: 0,
                    gameState.scores[Player.P2] ?: 0
                ),
                color = LineEmpty
            )
            if (gameState.finished) {
                val winner = when {
                    (gameState.scores[Player.P1] ?: 0) > (gameState.scores[Player.P2] ?: 0) -> stringResource(id = R.string.winner_x)
                    (gameState.scores[Player.P1] ?: 0) < (gameState.scores[Player.P2] ?: 0) -> stringResource(id = R.string.winner_o)
                    else -> stringResource(id = R.string.winner_draw)
                }
                Badge(text = winner, color = playerColors.p1.copy(alpha = 0.7f))
            }
        }
    }
}

@Composable
private fun BoardSection(
    modifier: Modifier = Modifier,
    gameState: GameState,
    playerColors: PlayerColors,
    effectsEnabled: Boolean,
    onEdgeTap: (EdgeKey) -> Unit
) {
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .padding(4.dp)
    ) {
        val boardDesc = stringResource(id = R.string.board_content_desc)
        val minSide = if (maxWidth < maxHeight) maxWidth else maxHeight
        val density = LocalDensity.current
        val geometry = remember(gameState.size, minSide, density) {
            with(density) { buildGeometry(gameState, minSide, 18.dp) }
        }
        val capturePulse = if (effectsEnabled) {
            val pulse by rememberInfiniteTransition(label = "capturePulse").animateFloat(
                initialValue = 0.9f,
                targetValue = 1.05f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 1400, easing = LinearEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "capturePulseValue"
            )
            pulse
        } else 1f

        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .semantics { contentDescription = boardDesc }
                .pointerInput(gameState.edgeOwners) {
                    detectTapGestures { offset ->
                        val hit = findEdgeHit(offset, geometry)
                        if (hit != null) {
                            onEdgeTap(hit)
                        }
                    }
                }
        ) {
            geometry.cellRects.forEach { (index, rect) ->
                val cell = gameState.cells[index]
                val fillAlpha = if (cell.owner != null) 0.9f * capturePulse else 0.9f
                drawRect(
                    color = CellFill.copy(alpha = fillAlpha.coerceIn(0.6f, 1f)),
                    topLeft = rect.topLeft,
                    size = rect.size
                )
                cell.owner?.let { owner ->
                    drawContext.canvas.nativeCanvas.apply {
                        val text = owner.label
                        val paint = android.graphics.Paint().apply {
                            color = playerColors.forPlayer(owner).toArgb()
                            textAlign = android.graphics.Paint.Align.CENTER
                            textSize = geometry.step * 0.7f
                            isFakeBoldText = true
                        }
                        drawText(text, rect.center.x, rect.center.y + geometry.step * 0.25f, paint)
                    }
                }
            }

            geometry.edgeSegments.forEach { (edge, segment) ->
                val owner = gameState.edgeOwners[edge]
                val strokeColor = when (owner) {
                    Player.P1 -> playerColors.p1
                    Player.P2 -> playerColors.p2
                    null -> LineEmpty
                }
                drawLine(
                    color = strokeColor,
                    start = segment.first,
                    end = segment.second,
                    strokeWidth = if (owner == null) geometry.step * 0.12f else geometry.step * 0.16f,
                    cap = StrokeCap.Round
                )
            }

            geometry.nodePositions.values.forEach { pos ->
                drawCircle(color = Color.White.copy(alpha = 0.2f), radius = geometry.step * 0.08f, center = pos)
            }
        }
    }
}

@Composable
private fun FooterSection() {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = stringResource(id = R.string.goal_text),
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.8f),
            style = MaterialTheme.typography.bodySmall
        )
        Text(
            text = stringResource(id = R.string.hint_text),
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
            style = MaterialTheme.typography.bodySmall
        )
    }
}

@Composable
private fun Badge(text: String, color: Color) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(color, CircleShape)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text = text, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun SettingsDialog(
    current: VisualSettings,
    onDismiss: () -> Unit,
    onApply: (VisualSettings) -> Unit,
    onReset: () -> Unit
) {
    var draft by remember { mutableStateOf(current) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(id = R.string.settings)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(text = stringResource(id = R.string.background_label), fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BackgroundStyle.values().forEach { style ->
                        BackgroundChip(style = style, selected = draft.background == style) {
                            draft = draft.copy(background = style)
                        }
                    }
                }

                Text(text = stringResource(id = R.string.color_x_label), fontWeight = FontWeight.SemiBold)
                ColorRow(selected = draft.playerColors.p1) { chosen ->
                    draft = draft.copy(playerColors = draft.playerColors.copy(p1 = chosen))
                }

                Text(text = stringResource(id = R.string.color_o_label), fontWeight = FontWeight.SemiBold)
                ColorRow(selected = draft.playerColors.p2) { chosen ->
                    draft = draft.copy(playerColors = draft.playerColors.copy(p2 = chosen))
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Text(text = stringResource(id = R.string.sound_effects))
                    Switch(
                        checked = draft.soundEnabled,
                        onCheckedChange = { draft = draft.copy(soundEnabled = it) },
                        colors = SwitchDefaults.colors(checkedThumbColor = draft.playerColors.p1)
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Text(text = stringResource(id = R.string.visual_effects))
                    Switch(
                        checked = draft.effectsEnabled,
                        onCheckedChange = { draft = draft.copy(effectsEnabled = it) },
                        colors = SwitchDefaults.colors(checkedThumbColor = draft.playerColors.p2)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onApply(draft) }) {
                Text(text = stringResource(id = R.string.apply))
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onReset) { Text(text = stringResource(id = R.string.reset)) }
                TextButton(onClick = onDismiss) { Text(text = stringResource(id = R.string.rules_ok)) }
            }
        }
    )
}

@Composable
private fun ColorRow(selected: Color, onSelect: (Color) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        colorChoices.fastForEach { color ->
            ColorSwatch(color = color, selected = selected == color) {
                onSelect(color)
            }
        }
    }
}

@Composable
private fun ColorSwatch(color: Color, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(CircleShape)
            .background(color)
            .border(
                width = if (selected) 3.dp else 1.dp,
                color = if (selected) Color.White else Color.White.copy(alpha = 0.5f),
                shape = CircleShape
            )
            .pointerInput(Unit) {
                detectTapGestures { onClick() }
            }
    )
}

@Composable
private fun BackgroundChip(style: BackgroundStyle, selected: Boolean, onClick: () -> Unit) {
    val brush = backgroundBrush(defaultSettings.copy(background = style))
    Box(
        modifier = Modifier
            .size(width = 70.dp, height = 36.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(brush)
            .border(
                width = if (selected) 3.dp else 1.dp,
                color = if (selected) Color.White else Color.White.copy(alpha = 0.6f),
                shape = RoundedCornerShape(8.dp)
            )
            .pointerInput(Unit) { detectTapGestures { onClick() } },
        contentAlignment = Alignment.Center
    ) {
        if (selected) {
            Text(text = "✓", color = Color.White, fontWeight = FontWeight.Bold)
        }
    }
}

internal fun buildInitialState(size: Int, mode: GameMode): GameState {
    val grid = 2 * size - 1
    val cells = mutableListOf<CellState>()
    val edgeOwners = mutableMapOf<EdgeKey, Player?>()
    val edgeToCells = mutableMapOf<EdgeKey, MutableList<Int>>()

    fun edgeOf(a: NodeId, b: NodeId): EdgeKey = if (a < b) EdgeKey(a, b) else EdgeKey(b, a)

    fun addEdge(a: NodeId, b: NodeId, cellIndex: Int) {
        val key = edgeOf(a, b)
        if (edgeOwners[key] == null) edgeOwners[key] = null
        edgeToCells.getOrPut(key) { mutableListOf() }.add(cellIndex)
    }

    fun isValidCell(r: Int, c: Int): Boolean {
        val center = size - 1
        return abs(r - center) + abs(c - center) < size
    }

    var idx = 0
    for (r in 0 until grid) {
        for (c in 0 until grid) {
            if (!isValidCell(r, c)) continue
            val topLeft = NodeId(r, c)
            val topRight = NodeId(r, c + 1)
            val bottomLeft = NodeId(r + 1, c)
            val bottomRight = NodeId(r + 1, c + 1)

            val edges = listOf(
                edgeOf(topLeft, topRight),
                edgeOf(bottomLeft, bottomRight),
                edgeOf(topLeft, bottomLeft),
                edgeOf(topRight, bottomRight)
            )
            edges.forEach { addEdge(it.a, it.b, idx) }
            cells.add(CellState(row = r, col = c, edges = edges))
            idx++
        }
    }

    return GameState(
        size = size,
        mode = mode,
        cells = cells,
        edgeOwners = edgeOwners.toMap(),
        edgeToCells = edgeToCells.mapValues { it.value.toList() }
    )
}

internal fun playEdge(state: GameState, edge: EdgeKey): GameState {
    if (state.edgeOwners[edge] != null || state.finished) return state

    val newEdges = state.edgeOwners.toMutableMap()
    newEdges[edge] = state.current
    val newCells = state.cells.toMutableList()
    val newScores = state.scores.toMutableMap()
    var captured = 0

    state.edgeToCells[edge]?.forEach { idx ->
        val cell = newCells[idx]
        val closed = cell.edges.all { newEdges[it] != null }
        if (closed && cell.owner == null) {
            newCells[idx] = cell.copy(owner = state.current)
            newScores[state.current] = (newScores[state.current] ?: 0) + 1
            captured++
        }
    }

    val remaining = newEdges.values.count { it == null }
    val finished = remaining == 0
    val nextPlayer = if (captured > 0 && !finished) state.current else state.current.other()

    return state.copy(
        cells = newCells,
        edgeOwners = newEdges,
        scores = newScores,
        current = nextPlayer,
        finished = finished
    )
}

internal fun chooseAiMove(state: GameState): EdgeKey? {
    val available = state.edgeOwners.filter { it.value == null }.keys
    if (available.isEmpty()) return null

    fun edgesOwnedCount(cell: CellState, edgeOverride: EdgeKey? = null): Int =
        cell.edges.count { e -> state.edgeOwners[e] != null || e == edgeOverride }

    val scored = available.map { edge ->
        val cells = state.edgeToCells[edge].orEmpty()
        val captureCount = cells.count { idx ->
            val cell = state.cells[idx]
            cell.owner == null && edgesOwnedCount(cell, edge) == cell.edges.size
        }
        val riskyOpenCount = cells.count { idx ->
            val cell = state.cells[idx]
            cell.owner == null && edgesOwnedCount(cell, edge) == cell.edges.size - 1
        }
        val score = captureCount * 100 - riskyOpenCount * 15 + (5 - cells.size)
        edge to score
    }

    val bestScore = scored.maxOfOrNull { it.second } ?: return null
    val bestEdges = scored.filter { it.second == bestScore }.map { it.first }
    return bestEdges.random()
}

private fun Density.buildGeometry(state: GameState, side: Dp, padding: Dp): Geometry {
    val grid = 2 * state.size - 1
    val padPx = padding.toPx()
    val sidePx = side.toPx()
    val step = (sidePx - padPx * 2f) / grid.toFloat()

    val nodePositions = mutableMapOf<NodeId, Offset>()
    for (r in 0..grid) {
        for (c in 0..grid) {
            nodePositions[NodeId(r, c)] = Offset(padPx + c * step, padPx + r * step)
        }
    }

    val cellRects = mutableMapOf<Int, Rect>()
    state.cells.forEachIndexed { index, cell ->
        val topLeft = nodePositions[NodeId(cell.row, cell.col)] ?: Offset.Zero
        val rect = Rect(topLeft, topLeft + Offset(step, step))
        cellRects[index] = rect
    }

    val edgeSegments = mutableMapOf<EdgeKey, Pair<Offset, Offset>>()
    state.edgeOwners.keys.forEach { edge ->
        val start = nodePositions[edge.a] ?: Offset.Zero
        val end = nodePositions[edge.b] ?: Offset.Zero
        edgeSegments[edge] = start to end
    }

    return Geometry(nodePositions, edgeSegments, cellRects, step)
}

private fun findEdgeHit(point: Offset, geometry: Geometry): EdgeKey? {
    val threshold = geometry.step * 0.5f
    var best: EdgeKey? = null
    var bestDist = Float.MAX_VALUE
    geometry.edgeSegments.forEach { (edge, segment) ->
        val d = distanceToSegment(point, segment.first, segment.second)
        if (d < threshold && d < bestDist) {
            best = edge
            bestDist = d
        }
    }
    return best
}

private fun distanceToSegment(p: Offset, a: Offset, b: Offset): Float {
    val ab = b - a
    val ap = p - a
    val abLen2 = ab.x * ab.x + ab.y * ab.y
    if (abLen2 == 0f) return hypot(ap.x, ap.y)
    val t = (ap.x * ab.x + ap.y * ab.y) / abLen2
    val clamped = max(0f, min(1f, t))
    val proj = Offset(a.x + ab.x * clamped, a.y + ab.y * clamped)
    return hypot(p.x - proj.x, p.y - proj.y)
}

private fun Context.findActivity(): Activity? {
    var ctx: Context? = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

@Composable
private fun BannerAd(modifier: Modifier = Modifier, adUnitId: String = TEST_BANNER_AD_UNIT) {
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
private fun rememberInterstitialAd(
    activity: Activity?,
    adUnitId: String = TEST_INTERSTITIAL_AD_UNIT
): InterstitialAdState {
    return remember(activity, adUnitId) { InterstitialAdState(activity, adUnitId) }
}

private class InterstitialAdState(
    private val activity: Activity?,
    private val adUnitId: String
) {
    private var interstitialAd: InterstitialAd? = null
    private var isLoading = false

    fun load() {
        val act = activity ?: return
        if (isLoading) return
        isLoading = true
        val request = AdRequest.Builder().build()
        InterstitialAd.load(act, adUnitId, request, object : InterstitialAdLoadCallback() {
            override fun onAdLoaded(ad: InterstitialAd) {
                isLoading = false
                interstitialAd = ad
            }

            override fun onAdFailedToLoad(error: com.google.android.gms.ads.LoadAdError) {
                isLoading = false
                interstitialAd = null
            }
        })
    }

    fun show(onDismissed: () -> Unit = {}) {
        val act = activity ?: return
        val ad = interstitialAd ?: return
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                interstitialAd = null
                onDismissed()
            }

            override fun onAdFailedToShowFullScreenContent(adError: com.google.android.gms.ads.AdError) {
                interstitialAd = null
                onDismissed()
            }
        }
        ad.show(act)
    }
}
