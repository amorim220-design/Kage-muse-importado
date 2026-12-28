package com.example.game.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.game.assets.KageAssetStore
import com.example.game.model.Difficulty
import com.example.game.model.HudSnapshot
import com.example.game.model.ZoneId
import com.example.ui.theme.*

@Composable
fun KageTitleScreen(
    assets: KageAssetStore,
    moveControl: MoveControlSetting,
    difficulty: Difficulty,
    onStartZone: (ZoneId, Difficulty) -> Unit,
    onOpenArena: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var showControlsModal by remember { mutableStateOf(false) }
    var showZones by remember { mutableStateOf(false) }
    var starting by remember { mutableStateOf<ZoneId?>(null) }
    BackHandler(enabled = starting != null || showControlsModal) {
        starting = null
        showControlsModal = false
    }
    val capa = assets.menuCover

    Box(modifier = modifier.fillMaxSize()) {
        if (capa != null) {
            // Capa oficial de Johnny (1870x841): titulo e JOGAR / SELECIONAR ZONA /
            // CONTROLES ja estao desenhados na arte. Nada de texto por cima:
            // so areas clicaveis transparentes alinhadas ao desenho.
            Image(
                bitmap = capa,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                // Retangulo exibido da capa com Crop (mesma conta do ContentScale.Crop)
                val proporcaoCapa = 1870f / 841f
                val larguraExibida = if (maxWidth / maxHeight > proporcaoCapa) maxWidth else maxHeight * proporcaoCapa
                val alturaExibida = if (maxWidth / maxHeight > proporcaoCapa) maxWidth / proporcaoCapa else maxHeight
                val sobraX = (maxWidth - larguraExibida) / 2
                val sobraY = (maxHeight - alturaExibida) / 2

                @Composable
                fun AreaClicavel(
                    x0: Float, y0: Float, x1: Float, y1: Float,
                    tag: String, acao: () -> Unit
                ) {
                    Box(
                        modifier = Modifier
                            .offset(x = sobraX + larguraExibida * x0, y = sobraY + alturaExibida * y0)
                            .size(
                                width = larguraExibida * (x1 - x0),
                                height = alturaExibida * (y1 - y0)
                            )
                            .testTag(tag)
                            .clickable { acao() }
                    )
                }

                // Fracoes medidas na arte 1870x841
                AreaClicavel(0.070f, 0.555f, 0.330f, 0.670f, "title_play_button") {
                    starting = ZoneId.Z01
                }
                AreaClicavel(0.105f, 0.680f, 0.295f, 0.740f, "title_zones_button") {
                    showZones = !showZones
                }
                AreaClicavel(0.125f, 0.770f, 0.275f, 0.830f, "title_controls_button") {
                    showControlsModal = true
                }
            }
        } else {
            // Sem a capa (binario ainda nao subiu): fundo da zona 4 + botoes por codigo
            Image(
                bitmap = assets.zoneArt[3],
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(KageGraphiteDeep.copy(alpha = 0.72f))
            )
            Column(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 32.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = stringResource(R.string.game_title),
                    style = MaterialTheme.typography.displayLarge.copy(color = KageAshText)
                )
                Text(
                    text = stringResource(R.string.game_subtitle),
                    style = MaterialTheme.typography.headlineMedium.copy(color = KageElectricCyan)
                )
                Button(
                    onClick = { starting = ZoneId.Z01 },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = KageCopper,
                        contentColor = KageGraphiteDeep
                    ),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.testTag("title_play_button").height(48.dp)
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(text = stringResource(R.string.menu_play), style = MaterialTheme.typography.labelLarge)
                }
                OutlinedButton(
                    onClick = { showZones = !showZones },
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = KageAshText),
                    modifier = Modifier.testTag("title_zones_button").height(48.dp)
                ) {
                    Text(text = stringResource(R.string.menu_zone_select), style = MaterialTheme.typography.labelLarge)
                }
                OutlinedButton(
                    onClick = { showControlsModal = true },
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = KageAshText),
                    modifier = Modifier.testTag("title_controls_button").height(48.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.HelpOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(text = stringResource(R.string.menu_controls), style = MaterialTheme.typography.labelLarge)
                }
            }
        }

        // ARENA DE TESTE: item novo, canto inferior esquerdo, sem cobrir a arte
        OutlinedButton(
            onClick = onOpenArena,
            shape = RoundedCornerShape(8.dp),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = KageGraphiteDeep.copy(alpha = 0.72f),
                contentColor = KageAmber
            ),
            border = androidx.compose.foundation.BorderStroke(1.5.dp, KageAmber.copy(alpha = 0.85f)),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(start = 16.dp, bottom = 12.dp)
                .testTag("title_arena_button")
                .height(44.dp)
        ) {
            Icon(Icons.Filled.Bolt, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(text = "ARENA DE TESTE", style = MaterialTheme.typography.labelLarge)
        }

        if (showZones) {
            Surface(
                color = KageGraphite.copy(alpha = 0.94f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(end = 16.dp)
                    .border(1.5.dp, KageCopper, RoundedCornerShape(12.dp))
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.menu_zone_select),
                            style = MaterialTheme.typography.labelSmall.copy(color = KageAmber),
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { showZones = false }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Filled.Close, contentDescription = null, tint = KageAshText)
                        }
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(ZoneId.entries) { zone ->
                            ZoneCard(
                                zone = zone,
                                artwork = assets.zoneArt[zone.index],
                                onClick = { starting = zone }
                            )
                        }
                    }
                }
            }
        }

        if (showControlsModal) {
            ControlsHelpModal(moveControl, onDismiss = { showControlsModal = false })
        }
        starting?.let { zone ->
            DifficultyScreen(zone, difficulty, onPick = { onStartZone(zone, it) }, onDismiss = { starting = null })
        }
    }
}

@Composable
private fun ZoneCard(
    zone: ZoneId,
    artwork: androidx.compose.ui.graphics.ImageBitmap,
    onClick: () -> Unit
) {
    Surface(
        color = KageGraphite.copy(alpha = 0.92f),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier
            .width(158.dp)
            .height(142.dp)
            .testTag("zone_card_${zone.code}")
            .border(1.5.dp, KageCopper, RoundedCornerShape(10.dp))
            .clickable { onClick() }
    ) {
        Column {
            Image(
                bitmap = artwork,
                contentDescription = zone.displayName,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(88.dp)
            )
            Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
                Text(
                    text = zone.code,
                    style = MaterialTheme.typography.labelSmall.copy(color = KageElectricCyan)
                )
                Text(
                    text = zone.displayName,
                    style = MaterialTheme.typography.bodyMedium.copy(color = KageAshText, fontSize = 12.sp),
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun KagePauseOverlay(
    hud: HudSnapshot,
    moveControl: MoveControlSetting,
    onDifficulty: (Difficulty) -> Unit,
    onResume: () -> Unit,
    onRestartCheckpoint: () -> Unit,
    onJumpZone: (ZoneId) -> Unit,
    onBackTitle: () -> Unit,
    onEditControls: () -> Unit = {}
) {
    var showControls by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(KageGraphiteDeep.copy(alpha = 0.80f))
            .windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            color = KageGraphite,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .widthIn(max = 540.dp)
                .fillMaxWidth(0.86f)
                .border(1.8.dp, KageCopper, RoundedCornerShape(14.dp))
        ) {
            Column(
                modifier = Modifier
                    .padding(horizontal = 20.dp, vertical = 12.dp)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = stringResource(R.string.paused_title),
                    style = MaterialTheme.typography.headlineMedium.copy(color = KageAmber)
                )
                Text(
                    text = "${hud.zone.code} · ${hud.zone.displayName}  |  Inimigos: ${hud.defeatedCount}/${hud.totalEnemies}  |  R01: ${if (hud.r01Collected) "Coletado" else "Pendente"}",
                    style = MaterialTheme.typography.labelSmall.copy(color = KageMutedText),
                    textAlign = TextAlign.Center
                )

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = onResume,
                        colors = ButtonDefaults.buttonColors(containerColor = KageCopper, contentColor = KageGraphiteDeep),
                        modifier = Modifier
                            .testTag("pause_resume_button")
                            .height(48.dp)
                    ) {
                        Text(stringResource(R.string.menu_continue), style = MaterialTheme.typography.labelLarge)
                    }
                    OutlinedButton(
                        onClick = { showControls = !showControls },
                        border = androidx.compose.foundation.BorderStroke(1.dp, KageElectricCyan),
                        modifier = Modifier
                            .testTag("pause_controls_button")
                            .height(48.dp)
                    ) {
                        Text(
                            text = if (showControls) "OCULTAR TECLAS" else "CONTROLES",
                            style = MaterialTheme.typography.labelLarge.copy(color = KageElectricCyan)
                        )
                    }
                }

                MoveControlPicker(moveControl)
                OutlinedButton(
                    onClick = onEditControls,
                    border = androidx.compose.foundation.BorderStroke(1.dp, KageAmber),
                    modifier = Modifier.testTag("pause_edit_buttons").heightIn(min = 48.dp)
                ) { Text("EDITAR BOTÕES", style = MaterialTheme.typography.labelLarge.copy(color = KageAmber)) }
                DifficultyPicker(hud.difficulty, onDifficulty)

                if (showControls) {
                    ControlsSummaryBox()
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ZoneId.entries.forEach { z ->
                        OutlinedButton(
                            onClick = { onJumpZone(z) },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text(z.code, style = MaterialTheme.typography.labelSmall.copy(color = KageAmber))
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TextButton(
                        onClick = onRestartCheckpoint,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Filled.Replay, contentDescription = null, tint = KageAshText, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.menu_restart_checkpoint), color = KageAshText)
                    }
                    TextButton(
                        onClick = onBackTitle,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text(stringResource(R.string.menu_back_title), color = KageMutedText)
                    }
                }
            }
        }
    }
}

@Composable
fun KageOutcomeOverlay(
    isVictory: Boolean,
    hud: HudSnapshot,
    onDifficulty: (Difficulty) -> Unit,
    onPrimaryAction: () -> Unit,
    onBackTitle: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(KageGraphiteDeep.copy(alpha = 0.84f))
            .windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            color = KageGraphite,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .widthIn(max = 540.dp)
                .fillMaxWidth(0.86f)
                .border(2.dp, if (isVictory) KageElectricCyan else KageDangerRed, RoundedCornerShape(14.dp))
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = stringResource(if (isVictory) R.string.victory_title else R.string.defeat_title),
                    style = MaterialTheme.typography.headlineMedium.copy(
                        color = if (isVictory) KageElectricCyan else KageDangerRed
                    ),
                    textAlign = TextAlign.Center
                )
                Text(
                    text = stringResource(if (isVictory) R.string.victory_subtitle else R.string.defeat_subtitle),
                    style = MaterialTheme.typography.bodyMedium.copy(color = KageAshText),
                    textAlign = TextAlign.Center
                )
                if (isVictory) {
                    Text(
                        text = "Modo: ${hud.difficulty.title.lowercase().replaceFirstChar(Char::uppercase)}  ·  Inimigos derrotados: ${hud.defeatedCount}/${hud.totalEnemies}  ·  Registro R01: ${if (hud.r01Collected) "Encontrado" else "Não coletado"}",
                        style = MaterialTheme.typography.labelSmall.copy(color = KageAmber)
                    )
                }
                // After a fall the mode can change at no cost: the stage goes on from the same checkpoint
                if (!isVictory) DifficultyPicker(hud.difficulty, onDifficulty)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(
                        onClick = onPrimaryAction,
                        colors = ButtonDefaults.buttonColors(containerColor = KageCopper, contentColor = KageGraphiteDeep),
                        modifier = Modifier
                            .testTag("outcome_primary_button")
                            .height(48.dp)
                    ) {
                        Text(
                            text = stringResource(if (isVictory) R.string.menu_restart_stage else R.string.menu_restart_checkpoint),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                    OutlinedButton(
                        onClick = onBackTitle,
                        modifier = Modifier
                            .testTag("outcome_title_button")
                            .height(48.dp)
                    ) {
                        Text(stringResource(R.string.menu_back_title), color = KageAshText)
                    }
                }
            }
        }
    }
}

@Composable
private fun ControlsHelpModal(moveControl: MoveControlSetting, onDismiss: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(KageGraphiteDeep.copy(alpha = 0.86f))
            .clickable { onDismiss() },
        contentAlignment = Alignment.Center
    ) {
        Surface(
            color = KageGraphite,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .widthIn(max = 500.dp)
                .fillMaxWidth(0.90f)
                .border(1.5.dp, KageCopper, RoundedCornerShape(14.dp))
                .clickable(enabled = false) {}
        ) {
            Column(
                modifier = Modifier
                    .padding(18.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.menu_controls),
                        style = MaterialTheme.typography.headlineMedium.copy(color = KageAmber)
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.cd_close), tint = KageAshText)
                    }
                }
                MoveControlPicker(moveControl)
                ControlsSummaryBox()
            }
        }
    }
}

@Composable
private fun ControlsSummaryBox() {
    Surface(
        color = KageGraphiteDeep.copy(alpha = 0.78f),
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, KageIndigoLight, RoundedCornerShape(8.dp))
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text("COMBOS E GOLPES DE KATANA:", style = MaterialTheme.typography.labelSmall.copy(color = KageElectricCyan))
            Text("• Leve (J/Z ou ATACAR): 5 cortes em sequência, com rajada e giro no fim, e recomeça sem parar", style = MaterialTheme.typography.bodyMedium.copy(color = KageAshText))
            Text("• Pesado (H/U/V ou PESADO): Corte Pesado → Corte Cruzado → Quebra-Chão", style = MaterialTheme.typography.bodyMedium.copy(color = KageAshText))
            Text("• Lançar (1 ou 2 leves → PESADO): ergue os inimigos · No ar: 4 cortes · Acertar no ar devolve um salto · PESADO no ar: mergulho", style = MaterialTheme.typography.bodyMedium.copy(color = KageAshText))
            Text("• Cima e baixo (toque em ATACAR e deslize, ou aponte o analógico): corte alto · no ar, o corte baixo quica no inimigo", style = MaterialTheme.typography.bodyMedium.copy(color = KageAshText))
            Text("• Trovão (3 leves → PESADO): Estocada · (4 ou 5 leves → PESADO): Fecho do Trovão", style = MaterialTheme.typography.bodyMedium.copy(color = KageAshText))
            Text("• Dash (DASH → ATACAR): Estocada · (DASH → PESADO): Corte Fantasma, atravessa e corta pelas costas", style = MaterialTheme.typography.bodyMedium.copy(color = KageAshText))
            Text("• Contra-Golpe (APARO PERFEITO → ATACAR). Dash, salto e aparo cortam qualquer golpe", style = MaterialTheme.typography.bodyMedium.copy(color = KageAshText))
            Spacer(Modifier.height(2.dp))
            Text("MOVIMENTO & PODERES: A/D correr · Espaço saltar · Shift/L dash · Ctrl/C aparar · K/X/1 Relâmpago · Q curar · E ler R01", style = MaterialTheme.typography.labelSmall.copy(color = KageAmber))
        }
    }
}
