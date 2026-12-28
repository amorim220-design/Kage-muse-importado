package com.example.game.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.game.model.ActionButton
import com.example.ui.theme.*

/** Where Johnny put each button and how big he made it, remembered between sessions. */
class ControlLayoutSetting(context: Context) {
    private val prefs = context.getSharedPreferences("controles_layout", Context.MODE_PRIVATE)
    private val state = mutableStateMapOf<String, FloatArray>()

    init {
        for (b in ActionButton.entries) state[b.name] = floatArrayOf(
            prefs.getFloat("${b.name}_x", 0f), prefs.getFloat("${b.name}_y", 0f), prefs.getFloat("${b.name}_s", 1f)
        )
    }

    fun dx(b: ActionButton) = state[b.name]?.get(0) ?: 0f
    fun dy(b: ActionButton) = state[b.name]?.get(1) ?: 0f
    fun scale(b: ActionButton) = state[b.name]?.get(2) ?: 1f

    fun move(b: ActionButton, dx: Float, dy: Float) {
        state[b.name] = floatArrayOf(dx.coerceIn(-260f, 260f), dy.coerceIn(-220f, 120f), scale(b))
    }

    fun resize(b: ActionButton, s: Float) {
        state[b.name] = floatArrayOf(dx(b), dy(b), s.coerceIn(0.7f, 1.5f))
    }

    fun save() {
        val e = prefs.edit()
        for (b in ActionButton.entries) {
            e.putFloat("${b.name}_x", dx(b)); e.putFloat("${b.name}_y", dy(b)); e.putFloat("${b.name}_s", scale(b))
        }
        e.apply()
    }

    fun reset() {
        for (b in ActionButton.entries) state[b.name] = floatArrayOf(0f, 0f, 1f)
        save()
    }
}

private fun label(b: ActionButton) = when (b) {
    ActionButton.ATTACK -> "ATACAR"; ActionButton.JUMP -> "SALTAR"; ActionButton.DASH -> "DASH"
    ActionButton.HEAVY -> "PESADO"; ActionButton.HEAL -> "FRASCO"; ActionButton.PARRY -> "APARAR"; ActionButton.POWER -> "RAIO"
}

/** Drag each button to its place, pick one and slide its size. Salvar keeps it for good. */
@Composable
fun KageControlsEditor(layout: ControlLayoutSetting, useStick: Boolean, onClose: () -> Unit) {
    var selected by remember { mutableStateOf(ActionButton.ATTACK) }
    val density = LocalDensity.current
    BoxWithConstraints(
        Modifier.fillMaxSize().background(KageGraphiteDeep.copy(alpha = 0.72f))
            .windowInsetsPadding(WindowInsets.safeDrawing).testTag("controls_editor")
    ) {
        val baseScale = ActionButton.scaleFor(maxHeight.value - 24f)
        for (button in ActionButton.entries) {
            val size = button.size * baseScale * layout.scale(button)
            val cx = if (button.left) 4f + button.fromSide * baseScale else maxWidth.value - 16f - button.fromSide * baseScale
            val cy = maxHeight.value - 12f - button.fromBottom(useStick) * baseScale
            Box(
                Modifier
                    .offset(x = (cx + layout.dx(button) - size / 2f).dp, y = (cy + layout.dy(button) - size / 2f).dp)
                    .size(size.dp).clip(CircleShape)
                    .background(if (button == selected) KageCopper.copy(alpha = 0.75f) else KageIndigo.copy(alpha = 0.75f))
                    .border(if (button == selected) 2.5.dp else 1.2.dp, if (button == selected) KageAmber else KageElectricCyan, CircleShape)
                    .testTag("edit_${button.name}")
                    .pointerInput(button) {
                        detectDragGestures(
                            onDragStart = { selected = button },
                            onDrag = { change, drag ->
                                change.consume()
                                with(density) {
                                    layout.move(button, layout.dx(button) + drag.x.toDp().value, layout.dy(button) + drag.y.toDp().value)
                                }
                            }
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(label(button), style = MaterialTheme.typography.labelSmall.copy(color = KageAshText), maxLines = 1)
            }
        }
        Surface(
            color = KageGraphite, shape = RoundedCornerShape(12.dp),
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 10.dp).widthIn(max = 560.dp).fillMaxWidth(0.92f)
        ) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("EDITAR BOTÕES — arraste para posicionar", style = MaterialTheme.typography.labelLarge.copy(color = KageAmber))
                Text("Selecionado: ${label(selected)} · tamanho ${(layout.scale(selected) * 100).toInt()}%",
                    style = MaterialTheme.typography.labelSmall.copy(color = KageAshText))
                Slider(
                    value = layout.scale(selected), onValueChange = { layout.resize(selected, it) },
                    valueRange = 0.7f..1.5f, modifier = Modifier.testTag("edit_size_slider")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = { layout.save(); onClose() }, modifier = Modifier.testTag("edit_save").heightIn(min = 48.dp)) { Text("SALVAR") }
                    OutlinedButton(onClick = { layout.reset() }, modifier = Modifier.testTag("edit_reset").heightIn(min = 48.dp)) { Text("PADRÃO") }
                    OutlinedButton(onClick = onClose, modifier = Modifier.testTag("edit_close").heightIn(min = 48.dp)) { Text("FECHAR") }
                }
            }
        }
    }
}
