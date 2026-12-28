package com.example.game.ui

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.game.model.Difficulty
import com.example.game.model.ZoneId
import com.example.ui.theme.*

/** The difficulty chosen last, remembered between sessions. */
class DifficultySetting(context: Context) {
    private val prefs = context.getSharedPreferences("jogo", Context.MODE_PRIVATE)

    var mode by mutableStateOf(Difficulty.entries.firstOrNull { it.name == prefs.getString("dificuldade", null) } ?: Difficulty.NORMAL)
        private set

    fun choose(difficulty: Difficulty) {
        mode = difficulty
        prefs.edit().putString("dificuldade", difficulty.name).apply()
    }
}

private val Difficulty.color: Color
    get() = when (this) {
        Difficulty.EASY -> Color(0xFF7BD88F)
        Difficulty.NORMAL -> KageElectricCyan
        Difficulty.HARD -> KageAmber
        Difficulty.NIGHTMARE -> KageDangerRed
    }

/** Shown before every start: one tap on a card picks the mode and begins. */
@Composable
fun DifficultyScreen(zone: ZoneId, current: Difficulty, onPick: (Difficulty) -> Unit, onDismiss: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(KageGraphiteDeep.copy(alpha = 0.88f))
            .clickable(remember { MutableInteractionSource() }, indication = null) { onDismiss() }
            .windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxWidth(0.94f)
                .clickable(remember { MutableInteractionSource() }, indication = null) {}
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(R.string.difficulty_title), style = MaterialTheme.typography.headlineMedium.copy(color = KageAmber))
                    Text("${zone.code} · ${zone.displayName}", style = MaterialTheme.typography.labelSmall.copy(color = KageMutedText))
                }
                IconButton(onClick = onDismiss, modifier = Modifier.align(Alignment.CenterEnd)) {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.cd_close), tint = KageAshText)
                }
            }
            Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                for (mode in Difficulty.entries) {
                    val last = mode == current
                    Surface(
                        onClick = { onPick(mode) },
                        color = if (last) KageIndigo else KageGraphite,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(if (last) 2.5.dp else 1.2.dp, if (last) mode.color else mode.color.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .testTag("difficulty_${mode.name}")
                            .semantics { selected = last }
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row {
                                for (k in 0..mode.ordinal) Icon(Icons.Filled.Bolt, contentDescription = null, tint = mode.color, modifier = Modifier.size(26.dp))
                            }
                            Text(mode.title, style = MaterialTheme.typography.labelLarge.copy(color = mode.color, fontSize = 17.sp))
                            Text(mode.summary, style = MaterialTheme.typography.bodyMedium.copy(color = KageAshText), textAlign = TextAlign.Center)
                            Spacer(Modifier.weight(1f))
                            Text(
                                text = if (last) stringResource(R.string.difficulty_last) else "",
                                style = MaterialTheme.typography.labelSmall.copy(color = KageMutedText, fontSize = 10.sp)
                            )
                        }
                    }
                }
            }
        }
    }
}

/** The same choice in one line, for the pause and after a fall. */
@Composable
fun DifficultyPicker(current: Difficulty, onPick: (Difficulty) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        for (mode in Difficulty.entries) {
            val on = mode == current
            OutlinedButton(
                onClick = { onPick(mode) },
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(if (on) 2.dp else 1.dp, if (on) mode.color else KageIndigoLight),
                colors = ButtonDefaults.outlinedButtonColors(containerColor = if (on) KageIndigo else Color.Transparent),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("pick_${mode.name}")
                    .semantics { selected = on }
            ) {
                Text(mode.title, style = MaterialTheme.typography.labelSmall.copy(color = if (on) mode.color else KageAshText))
            }
        }
    }
}
