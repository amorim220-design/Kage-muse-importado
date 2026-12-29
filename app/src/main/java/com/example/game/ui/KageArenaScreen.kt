package com.example.game.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.game.assets.KageAssetStore
import com.example.game.assets.KageFrames
import com.example.game.audio.CombatSounds
import androidx.compose.ui.platform.LocalContext
import com.example.ui.theme.*
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/**
 * Arena de teste simples para avaliar o personagem (V01/V02/V03) contra o B01.
 * Nao e uma fase: chao plano, um inimigo de treino e todos os movimentos.
 * V02/V03 usam os frames V01 com brilho/poder proprios ate os sprites
 * dedicados (assets/sprites/v02 e v03) subirem; o rotulo avisa na tela.
 */
@Composable
fun KageArenaScreen(
    assets: KageAssetStore,
    onExit: () -> Unit,
    modifier: Modifier = Modifier
) {
    var versao by remember { mutableIntStateOf(1) }
    val frames: KageFrames = when (versao) {
        2 -> assets.kageFramesV02
        3 -> assets.kageFramesV03
        else -> assets.kageFramesV01
    }
    val spritesProprios = when (versao) {
        2 -> assets.kageV02TemSpritesProprios
        3 -> assets.kageV03TemSpritesProprios
        else -> true
    }
    val corBrilho = when (versao) {
        3 -> KageElectricCyan
        2 -> Color(0xFF7FD8E8)
        else -> Color.Transparent
    }
    val forcaBrilho = when (versao) {
        3 -> 0.55f
        2 -> 0.28f
        else -> 0f
    }

    // Kit de jogabilidade por versao (dano em pontos, vida = 100)
    // V01: 1 espada, rapido e fraco, sem poder. V02: 2 espadas + escudo.
    // V03: rodopio, raios e dano maximo.
    val danoGolpe = when (versao) { 3 -> 16f; 2 -> 10f; else -> 6f }
    val velocidadeAndar = when (versao) { 3 -> 0.44f; 2 -> 0.38f; else -> 0.30f }
    val velocidadeDash = when (versao) { 3 -> 1.10f; 2 -> 0.95f; else -> 0.80f }
    val duracaoAtaque = when (versao) { 3 -> 0.55f; 2 -> 0.34f; else -> 0.42f }
    val defesa = when (versao) { 3 -> 0.70f; 2 -> 0.55f; else -> 1.0f } // fracao do dano recebido
    val contexto = LocalContext.current
    val sons = remember { CombatSounds(contexto.applicationContext) }
    DisposableEffect(sons) { onDispose { sons.release() } }

    // Estado do jogador (posicoes em fracao da largura, chao em fracao da altura)
    var px by remember { mutableFloatStateOf(0.25f) }
    var py by remember { mutableFloatStateOf(0f) } // altura acima do chao, fracao
    var vy by remember { mutableFloatStateOf(0f) }
    var olhandoDireita by remember { mutableStateOf(true) }
    var andando by remember { mutableIntStateOf(0) } // -1, 0, 1 (derivado do analogico)
    var eixoAnalogico by remember { mutableFloatStateOf(0f) } // -1..1, intensidade proporcional
    var acao by remember { mutableStateOf("idle") }
    var acaoTempo by remember { mutableFloatStateOf(0f) }
    var golpe by remember { mutableIntStateOf(1) }
    var vidaJogador by remember { mutableFloatStateOf(1f) }
    var poderTempo by remember { mutableFloatStateOf(0f) }

    // Inimigo de treino (B01)
    var ex by remember { mutableFloatStateOf(0.72f) }
    var vidaInimigo by remember { mutableFloatStateOf(1f) }
    var inimigoTempo by remember { mutableFloatStateOf(0f) }
    var inimigoAtacando by remember { mutableStateOf(false) }
    // B01 de verdade na arena: fase, acao atual e ciclo de golpes
    var inimigoFase by remember { mutableIntStateOf(1) }
    var inimigoAcao by remember { mutableStateOf("andar") }
    var inimigoAcaoTempo by remember { mutableFloatStateOf(0f) }
    var inimigoAcaoTotal by remember { mutableFloatStateOf(1f) }
    var inimigoGolpes by remember { mutableIntStateOf(0) }
    var inimigoMorteTempo by remember { mutableFloatStateOf(0f) }
    var relogio by remember { mutableFloatStateOf(0f) }

    fun iniciarAcao(nome: String, duracao: Float) {
        acao = nome
        acaoTempo = duracao
    }

    LaunchedEffect(Unit) {
        var ultimo = 0L
        while (true) {
            withFrameNanos { agora ->
                if (ultimo == 0L) ultimo = agora
                val dt = ((agora - ultimo) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                ultimo = agora
                relogio += dt
                if (poderTempo > 0f) poderTempo -= dt

                // Movimento horizontal
                val velocidade = when (acao) {
                    "dash" -> velocidadeDash
                    else -> velocidadeAndar
                }
                if (acao == "dash") {
                    px += (if (olhandoDireita) 1f else -1f) * velocidade * dt
                } else if (eixoAnalogico != 0f && acaoTempo <= 0f) {
                    // Analogico proporcional: empurrado pouco = caminhada, ate o fim = corrida
                    px += eixoAnalogico * velocidade * dt
                    olhandoDireita = eixoAnalogico > 0
                }
                px = px.coerceIn(0.05f, 0.95f)

                // Pulo / gravidade
                if (py > 0f || vy > 0f) {
                    vy -= 2.6f * dt
                    py = max(0f, py + vy * dt)
                    if (py == 0f) vy = 0f
                }

                // Fim das acoes temporizadas
                if (acaoTempo > 0f) {
                    acaoTempo -= dt
                    if (acaoTempo <= 0f) acao = "idle"
                }

                // B01: aproxima, telegrafa e golpeia; aos 50% transforma
                inimigoTempo -= dt
                if (inimigoAcaoTempo > 0f) inimigoAcaoTempo -= dt
                val distancia = ex - px
                if (vidaInimigo <= 0f) {
                    inimigoMorteTempo += dt
                    inimigoAcao = "morte"
                } else if (inimigoAcao == "transformacao") {
                    if (inimigoAcaoTempo <= 0f) { inimigoAcao = "andar"; inimigoTempo = 0.8f }
                } else if (inimigoFase == 1 && vidaInimigo <= 0.5f) {
                    inimigoFase = 2
                    inimigoAcao = "transformacao"
                    inimigoAcaoTotal = 1.5f; inimigoAcaoTempo = 1.5f
                    inimigoAtacando = false
                    sons.play("coluna")
                } else if (inimigoAcaoTempo > 0f) {
                    // Golpe em andamento: investida avanca, salto fecha distancia
                    if (inimigoAcao == "investida") ex = (ex - (if (distancia > 0) 1f else -1f) * 0.30f * dt).coerceIn(0.08f, 0.95f)
                    if (inimigoAcao == "salto") ex = (ex - (if (distancia > 0) 1f else -1f) * 0.18f * dt).coerceIn(0.08f, 0.95f)
                    // Dano no impacto (segunda metade da animacao), uma vez por golpe
                    if (inimigoAtacando && inimigoAcaoTempo < inimigoAcaoTotal * 0.45f) {
                        inimigoAtacando = false
                        val alcanceGolpe = when (inimigoAcao) {
                            "sino", "pedra", "brasas" -> 0.55f
                            "investida", "salto" -> 0.22f
                            else -> 0.30f
                        }
                        if (abs(distancia) < alcanceGolpe) {
                            if (acao == "parry") {
                                sons.play("aparo")
                                if (versao == 3) { vidaInimigo = max(0f, vidaInimigo - 0.08f); sons.play("raio") }
                            } else if (acao == "escudo") {
                                sons.play("bloqueio")
                            } else if (acao != "dash" && py < 0.08f) {
                                vidaJogador = max(0f, vidaJogador - 0.10f * defesa)
                                sons.play("dano")
                            }
                        }
                        sons.play("pancada")
                    }
                } else if (inimigoTempo <= 0f && abs(distancia) < 0.62f) {
                    // Escolhe o golpe do ciclo da fase e telegrafa (preparo visivel)
                    inimigoAcao = if (inimigoFase == 2) when (inimigoGolpes % 3) {
                        0 -> "soco_duplo"; 1 -> "investida"; else -> "brasas"
                    } else if (abs(distancia) > 0.34f) when (inimigoGolpes % 3) {
                        0 -> "pedra"; 1 -> "sino"; else -> "salto"
                    } else if (inimigoGolpes % 2 == 0) "soco" else "varredura"
                    inimigoGolpes++
                    inimigoAcaoTotal = 1.15f; inimigoAcaoTempo = 1.15f
                    inimigoAtacando = true
                    inimigoTempo = 2.1f
                } else {
                    inimigoAcao = "andar"
                    if (abs(distancia) > 0.20f) ex -= (if (distancia > 0) 1f else -1f) * 0.055f * dt
                }
            }
        }
    }

    val frameJogador = when {
        acao == "cura" && frames.heal.isNotEmpty() -> frames.heal[
            ((1.5f - acaoTempo) / 1.5f * frames.heal.size).toInt().coerceIn(0, frames.heal.size - 1)]
        acao == "atk" -> {
            val lista = when (golpe) {
                2 -> frames.atk2
                3 -> frames.atk3
                else -> frames.atk1
            }
            val passo = ((duracaoAtaque - acaoTempo) / duracaoAtaque * lista.size).toInt().coerceIn(0, lista.size - 1)
            lista[passo]
        }
        acao == "parry" || acao == "escudo" -> frames.parry[
            ((0.5f - acaoTempo) / 0.5f * frames.parry.size).toInt().coerceIn(0, frames.parry.size - 1)]
        acao == "dash" -> frames.dash[((0.28f - acaoTempo) / 0.28f * frames.dash.size).toInt().coerceIn(0, frames.dash.size - 1)]
        py > 0.02f -> frames.jump[if (vy > 0.25f) 1 else if (vy > -0.25f) 3 else 4]
        eixoAnalogico != 0f -> {
            val intensidade = abs(eixoAnalogico)
            when {
                // Padrao refinado: caminhada devagar, corrida a 24fps empurrando ate o fim
                frames.walk.isNotEmpty() && intensidade < 0.68f ->
                    frames.walk[((relogio * 18f).toInt() % frames.walk.size + frames.walk.size) % frames.walk.size]
                frames.run.size > 14 ->
                    frames.run[((relogio * 24f).toInt() % frames.run.size + frames.run.size) % frames.run.size]
                versao == 3 -> frames.run[((relogio * (8f + 8f * intensidade)).toInt() % frames.run.size + frames.run.size) % frames.run.size]
                versao == 1 -> frames.run[((relogio * (7f + 7f * intensidade)).toInt() % frames.run.size + frames.run.size) % frames.run.size]
                else -> frames.run[((relogio * (6f + 6f * intensidade)).toInt() % frames.run.size + frames.run.size) % frames.run.size]
            }
        }
        else -> frames.idle[((relogio * 12f).toInt() % frames.idle.size + frames.idle.size) % frames.idle.size]
    }
    val frameInimigo = run {
        val anims = assets.b01Anims
        if (anims == null) {
            when {
                vidaInimigo <= 0f -> assets.b01Dead
                inimigoAtacando -> assets.b01P1Swipe
                else -> assets.b01P1Walk
            }
        } else {
            val lista = anims[inimigoAcao] ?: anims.getValue("idle")
            val idx = when (inimigoAcao) {
                "andar", "idle" -> ((relogio * 8f).toInt() % lista.size + lista.size) % lista.size
                "morte" -> ((inimigoMorteTempo / 1.5f) * lista.size).toInt().coerceIn(0, lista.size - 1)
                else -> (((inimigoAcaoTotal - inimigoAcaoTempo) / inimigoAcaoTotal) * lista.size)
                    .toInt().coerceIn(0, lista.size - 1)
            }
            lista[idx]
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(KageGraphiteDeep)
    ) {
        val largura = maxWidth
        val altura = maxHeight
        val chaoY = altura * 0.78f
        val alturaJogador = altura * 0.46f
        // Geometria por formato, mesma altura do personagem e mesma linha dos pes:
        // antigo 260x210 (personagem 174px), V01 512x432 (296px, pivo 227,418),
        // V01 video 416x552 (personagem ~514px, pivo 200,539),
        // V03 eletrico 640x360 (personagem ~323px, pivo medido 272,347)
        val refinado = frameJogador.width == 640 && frameJogador.height == 400
        val eletrico = !refinado && frameJogador.width >= 640
        val video = !eletrico && !refinado && frameJogador.width in 400..511
        val novo = !eletrico && !refinado && !video && frameJogador.width >= 512
        val alturaImagem = when {
            refinado -> alturaJogador * (400f / 300f) / (210f / 174f)
            eletrico -> alturaJogador * (360f / 323f) / (210f / 174f)
            video -> alturaJogador * (552f / 514f) / (210f / 174f)
            novo -> alturaJogador * (432f / 296f) / (210f / 174f)
            else -> alturaJogador
        }
        val larguraJogador = alturaImagem * (frameJogador.width.toFloat() / frameJogador.height.toFloat())
        val pivoX = when { refinado -> 0.5f; eletrico -> 272f / 640f; video -> 200f / 416f; novo -> 227f / 512f; else -> 0.5f }
        val pivoY = when { refinado -> 1f; eletrico -> 347f / 360f; video -> 539f / 552f; novo -> 418f / 432f; else -> 202f / 210f }
        val b01Animado = frameInimigo.width == 600 && frameInimigo.height == 800
        val alturaInimigo = if (b01Animado) altura * 1.0f else altura * 0.52f
        val larguraInimigo = if (b01Animado) alturaInimigo * (600f / 800f) else alturaInimigo * (360f / 340f)

        Image(
            bitmap = assets.zoneArt[3],
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(KageGraphiteDeep.copy(alpha = 0.45f))
        )
        // Chao da arena
        Box(
            modifier = Modifier
                .offset(y = chaoY)
                .fillMaxWidth()
                .height(altura - chaoY)
                .background(KageGraphite.copy(alpha = 0.85f))
        )

        // Brilho da versao atras do jogador
        if (forcaBrilho > 0f) {
            Box(
                modifier = Modifier
                    .offset(
                        x = largura * px - alturaJogador * 0.55f,
                        y = chaoY - alturaJogador - altura * py - alturaJogador * 0.12f
                    )
                    .size(alturaJogador * 1.1f)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                corBrilho.copy(alpha = forcaBrilho),
                                Color.Transparent
                            )
                        )
                    )
            )
        }

        Image(
            bitmap = frameJogador,
            contentDescription = null,
            modifier = Modifier
                .offset(
                    x = largura * px - larguraJogador * (if (olhandoDireita) pivoX else 1f - pivoX),
                    y = chaoY - alturaImagem * pivoY - altura * py
                )
                .size(width = larguraJogador, height = alturaImagem)
                .graphicsLayer {
                        scaleX = if (olhandoDireita) 1f else -1f
                        // Sem rotacao por codigo: os sprites eletricos do V03 ja giram no desenho
                        rotationZ = 0f
                    }
        )
        Image(
            bitmap = frameInimigo,
            contentDescription = null,
            modifier = Modifier
                .offset(x = largura * ex - larguraInimigo / 2, y = chaoY - alturaInimigo)
                .size(width = larguraInimigo, height = alturaInimigo)
                .graphicsLayer { scaleX = if (ex > px) -1f else 1f }
        )

        // Faiscas ambientes subindo do chao (pedido de Johnny, 29/12/2026)
        Canvas(modifier = Modifier.fillMaxSize()) {
            for (s in 0 until 26) {
                val ciclo = 2.6f + 0.37f * (s % 5)
                val t = ((relogio / ciclo) + s * 0.618f) % 1f
                val pick = kotlin.math.sin(s * 12.9898f) * 43758.547f
                val baseX = (pick - kotlin.math.floor(pick)).toFloat()
                val x = size.width * baseX + size.height * 0.03f * kotlin.math.sin(relogio * 1.6f + s * 2.3f) * t
                val y = size.height * 0.78f - size.height * 0.34f * t
                val alpha = (kotlin.math.sin(t * 3.1416f) * 0.85f).coerceIn(0f, 1f)
                val cor = if (s % 3 == 0) Color(0xFF7FE8FF) else Color(0xFFFFC46B)
                val r = size.height * (0.0035f + 0.003f * (s % 3))
                drawCircle(cor.copy(alpha = alpha * 0.28f), r * 2.6f, Offset(x, y), blendMode = androidx.compose.ui.graphics.BlendMode.Plus)
                drawCircle(cor.copy(alpha = alpha), r, Offset(x, y), blendMode = androidx.compose.ui.graphics.BlendMode.Plus)
            }
        }

        // Segundo arco de corte (V02, duas espadas) e arco do rodopio (V03)
        if (acao == "atk" && versao > 1) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val centro = Offset(size.width * px, size.height * 0.78f - alturaJogador.toPx() * 0.55f - size.height * py)
                val raio = alturaJogador.toPx() * 0.62f
                val sentido = if (olhandoDireita) 1f else -1f
                drawArc(
                    color = if (versao == 3) KageElectricCyan else Color(0xFFBFEFFF),
                    startAngle = if (sentido > 0) -70f else 110f,
                    sweepAngle = 140f * sentido,
                    useCenter = false,
                    topLeft = Offset(centro.x - raio, centro.y - raio),
                    size = androidx.compose.ui.geometry.Size(raio * 2, raio * 2),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = if (versao == 3) 7f else 5f)
                )
                if (versao == 2) {
                    drawArc(
                        color = Color(0xFF7FD8E8),
                        startAngle = if (sentido > 0) 30f else 10f,
                        sweepAngle = 120f * sentido,
                        useCenter = false,
                        topLeft = Offset(centro.x - raio * 0.82f, centro.y - raio * 0.82f),
                        size = androidx.compose.ui.geometry.Size(raio * 1.64f, raio * 1.64f),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 4f)
                    )
                }
            }
        }

        // Raios do poder (V02 discreto, V03 tempestade, V01 quase nada)
        if (poderTempo > 0f && versao > 1) {
            val qtd = if (versao == 3) 9 else 3
            Canvas(modifier = Modifier.fillMaxSize()) {
                val rnd = Random((relogio * 24).toInt())
                val centro = Offset(size.width * px, size.height * 0.78f - alturaJogador.toPx() * 0.55f - size.height * py)
                repeat(qtd) {
                    var ponto = centro
                    repeat(4) {
                        val proximo = Offset(
                            ponto.x + (rnd.nextFloat() - 0.5f) * size.width * 0.16f,
                            ponto.y + (rnd.nextFloat() - 0.5f) * size.height * 0.20f
                        )
                        drawLine(corBrilho, ponto, proximo, strokeWidth = if (versao == 3) 3.5f else 2f)
                        ponto = proximo
                    }
                }
            }
        }

        // Topo: versao, vidas, sair
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "ARENA DE TESTE",
                style = MaterialTheme.typography.labelSmall.copy(color = KageAmber)
            )
            listOf(1, 2, 3).forEach { v ->
                val nome = when (v) {
                    1 -> "V01 SOBREVIVENTE"
                    2 -> "V02 ELITE"
                    else -> "V03 TEMPESTADE"
                }
                if (v == versao) {
                    Button(
                        onClick = { versao = v },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = KageCopper,
                            contentColor = KageGraphiteDeep
                        ),
                        modifier = Modifier.testTag("arena_versao_$v").height(40.dp)
                    ) { Text(nome, style = MaterialTheme.typography.labelSmall) }
                } else {
                    OutlinedButton(
                        onClick = { versao = v },
                        modifier = Modifier.testTag("arena_versao_$v").height(40.dp)
                    ) { Text(nome, style = MaterialTheme.typography.labelSmall.copy(color = KageAshText)) }
                }
            }
            Spacer(Modifier.weight(1f))
            Column(modifier = Modifier.width(150.dp)) {
                Text("KAGE", style = MaterialTheme.typography.labelSmall.copy(color = KageAshText))
                Box(
                    Modifier.fillMaxWidth().height(8.dp)
                        .background(KageGraphite)
                        .border(1.dp, KageCopper)
                ) {
                    Box(
                        Modifier.fillMaxWidth(vidaJogador).height(8.dp)
                            .background(KageElectricCyan)
                    )
                }
                Text(if (inimigoFase == 2) "B01 GUARDIAO DE CINZAS — ETAPA II" else "B01 GUARDIAO DE CINZAS", style = MaterialTheme.typography.labelSmall.copy(color = KageAshText))
                Box(
                    Modifier.fillMaxWidth().height(8.dp)
                        .background(KageGraphite)
                        .border(1.dp, KageCopper)
                ) {
                    Box(
                        Modifier.fillMaxWidth(vidaInimigo).height(8.dp)
                            .background(KageDangerRed)
                    )
                }
            }
            OutlinedButton(
                onClick = {
                    vidaJogador = 1f
                    vidaInimigo = 1f
                    inimigoFase = 1
                    inimigoAcao = "andar"
                    inimigoAcaoTempo = 0f
                    inimigoGolpes = 0
                    inimigoMorteTempo = 0f
                    px = 0.25f
                    ex = 0.72f
                },
                modifier = Modifier.height(40.dp)
            ) { Text("RESET", style = MaterialTheme.typography.labelSmall.copy(color = KageAshText)) }
            OutlinedButton(
                onClick = onExit,
                modifier = Modifier.testTag("arena_sair").height(40.dp)
            ) { Text("SAIR", style = MaterialTheme.typography.labelSmall.copy(color = KageAshText)) }
        }

        if (!spritesProprios) {
            Text(
                text = "V0$versao: brilho e poder da versao; sprites proprios ainda nao subiram (mostrando V01)",
                style = MaterialTheme.typography.labelSmall.copy(color = KageAmber),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 56.dp)
                    .background(KageGraphiteDeep.copy(alpha = 0.75f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }

        // Controles
        // Controle analogico (joystick virtual) a esquerda, no lugar das setas
        AnalogicoArena(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(18.dp)
        ) { eixo ->
            eixoAnalogico = eixo
            andando = when { eixo > 0.12f -> 1; eixo < -0.12f -> -1; else -> 0 }
        }
        Row(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            BotaoToque("PULAR", "arena_pular") {
                if (py == 0f) vy = 1.15f
            }
            BotaoToque("DASH", "arena_dash") { iniciarAcao("dash", 0.28f) }
            BotaoToque(if (versao == 3) "RODOPIO" else "ATACAR", "arena_atacar") {
                iniciarAcao("atk", duracaoAtaque)
                golpe = golpe % 3 + 1
                sons.play(when (versao) { 3 -> "corte3"; 2 -> "corte2"; else -> "corte" })
                // V03 acerta dos dois lados (giro); V01/V02 so na frente
                val alcance = if (versao == 3) abs(ex - px)
                    else if (olhandoDireita) ex - px else px - ex
                if (alcance in 0f..0.26f && vidaInimigo > 0f && inimigoAcao != "transformacao") {
                    vidaInimigo = max(0f, vidaInimigo - danoGolpe / 100f)
                    sons.play(if (versao == 1) "acerto" else "forte")
                    ex = min(0.95f, max(0.05f, ex + if (olhandoDireita) 0.015f else -0.015f))
                }
            }
            BotaoToque("CURA", "arena_cura") {
                iniciarAcao("cura", 1.5f)
                vidaJogador = min(1f, vidaJogador + 0.25f)
            }
            BotaoToque("PARRY", "arena_parry") {
                iniciarAcao("parry", if (versao == 2) 0.65f else 0.5f)
            }
            BotaoToque(
                when (versao) { 3 -> "PODER"; 2 -> "ESCUDO"; else -> "SEM PODER" },
                "arena_poder"
            ) {
                when (versao) {
                    3 -> {
                        poderTempo = 0.9f
                        sons.play("trovao")
                        if (abs(ex - px) < 0.38f && vidaInimigo > 0f && inimigoAcao != "transformacao") {
                            vidaInimigo = max(0f, vidaInimigo - 0.25f)
                        }
                    }
                    2 -> {
                        iniciarAcao("escudo", 0.8f)
                        sons.play("bloqueio")
                        if (abs(ex - px) < 0.22f) {
                            ex = min(0.95f, max(0.05f, ex + if (ex > px) 0.05f else -0.05f))
                        }
                    }
                    else -> Unit // V01 nao tem poder
                }
            }
        }
    }
}

@Composable
private fun BotaoToque(rotulo: String, tag: String, acao: () -> Unit) {
    OutlinedButton(
        onClick = acao,
        shape = RoundedCornerShape(10.dp),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = KageGraphite.copy(alpha = 0.80f),
            contentColor = KageAshText
        ),
        border = androidx.compose.foundation.BorderStroke(1.5.dp, KageElectricCyan.copy(alpha = 0.8f)),
        modifier = Modifier.testTag(tag).height(52.dp)
    ) {
        Text(rotulo, style = MaterialTheme.typography.labelSmall)
    }
}

/**
 * Joystick analogico da arena: base fixa a esquerda, manete segue o dedo na
 * horizontal com intensidade proporcional (-1..1) e zona morta de 0,12.
 * Soltar volta ao centro e zera o eixo.
 */
@Composable
private fun AnalogicoArena(modifier: Modifier = Modifier, aoMudar: (Float) -> Unit) {
    var deslocamento by remember { mutableFloatStateOf(0f) } // -1..1
    Box(
        modifier = modifier
            .size(132.dp)
            .background(KageGraphite.copy(alpha = 0.55f), RoundedCornerShape(66.dp))
            .border(1.5.dp, KageCopper.copy(alpha = 0.8f), RoundedCornerShape(66.dp))
            .testTag("arena_analogico")
            .pointerInput(Unit) {
                val raio = size.width / 2f
                detectDragGestures(
                    onDragStart = { toque ->
                        val eixo = ((toque.x - raio) / raio).coerceIn(-1f, 1f)
                        deslocamento = eixo
                        aoMudar(if (abs(eixo) < 0.12f) 0f else eixo)
                    },
                    onDragEnd = { deslocamento = 0f; aoMudar(0f) },
                    onDragCancel = { deslocamento = 0f; aoMudar(0f) }
                ) { mudanca, _ ->
                    mudanca.consume()
                    val eixo = ((mudanca.position.x - raio) / raio).coerceIn(-1f, 1f)
                    deslocamento = eixo
                    aoMudar(if (abs(eixo) < 0.12f) 0f else eixo)
                }
            },
        contentAlignment = Alignment.Center
    ) {
        // Trilho horizontal
        Box(
            Modifier
                .fillMaxWidth(0.78f)
                .height(4.dp)
                .background(KageCopper.copy(alpha = 0.45f), RoundedCornerShape(2.dp))
        )
        // Manete
        Box(
            Modifier
                .offset(x = (deslocamento * 40).dp)
                .size(52.dp)
                .background(KageIndigo.copy(alpha = 0.85f), RoundedCornerShape(26.dp))
                .border(2.dp, KageElectricCyan.copy(alpha = 0.85f), RoundedCornerShape(26.dp))
        )
    }
}
