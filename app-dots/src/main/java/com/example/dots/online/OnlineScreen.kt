package com.example.dots.online

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.dots.Board
import com.example.romb.core.model.Player
import com.example.romb.core.model.PlayerColors
import com.example.romb.ui.theme.LineEmpty

@Composable
fun OnlineScreen(
    colors: PlayerColors,
    onBack: () -> Unit
) {
    val vm: DotsOnlineViewModel = viewModel()
    val state by vm.ui.collectAsStateWithLifecycle()
    val clip = LocalClipboardManager.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Верхняя панель
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = {
                vm.leaveGame()
                onBack()
            }) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Назад", tint = Color.White)
            }
            Text(
                text = "Dots — Онлайн",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                color = Color.White
            )
        }

        // Сообщение об ошибке
        state.error?.let { err ->
            Text(
                text = err,
                color = Color(0xFFFF6B6B),
                fontSize = 13.sp,
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (state.activeGameId == null) {
            // ── Лобби ──────────────────────────────────────────────────────────
            LobbyScreen(
                boardSize = state.boardSize,
                gameIdInput = state.gameIdInput,
                loading = state.loading,
                offline = state.offline,
                onSizeChange = vm::setBoardSize,
                onGameIdInput = vm::setGameIdInput,
                onCreateGame = vm::createGame,
                onJoinGame = vm::joinGame
            )
        } else {
            val snap = state.snapshot
            if (snap == null || snap.players.size < 2) {
                // ── Ожидание соперника ────────────────────────────────────────
                WaitingScreen(
                    gameId = state.activeGameId!!,
                    onCopy = { clip.setText(AnnotatedString(state.activeGameId!!)) },
                    onLeave = { vm.leaveGame(); onBack() }
                )
            } else {
                // ── Игровой экран ─────────────────────────────────────────────
                val gameState = snap.state
                val myRole = state.myRole
                val isMyTurn = myRole?.let { snap.currentTurn == it } ?: false
                val myPlayer = if (myRole == PlayerRole.P1) Player.P1 else Player.P2

                // Информационная строка
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Вы: ${if (myPlayer == Player.P1) "X" else "O"}  •  " +
                               "X: ${gameState.areaScore[Player.P1] ?: 0}  O: ${gameState.areaScore[Player.P2] ?: 0}",
                        color = Color.White, fontSize = 14.sp
                    )
                    Text(
                        text = if (gameState.finished) {
                            val p1 = gameState.areaScore[Player.P1] ?: 0
                            val p2 = gameState.areaScore[Player.P2] ?: 0
                            when {
                                p1 > p2 -> "X победил!"
                                p2 > p1 -> "O победил!"
                                else -> "Ничья!"
                            }
                        } else if (isMyTurn) {
                            if (gameState.bonusTurn) "Захват! Ваш бонусный ход" else "Ваш ход"
                        } else {
                            "Ход соперника..."
                        },
                        color = if (isMyTurn) Color.Yellow else Color.White.copy(alpha = 0.7f),
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp
                    )
                }

                Board(
                    state = gameState,
                    colors = colors,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(12.dp)),
                    onPlaceDot = { r, c ->
                        if (isMyTurn && !gameState.finished) {
                            vm.submitMove(r, c)
                        }
                    }
                )

                // Кнопка выйти
                if (gameState.finished) {
                    Button(
                        onClick = { vm.leaveGame(); onBack() },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Вернуться в меню")
                    }
                }
            }
        }
    }
}

@Composable
private fun LobbyScreen(
    boardSize: Int,
    gameIdInput: String,
    loading: Boolean,
    offline: Boolean,
    onSizeChange: (Int) -> Unit,
    onGameIdInput: (String) -> Unit,
    onCreateGame: () -> Unit,
    onJoinGame: () -> Unit
) {
    if (offline) {
        Text(
            text = "Нет подключения к интернету",
            color = Color(0xFFFF6B6B),
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }

    Text(text = "Размер доски: $boardSize × $boardSize", color = Color.White)
    Slider(
        value = boardSize.toFloat(),
        onValueChange = { onSizeChange(it.toInt().coerceIn(10, 40)) },
        valueRange = 10f..40f,
        steps = 29,
        enabled = !loading,
        colors = SliderDefaults.colors(
            thumbColor = Color.White,
            activeTrackColor = Color.White,
            inactiveTrackColor = LineEmpty
        )
    )

    Spacer(Modifier.height(8.dp))

    Button(
        onClick = onCreateGame,
        enabled = !loading,
        modifier = Modifier.fillMaxWidth()
    ) {
        if (loading) CircularProgressIndicator(Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
        else Text("Создать игру")
    }

    Spacer(Modifier.height(8.dp))

    Text(text = "— или введите ID игры —", color = Color.White.copy(alpha = 0.6f),
        fontSize = 12.sp, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)

    OutlinedTextField(
        value = gameIdInput,
        onValueChange = onGameIdInput,
        placeholder = { Text("ID игры", color = Color.White.copy(alpha = 0.4f)) },
        singleLine = true,
        enabled = !loading,
        modifier = Modifier.fillMaxWidth(),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = Color.White,
            unfocusedTextColor = Color.White,
            focusedBorderColor = Color.White,
            unfocusedBorderColor = Color.White.copy(alpha = 0.4f)
        ),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
        keyboardActions = KeyboardActions(onGo = { onJoinGame() })
    )

    Button(
        onClick = onJoinGame,
        enabled = !loading && gameIdInput.isNotBlank(),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text("Присоединиться")
    }
}

@Composable
private fun WaitingScreen(
    gameId: String,
    onCopy: () -> Unit,
    onLeave: () -> Unit
) {
    var copied by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        CircularProgressIndicator(color = Color.White)
        Text("Ожидание соперника...", color = Color.White, fontWeight = FontWeight.SemiBold)
        Text("Поделитесь ID игры:", color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.White.copy(alpha = 0.1f), RoundedCornerShape(8.dp))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = gameId,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = {
                onCopy()
                copied = true
            }) {
                Icon(Icons.Default.ContentCopy, contentDescription = "Копировать", tint = Color.White)
            }
        }
        if (copied) {
            Text("Скопировано!", color = Color.Green, fontSize = 12.sp)
            LaunchedEffect(Unit) {
                kotlinx.coroutines.delay(2000)
                copied = false
            }
        }
        TextButton(onClick = onLeave) {
            Text("Отменить", color = Color.White.copy(alpha = 0.7f))
        }
    }
}
