package com.example.game.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.DoubleArrow
import androidx.compose.material.icons.filled.LocalDrink
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.game.engine.KageGameEngine
import com.example.game.model.ActionButton
import com.example.game.model.HudSnapshot
import com.example.ui.theme.*

/**
 * Small, see-through, zero-latency multi-touch controls for mobile landscape play.
 * Uses direct pointer down/up events (no click debounce lag) so rapid 3-hit combos,
 * dash cancels, and 140ms perfect parries feel responsive on touch screens.
 */
@Composable
fun KageTouchControls(
    engine: KageGameEngine,
    hud: HudSnapshot,
    useStick: Boolean,
    layout: ControlLayoutSetting? = null,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(start = 4.dp, end = 16.dp, top = 12.dp, bottom = 12.dp)
    ) {
        val scale = ActionButton.scaleFor(maxHeight.value)

        if (useStick) {
            // LEFT, WITH THE STICK: the thumb may land anywhere under the buttons and over to the middle
            KageMoveStick(
                engine,
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth(0.40f)
                    .height((ActionButton.stickTop * scale).dp)
            )
        } else {
            // LEFT, WITH THE ARROWS
            Row(
                modifier = Modifier.align(Alignment.BottomStart),
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                TouchActionPad(
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    label = "",
                    cd = stringResource(R.string.cd_move_left),
                    tag = "btn_left",
                    size = (ActionButton.ARROW * scale).dp,
                    touch = (ActionButton.ARROW_TOUCH * scale).dp,
                    accentColor = KageCopperBright,
                    fillColor = KageGraphite.copy(alpha = 0.72f),
                    onDown = { engine.input.moveLeft = true },
                    onUp = { engine.input.moveLeft = false }
                )
                TouchActionPad(
                    icon = Icons.AutoMirrored.Filled.ArrowForward,
                    label = "",
                    cd = stringResource(R.string.cd_move_right),
                    tag = "btn_right",
                    size = (ActionButton.ARROW * scale).dp,
                    touch = (ActionButton.ARROW_TOUCH * scale).dp,
                    accentColor = KageCopperBright,
                    fillColor = KageGraphite.copy(alpha = 0.72f),
                    onDown = { engine.input.moveRight = true },
                    onUp = { engine.input.moveRight = false }
                )
            }
        }

        // RIGHT: the sword under the thumb and its arc. LEFT: guard, flask and lightning over the stick or the arrows
        for (button in ActionButton.entries) {
            val own = layout?.scale(button) ?: 1f
            val size = (button.size * scale * own).dp
            val touch = (button.touch * scale * own).dp
            ActionPad(
                button, engine, hud, size, touch,
                Modifier
                    .align(if (button.left) Alignment.BottomStart else Alignment.BottomEnd)
                    .offset(
                        x = (if (button.left) (button.fromSide * scale).dp - touch / 2 else touch / 2 - (button.fromSide * scale).dp) + (layout?.dx(button) ?: 0f).dp,
                        y = touch / 2 - (button.fromBottom(useStick) * scale).dp + (layout?.dy(button) ?: 0f).dp
                    )
            )
        }
    }
}

@Composable
private fun ActionPad(button: ActionButton, engine: KageGameEngine, hud: HudSnapshot, size: Dp, touch: Dp, modifier: Modifier) {
    when (button) {
        ActionButton.ATTACK -> TouchActionPad(
            icon = KatanaIcon,
            label = if (hud.canRiposte) stringResource(R.string.btn_riposte) else stringResource(R.string.btn_attack),
            cd = stringResource(R.string.cd_attack),
            tag = "btn_attack",
            size = size,
            touch = touch,
            accentColor = if (hud.canRiposte) KageElectricCyan else KageAmber,
            fillColor = if (hud.canRiposte) KageIndigo.copy(alpha = 0.88f) else KageCopper.copy(alpha = 0.54f),
            modifier = modifier,
            onDown = { engine.input.attackPressed = true },
            onUp = {},
            onSlide = { up -> if (up) engine.input.slashUpPressed = true else engine.input.slashDownPressed = true }
        )
        ActionButton.JUMP -> TouchActionPad(
            icon = Icons.Filled.ArrowUpward,
            label = stringResource(R.string.btn_jump),
            cd = stringResource(R.string.cd_jump),
            tag = "btn_jump",
            size = size,
            touch = touch,
            accentColor = KageAshText,
            fillColor = KageIndigo.copy(alpha = 0.80f),
            modifier = modifier,
            onDown = { engine.input.jumpPressed = true },
            onUp = {}
        )
        ActionButton.DASH -> TouchActionPad(
            icon = Icons.Filled.DoubleArrow,
            label = stringResource(R.string.btn_dash),
            cd = stringResource(R.string.cd_dash),
            tag = "btn_dash",
            size = size,
            touch = touch,
            accentColor = if (hud.dashReady) KageElectricCyan else KageMutedText,
            fillColor = KageIndigo.copy(alpha = 0.78f),
            modifier = modifier,
            onDown = { engine.input.dashPressed = true },
            onUp = {}
        )
        ActionButton.HEAVY -> {
            val strong = hud.canRiposte || hud.isAirborne || hud.canLauncher
            TouchActionPad(
                icon = HeavyBladeIcon,
                label = when {
                    hud.canRiposte -> stringResource(R.string.btn_riposte)
                    hud.isAirborne -> stringResource(R.string.btn_plunge)
                    hud.canLauncher -> stringResource(R.string.btn_launcher)
                    else -> stringResource(R.string.btn_heavy)
                },
                cd = stringResource(R.string.cd_heavy),
                tag = "btn_heavy",
                size = size,
                touch = touch,
                accentColor = if (strong) KageElectricCyan else KageCopperBright,
                fillColor = if (strong) KageIndigo.copy(alpha = 0.86f) else KageGraphite.copy(alpha = 0.82f),
                modifier = modifier,
                onDown = { engine.input.heavyPressed = true },
                onUp = {}
            )
        }
        ActionButton.PARRY -> TouchActionPad(
            icon = Icons.Filled.Shield,
            label = "",
            cd = stringResource(R.string.cd_parry),
            tag = "btn_parry",
            size = size,
            touch = touch,
            accentColor = if (hud.parryReady) KageAmber else KageMutedText,
            fillColor = KageGraphite.copy(alpha = 0.78f),
            modifier = modifier,
            onDown = {
                engine.input.parryPressed = true
                engine.input.parryHeld = true
            },
            onUp = { engine.input.parryHeld = false }
        )
        ActionButton.HEAL -> TouchActionPad(
            icon = Icons.Filled.LocalDrink,
            label = "${hud.healCharges}",
            cd = stringResource(R.string.cd_heal),
            tag = "btn_heal",
            size = size,
            touch = touch,
            accentColor = if (hud.healCharges > 0 && hud.hp < hud.maxHp) KageElectricCyan else KageMutedText,
            fillColor = KageIndigo.copy(alpha = if (hud.healCharges > 0) 0.82f else 0.45f),
            modifier = modifier,
            onDown = { engine.input.healPressed = true },
            onUp = {}
        )
        ActionButton.POWER -> TouchActionPad(
            icon = Icons.Filled.Bolt,
            label = "",
            cd = stringResource(R.string.cd_power),
            tag = "btn_power",
            size = size,
            touch = touch,
            accentColor = if (hud.powerReady) KageElectricCyan else KageMutedText,
            fillColor = if (hud.powerReady) KageIndigo.copy(alpha = 0.85f) else KageGraphite.copy(alpha = 0.55f),
            modifier = modifier,
            onDown = { engine.input.powerPressed = true },
            onUp = {}
        )
    }
}

@Composable
private fun TouchActionPad(
    icon: ImageVector,
    label: String,
    cd: String,
    tag: String,
    size: Dp,
    touch: Dp,
    accentColor: Color,
    fillColor: Color,
    modifier: Modifier = Modifier,
    onDown: () -> Unit,
    onUp: () -> Unit,
    onSlide: ((up: Boolean) -> Unit)? = null
) {
    var pressed by remember { mutableStateOf(false) }
    // Seen through, so the scenery goes on under them; the colour comes up under the finger
    val bg = if (pressed) accentColor.copy(alpha = 0.40f) else fillColor.copy(alpha = fillColor.alpha * 0.42f)

    Box(
        modifier = modifier
            .size(touch)
            .testTag(tag)
            .semantics { contentDescription = cd }
            .clip(CircleShape) // only the round shape takes the touch, in a wider circle than the drawing
            .pointerInput(tag) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    pressed = true
                    onDown()
                    if (onSlide == null) {
                        waitForUpOrCancellation()
                    } else {
                        // Tap and slide: the same finger can go on cutting up and down without lifting
                        var from = down.position.y
                        val far = 20.dp.toPx()
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            val moved = change.position.y - from
                            if (moved < -far || moved > far) {
                                onSlide(moved < 0f)
                                from = change.position.y
                            }
                        }
                    }
                    pressed = false
                    onUp()
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(bg)
                .border(
                    width = if (pressed) 2.dp else 1.2.dp,
                    color = if (pressed) KageElectricCyan else accentColor.copy(alpha = accentColor.alpha * 0.60f),
                    shape = CircleShape
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (pressed) Color.White else accentColor.copy(alpha = accentColor.alpha * 0.92f),
                modifier = Modifier.size((size.value * if (label.isEmpty()) 0.52f else 0.42f).dp)
            )
            if (label.isNotEmpty()) Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    color = KageAshText.copy(alpha = 0.88f),
                    // Fits the button, whatever the font size chosen in Android
                    fontSize = with(LocalDensity.current) {
                        minOf(size.toPx() * 0.15f, size.toPx() * 0.72f / (label.length.coerceAtLeast(1) * 0.62f)).toSp()
                    },
                    lineHeight = with(LocalDensity.current) { (size.toPx() * 0.19f).toSp() },
                    letterSpacing = 0.sp
                ),
                maxLines = 1,
                softWrap = false
            )
        }
    }
}
