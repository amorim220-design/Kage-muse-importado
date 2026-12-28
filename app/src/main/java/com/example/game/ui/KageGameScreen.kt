package com.example.game.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.game.assets.KageAssetStore
import com.example.game.audio.CombatSounds
import com.example.game.engine.KageGameEngine
import com.example.game.model.Difficulty
import com.example.game.model.HudSnapshot
import com.example.game.model.ScreenMode
import com.example.game.render.KageWorldCanvas
import com.example.ui.theme.*

@Composable
fun KageGameScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var assetStore by remember { mutableStateOf<KageAssetStore?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        try {
            assetStore = KageAssetStore.load(context)
        } catch (e: Exception) {
            loadError = e.message ?: "Erro ao carregar recursos da fase F01."
        }
    }

    if (loadError != null) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(KageGraphiteDeep),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = loadError ?: "",
                style = MaterialTheme.typography.bodyMedium.copy(color = KageDangerRed)
            )
        }
        return
    }

    val assets = assetStore
    if (assets == null) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(KageGraphiteDeep),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CircularProgressIndicator(color = KageElectricCyan, trackColor = KageIndigo)
                Text(
                    text = "KAGE — CARREGANDO F01...",
                    style = MaterialTheme.typography.labelSmall.copy(color = KageAmber)
                )
            }
        }
        return
    }

    val difficulty = remember { DifficultySetting(context.applicationContext) }
    val engine = remember { KageGameEngine().apply { chooseDifficulty(difficulty.mode) } }
    val moveControl = remember { MoveControlSetting(context.applicationContext) }
    val controlLayout = remember { ControlLayoutSetting(context.applicationContext) }
    var editingControls by remember { mutableStateOf(false) }
    val sounds = remember { CombatSounds(context.applicationContext) }
    DisposableEffect(sounds) { onDispose { sounds.release() } }
    var frameTick by remember { mutableLongStateOf(0L) }
    var showArena by remember { mutableStateOf(false) }
    var hud by remember { mutableStateOf(engine.buildHudSnapshot()) }
    val focusRequester = remember { FocusRequester() }

    // Real-time game loop synchronized to display VSync via withFrameNanos
    LaunchedEffect(engine) {
        var lastFrameNs = 0L
        var hudAccum = 0f
        while (true) {
            withFrameNanos { nowNs ->
                if (lastFrameNs == 0L) {
                    lastFrameNs = nowNs
                }
                val rawDt = ((nowNs - lastFrameNs) / 1_000_000_000f).coerceIn(0.001f, 0.1f)
                lastFrameNs = nowNs

                engine.stepFrame(rawDt)
                engine.fx.drainCues(sounds::play)
                frameTick++

                // Refresh Compose HUD snapshot at ~20Hz or immediately on screen state change
                hudAccum += rawDt
                if (hudAccum >= 0.05f || hud.screenMode != engine.screenMode) {
                    hudAccum = 0f
                    hud = engine.buildHudSnapshot()
                }
            }
        }
    }

    // Request keyboard focus whenever entering active play
    LaunchedEffect(hud.screenMode) {
        if (hud.screenMode == ScreenMode.PLAYING) {
            try {
                focusRequester.requestFocus()
            } catch (_: Exception) {
            }
        }
    }

    // Handle Android Back gesture gracefully across non-Title states
    BackHandler(enabled = showArena) {
        showArena = false
    }

    BackHandler(enabled = !showArena && hud.screenMode != ScreenMode.TITLE) {
        when (engine.screenMode) {
            ScreenMode.PLAYING -> {
                engine.screenMode = ScreenMode.PAUSED
                hud = engine.buildHudSnapshot()
            }
            ScreenMode.PAUSED -> {
                engine.screenMode = ScreenMode.PLAYING
                hud = engine.buildHudSnapshot()
            }
            ScreenMode.DEFEAT, ScreenMode.VICTORY -> {
                engine.resetStage(keepTitle = true)
                hud = engine.buildHudSnapshot()
            }
            ScreenMode.TITLE -> Unit
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(KageGraphiteDeep)
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { keyEvent ->
                handleHardwareKeyEvent(keyEvent, engine) {
                    hud = engine.buildHudSnapshot()
                }
            }
    ) {
        when (hud.screenMode) {
            ScreenMode.TITLE -> {
                if (showArena) {
                    KageArenaScreen(
                        assets = assets,
                        onExit = { showArena = false }
                    )
                } else {
                    KageTitleScreen(
                        assets = assets,
                        moveControl = moveControl,
                        difficulty = difficulty.mode,
                        onStartZone = { zone, mode ->
                            difficulty.choose(mode)
                            engine.chooseDifficulty(mode)
                            engine.resetStage(startZone = zone, keepTitle = false)
                            hud = engine.buildHudSnapshot()
                        },
                        onOpenArena = { showArena = true }
                    )
                }
            }
            else -> {
                // Live 6-layer parallax world + sprites + VFX
                KageWorldCanvas(
                    engine = engine,
                    assets = assets,
                    frameTick = frameTick
                )

                // UI01 HUD (bars, Boss bar, measured FPS, brightness toggle, dialogue)
                KageHudOverlay(
                    hud = hud,
                    onPauseClick = {
                        engine.screenMode = ScreenMode.PAUSED
                        hud = engine.buildHudSnapshot()
                    },
                    onToggleBrightness = {
                        engine.highBrightness = !engine.highBrightness
                        hud = engine.buildHudSnapshot()
                    },
                    onInteractClick = {
                        engine.input.interactPressed = true
                    }
                )

                // Large multi-touch controls during active gameplay
                if (hud.screenMode == ScreenMode.PLAYING) {
                    KageTouchControls(engine = engine, hud = hud, useStick = moveControl.useStick, layout = controlLayout)
                }

                val changeDifficulty = { mode: Difficulty ->
                    difficulty.choose(mode)
                    engine.chooseDifficulty(mode)
                    hud = engine.buildHudSnapshot()
                }

                // Pause / Defeat / Victory overlays
                when (hud.screenMode) {
                    ScreenMode.PAUSED -> {
                        KagePauseOverlay(
                            hud = hud,
                            moveControl = moveControl,
                            onDifficulty = changeDifficulty,
                            onResume = {
                                engine.screenMode = ScreenMode.PLAYING
                                hud = engine.buildHudSnapshot()
                            },
                            onRestartCheckpoint = {
                                engine.respawnAtCheckpoint()
                                hud = engine.buildHudSnapshot()
                            },
                            onJumpZone = { zone ->
                                engine.resetStage(startZone = zone, keepTitle = false)
                                hud = engine.buildHudSnapshot()
                            },
                            onBackTitle = {
                                engine.resetStage(keepTitle = true)
                                hud = engine.buildHudSnapshot()
                            },
                            onEditControls = { editingControls = true }
                        )
                    }
                    ScreenMode.DEFEAT -> {
                        KageOutcomeOverlay(
                            isVictory = false,
                            hud = hud,
                            onDifficulty = changeDifficulty,
                            onPrimaryAction = {
                                engine.respawnAtCheckpoint()
                                hud = engine.buildHudSnapshot()
                            },
                            onBackTitle = {
                                engine.resetStage(keepTitle = true)
                                hud = engine.buildHudSnapshot()
                            }
                        )
                    }
                    ScreenMode.VICTORY -> {
                        KageOutcomeOverlay(
                            isVictory = true,
                            hud = hud,
                            onDifficulty = changeDifficulty,
                            onPrimaryAction = {
                                engine.resetStage(keepTitle = false)
                                hud = engine.buildHudSnapshot()
                            },
                            onBackTitle = {
                                engine.resetStage(keepTitle = true)
                                hud = engine.buildHudSnapshot()
                            }
                        )
                    }
                    else -> Unit
                }
                if (editingControls) KageControlsEditor(controlLayout, moveControl.useStick) { editingControls = false }
            }
        }
    }
}

private fun handleHardwareKeyEvent(
    event: KeyEvent,
    engine: KageGameEngine,
    onModeChanged: () -> Unit
): Boolean {
    val isDown = event.type == KeyEventType.KeyDown
    val isUp = event.type == KeyEventType.KeyUp
    if (!isDown && !isUp) return false

    if (isDown && (event.key == Key.Escape || event.key == Key.P)) {
        if (engine.screenMode == ScreenMode.PLAYING) {
            engine.screenMode = ScreenMode.PAUSED
            onModeChanged()
            return true
        } else if (engine.screenMode == ScreenMode.PAUSED) {
            engine.screenMode = ScreenMode.PLAYING
            onModeChanged()
            return true
        }
    }

    if (engine.screenMode != ScreenMode.PLAYING) return false

    when (event.key) {
        Key.A, Key.DirectionLeft -> {
            engine.input.moveLeft = isDown
            return true
        }
        Key.D, Key.DirectionRight -> {
            engine.input.moveRight = isDown
            return true
        }
        Key.Spacebar -> {
            if (isDown) engine.input.jumpPressed = true
            return true
        }
        Key.W, Key.DirectionUp -> {
            engine.input.moveUp = isDown
            if (isDown && !engine.input.attackPressed) engine.input.jumpPressed = true
            return true
        }
        Key.S, Key.DirectionDown -> {
            engine.input.moveDown = isDown
            return true
        }
        Key.J, Key.Z, Key.Enter -> {
            if (isDown) engine.input.attackPressed = true
            return true
        }
        Key.H, Key.U, Key.V -> {
            if (isDown) engine.input.heavyPressed = true
            return true
        }
        Key.ShiftLeft, Key.ShiftRight, Key.L -> {
            if (isDown) engine.input.dashPressed = true
            return true
        }
        Key.CtrlLeft, Key.CtrlRight, Key.C, Key.I -> {
            if (isDown && !engine.input.parryHeld) {
                engine.input.parryPressed = true
            }
            engine.input.parryHeld = isDown
            return true
        }
        Key.K, Key.X, Key.One -> {
            if (isDown) engine.input.powerPressed = true
            return true
        }
        Key.Q -> {
            if (isDown) engine.input.healPressed = true
            return true
        }
        Key.E -> {
            if (isDown) engine.input.interactPressed = true
            return true
        }
        else -> return false
    }
}
