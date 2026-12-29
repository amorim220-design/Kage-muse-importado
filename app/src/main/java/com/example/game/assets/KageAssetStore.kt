package com.example.game.assets

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.example.game.render.BodyShape
import com.example.game.render.BodyShapes
import com.example.game.render.CombatSheets
import com.example.game.render.SceneSheets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Loads and caches all real pre-processed KAGE F01 artwork:
 * - 6 parallax layers (F01-L00 .. F01-L05)
 * - 4 zone artworks (F01-Z01_A .. F01-Z04_A)
 * - 64 cut-out transparent poses for Kage, E01, E02, and B01
 */
class KageFrames(
    val idle: List<ImageBitmap>,
    val run: List<ImageBitmap>,
    val jump: List<ImageBitmap>,
    val atk1: List<ImageBitmap>,
    val atk2: List<ImageBitmap>,
    val atk3: List<ImageBitmap>,
    val parry: List<ImageBitmap>,
    val dash: List<ImageBitmap>,
    val stance: ImageBitmap,
    // Animacoes novas do padrao refinado (vazias nos formatos antigos)
    val walk: List<ImageBitmap> = emptyList(),
    val heal: List<ImageBitmap> = emptyList(),
    val hurt: List<ImageBitmap> = emptyList(),
    val dead: List<ImageBitmap> = emptyList()
)

class KageAssetStore(
    val l00Sky: ImageBitmap,
    val l01Mountains: ImageBitmap,
    val l02Midground: ImageBitmap,
    val yard: ImageBitmap,
    val l03NearBg: ImageBitmap,
    val l03End: ImageBitmap,
    val l04Terrain: ImageBitmap,
    val l05Foreground: ImageBitmap,
    val zoneArt: List<ImageBitmap>,
    // Capa oficial do menu (assets/menu/capa_kage.jpg); null enquanto o binario nao subir
    val menuCover: ImageBitmap?,
    // Frames do jogador por versao (V02/V03 caem para V01 ate os sprites proprios subirem)
    val kageFramesV01: KageFrames,
    val kageFramesV02: KageFrames,
    val kageFramesV03: KageFrames,
    val kageV02TemSpritesProprios: Boolean,
    val kageV03TemSpritesProprios: Boolean,
    // Kage sprites
    val kageIdle: List<ImageBitmap>,
    val kageRun: List<ImageBitmap>,
    val kageJump: List<ImageBitmap>,
    val kageAtk1: List<ImageBitmap>,
    val kageAtk2: List<ImageBitmap>,
    val kageAtk3: List<ImageBitmap>,
    val kageParry: List<ImageBitmap>,
    val kageDash: List<ImageBitmap>,
    val kageStance: ImageBitmap,
    // E01 Errante de Cinza
    val e01Idle: ImageBitmap,
    val e01Walk: List<ImageBitmap>,
    val e01Windup: ImageBitmap,
    val e01Attack: ImageBitmap,
    val e01Hit: ImageBitmap,
    val e01Stagger: ImageBitmap,
    val e01Dead: ImageBitmap,
    // E02 Vigia de Papel
    val e02Idle: ImageBitmap,
    val e02Walk: ImageBitmap,
    val e02Aim: ImageBitmap,
    val e02Shoot: ImageBitmap,
    val e02Reload: ImageBitmap,
    val e02Hit: ImageBitmap,
    val e02Stagger: ImageBitmap,
    val e02Dead: ImageBitmap,
    // B01 Guardião de Cinzas
    val b01P1Idle: ImageBitmap,
    val b01P1Walk: ImageBitmap,
    val b01P1Raise: ImageBitmap,
    val b01P1Slam: ImageBitmap,
    val b01P1Stand: ImageBitmap,
    val b01P1Windup: ImageBitmap,
    val b01P1Swipe: ImageBitmap,
    val b01P1Stagger: ImageBitmap,
    val b01P2Idle: ImageBitmap,
    val b01P2Walk: ImageBitmap,
    val b01P2Stagger: ImageBitmap,
    val b01P2Raise: ImageBitmap,
    val b01P2Slam: ImageBitmap,
    val b01Dead: ImageBitmap,
    // Atlas animados do B01 (sprites/b01/*.webp, celula 600x800, 12 quadros);
    // null enquanto os binarios nao subirem (fallback: poses antigas acima)
    val b01Anims: Map<String, List<ImageBitmap>>? = null,
    // Prepared lights of the sword
    val vfx: CombatSheets,
    // Fire, lamps, mist and sky
    val scene: SceneSheets,
    // Where the body runs in each drawing
    val shapes: BodyShapes
) {
    companion object {
        private fun decodeAsset(context: Context, path: String): ImageBitmap {
            val opts = BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.ARGB_8888
                inScaled = false
            }
            return context.assets.open(path).use { stream ->
                BitmapFactory.decodeStream(stream, null, opts)?.asImageBitmap()
                    ?: error("Falha ao carregar asset: $path")
            }
        }

        suspend fun load(context: Context): KageAssetStore = withContext(Dispatchers.IO) {
            fun p(name: String) = decodeAsset(context, "parallax/$name")
            fun z(name: String) = decodeAsset(context, "zones/$name")
            fun v(name: String) = decodeAsset(context, "vfx/$name.webp")
            fun c(name: String) = decodeAsset(context, "cena/$name.webp")
            val drawings = HashMap<String, ImageBitmap>()
            fun s(name: String) = decodeAsset(context, "sprites/$name").also { drawings[name.removeSuffix(".png")] = it }
            // Formatos: 1 = V01 folhas separadas 512x432; 2 = antigo 260x210;
            // 3 = V03 eletrico (video) 640x360: idle 6, run 11, jump 6, dash 8,
            // atk1 9, atk2 10, atk3 8, parry 7, sem stance (usa idle[0]);
            // 4 = V01 do video aprovado 416x552 (v01video/): idle 6, run 12
            // (corrida de verdade), dash 6, jump 6, atk1/2/3 6 cada, sem parry
            // proprio (reusa preparo do atk1) e sem stance (usa idle[0]).
            fun frames(prefixo: String, formato: Int): KageFrames {
                fun f(nome: String) = decodeAsset(context, "sprites/$prefixo$nome")
                fun antiga(nome: String) = f(nome).also { if (prefixo.isEmpty()) drawings[nome.removeSuffix(".png")] = it }
                val idle = (0 until when (formato) { 1 -> 8; 3, 4 -> 6; else -> 4 }).map { f("kage_idle_$it.png") }
                val atk1 = (0 until when (formato) { 1 -> 11; 4 -> 6; 3 -> 9; else -> 4 }).map { f("kage_atk1_$it.png") }
                return KageFrames(
                    idle = idle,
                    run = (0 until when (formato) { 1, 4 -> 12; 3 -> 11; else -> 8 }).map { f("kage_run_$it.png") },
                    jump = (0..5).map { if (formato == 3 || formato == 4) f("kage_jump_$it.png") else antiga("kage_jump_$it.png") },
                    atk1 = atk1,
                    atk2 = (0 until when (formato) { 1 -> 11; 4 -> 6; 3 -> 10; else -> 4 }).map { f("kage_atk2_$it.png") },
                    atk3 = (0 until when (formato) { 1 -> 12; 3 -> 8; 4 -> 6; else -> 4 }).map { f("kage_atk3_$it.png") },
                    parry = if (formato == 4) listOf(atk1[0], atk1[1], atk1[0])
                        else (0 until if (formato == 3) 7 else 3).map { if (formato == 3) f("kage_parry_$it.png") else antiga("kage_parry_$it.png") },
                    dash = (0 until when (formato) { 1 -> 9; 3 -> 8; 4 -> 6; else -> 2 }).map { f("kage_dash_$it.png") },
                    stance = if (formato == 3 || formato == 4) idle[0] else antiga("kage_stance.png")
                )
            }
            fun framesOpcionais(prefixo: String, formato: Int): KageFrames? = try {
                frames(prefixo, formato)
            } catch (e: Exception) {
                null
            }
            // Padrao refinado aprovado por Johnny (29/12/2026): atlas WebP por
            // animacao em sprites/refinado/, celula 640x400, personagem com
            // 300px de altura e pes ancorados no fundo da celula (escala unica
            // por animacao: nao aumenta nem diminui entre quadros).
            val atlasRefinado = mapOf(
            "v1_idle" to (12 to 5),
            "v1_run" to (54 to 10),
            "v1_jump" to (6 to 4),
            "v1_atk1" to (18 to 6),
            "v1_atk2" to (30 to 7),
            "v1_atk3" to (24 to 7),
            "v1_parry" to (12 to 5),
            "v1_dash" to (24 to 7),
            "v1_heal" to (12 to 5),
            "v1_hurt" to (12 to 5),
            "v1_dead" to (12 to 5),
            "v2_idle" to (9 to 4),
            "v2_walk" to (27 to 7),
            "v2_run" to (24 to 7),
            "v2_jump" to (6 to 4),
            "v2_atk1" to (16 to 6),
            "v2_atk2" to (16 to 6),
            "v2_atk3" to (16 to 6),
            "v2_parry" to (24 to 7),
            "v2_dash" to (12 to 5),
            "v2_heal" to (12 to 5),
            "v2_hurt" to (12 to 5),
            "v2_dead" to (12 to 5),
            "v3_idle" to (12 to 5),
            "v3_walk" to (18 to 6),
            "v3_run" to (21 to 6),
            "v3_jump" to (6 to 4),
            "v3_atk1" to (24 to 7),
            "v3_atk2" to (30 to 7),
            "v3_atk3" to (12 to 5),
            "v3_parry" to (24 to 7),
            "v3_dash" to (12 to 5),
            "v3_heal" to (12 to 5),
            "v3_hurt" to (12 to 5),
            "v3_dead" to (12 to 5),
            )
            fun framesRefinados(versao: String): KageFrames? = try {
                fun anim(nome: String): List<ImageBitmap> {
                    val (quadros, cols) = atlasRefinado.getValue(versao + "_" + nome)
                    val folha = decodeAsset(context, "sprites/refinado/" + versao + "_" + nome + ".webp")
                    val bmp = folha.asAndroidBitmap()
                    return (0 until quadros).map { i ->
                        Bitmap.createBitmap(bmp, (i % cols) * 640, (i / cols) * 400, 640, 400).asImageBitmap()
                    }
                }
                val idle = anim("idle")
                KageFrames(
                    idle = idle,
                    run = anim("run"),
                    jump = anim("jump"),
                    atk1 = anim("atk1"),
                    atk2 = anim("atk2"),
                    atk3 = anim("atk3"),
                    parry = anim("parry"),
                    dash = anim("dash"),
                    stance = idle[0],
                    walk = if (atlasRefinado.containsKey(versao + "_walk")) anim("walk") else emptyList(),
                    heal = anim("heal"),
                    hurt = anim("hurt"),
                    dead = anim("dead")
                )
            } catch (e: Exception) {
                null
            }
            val refinadoV01 = framesRefinados("v1")
            val refinadoV02 = framesRefinados("v2")
            val refinadoV03 = framesRefinados("v3")
            // V01 do video quando os binarios subirem; ate la, V01 atual sem quebrar
            val framesV01Video = if (refinadoV01 == null) framesOpcionais("v01video/", formato = 4) else null
            val framesV01 = refinadoV01 ?: framesV01Video ?: frames("", formato = 1)
            val framesV02 = refinadoV02 ?: framesOpcionais("v02/", formato = 2)
            val framesV03 = refinadoV03 ?: framesOpcionais("v03/", formato = 3)
            // B01 Guardiao de Cinzas: 13 folhas de Johnny (29/12/2026), atlas
            // WebP celula 600x800, chefao ~750px, pes ancorados no fundo
            val b01Anims = try {
                listOf("idle","andar","soco","varredura","salto","sino","pedra","apanhando",
                    "transformacao","soco_duplo","investida","brasas","morte").associateWith { nome ->
                    val folha = decodeAsset(context, "sprites/b01/b01_" + nome + ".webp").asAndroidBitmap()
                    (0 until 12).map { i ->
                        Bitmap.createBitmap(folha, (i % 6) * 600, (i / 6) * 800, 600, 800).asImageBitmap()
                    }
                }
            } catch (e: Exception) {
                null
            }
            val capaMenu = try {
                decodeAsset(context, "menu/capa_kage.jpg")
            } catch (e: Exception) {
                null
            }

            KageAssetStore(
                l00Sky = p("f01_l00.jpg"),
                l01Mountains = p("f01_l01.png"),
                l02Midground = p("f01_l02.png"),
                yard = p("f01_patio.png"),
                l03NearBg = p("f01_l03.png"),
                l03End = p("f01_l03_fim.png"),
                l04Terrain = p("f01_l04.png"),
                l05Foreground = p("f01_l05.png"),
                zoneArt = listOf(
                    z("f01_z01.jpg"),
                    z("f01_z02.jpg"),
                    z("f01_z03.jpg"),
                    z("f01_z04.jpg")
                ),
                menuCover = capaMenu,
                kageFramesV01 = framesV01,
                kageFramesV02 = framesV02 ?: framesV01,
                kageFramesV03 = framesV03 ?: framesV01,
                kageV02TemSpritesProprios = framesV02 != null,
                kageV03TemSpritesProprios = framesV03 != null,
                kageIdle = framesV01.idle,
                kageRun = framesV01.run,
                kageJump = framesV01.jump,
                kageAtk1 = framesV01.atk1,
                kageAtk2 = framesV01.atk2,
                kageAtk3 = framesV01.atk3,
                kageParry = framesV01.parry,
                kageDash = framesV01.dash,
                kageStance = framesV01.stance,
                e01Idle = s("e01_idle.png"),
                e01Walk = listOf(s("e01_walk_0.png"), s("e01_walk_1.png")),
                e01Windup = s("e01_windup.png"),
                e01Attack = s("e01_attack.png"),
                e01Hit = s("e01_hit.png"),
                e01Stagger = s("e01_stagger.png"),
                e01Dead = s("e01_dead.png"),
                e02Idle = s("e02_idle.png"),
                e02Walk = s("e02_walk.png"),
                e02Aim = s("e02_aim.png"),
                e02Shoot = s("e02_shoot.png"),
                e02Reload = s("e02_reload.png"),
                e02Hit = s("e02_hit.png"),
                e02Stagger = s("e02_stagger.png"),
                e02Dead = s("e02_dead.png"),
                b01P1Idle = s("b01_p1_idle.png"),
                b01P1Walk = s("b01_p1_walk.png"),
                b01P1Raise = s("b01_p1_raise.png"),
                b01P1Slam = s("b01_p1_slam.png"),
                b01P1Stand = s("b01_p1_stand.png"),
                b01P1Windup = s("b01_p1_windup.png"),
                b01P1Swipe = s("b01_p1_swipe.png"),
                b01P1Stagger = s("b01_p1_stagger.png"),
                b01P2Idle = s("b01_p2_idle.png"),
                b01P2Walk = s("b01_p2_walk.png"),
                b01P2Stagger = s("b01_p2_stagger.png"),
                b01P2Raise = s("b01_p2_raise.png"),
                b01P2Slam = s("b01_p2_slam.png"),
                b01Dead = s("b01_dead.png"),
                b01Anims = b01Anims,
                vfx = CombatSheets(
                    ribbon = v("fita"),
                    thrust = v("estocada"),
                    burst = v("estouro"),
                    emberBurst = v("brasa"),
                    bolt = v("raio"),
                    slam = v("pancada"),
                    crack = v("racha"),
                    crackLight = v("racha_luz"),
                    glow = v("luz"),
                    ashRibbon = v("fita_cinza"),
                    emberSlam = v("pancada_brasa"),
                    emberCrack = v("racha_luz_brasa"),
                    arrow = v("flecha"),
                    aim = v("mira"),
                    glint = v("lampejo"),
                    soft = v("brilho"),
                    emberWave = v("onda_brasa"),
                    ashColumn = v("coluna")
                ),
                scene = SceneSheets(
                    fire = c("fogo"), firewood = c("lenha"), warmth = c("luz_quente"), smoke = c("fumaca"), mist = c("nevoa"),
                    post = c("poste"), lamp = c("lanterna"), clouds = c("clarao"), farBolt = c("raio_longe"),
                    shrine = c("lanterna_pedra"), scroll = c("registro"), grass = c("capim")
                ),
                shapes = BodyShapes.read(context.assets.open("sprites/medidas.txt").use { it.reader().readText() }, drawings).also { shapes ->
                    // Celula refinada 640x400: personagem 300px, pes no fundo (400), centro 320
                    val formaRefinada = BodyShape(640, 400, 400f, 100f,
                        FloatArray(BodyShapes.BANDS) { 320f }, FloatArray(BodyShapes.BANDS) { 80f }, pivotX = 320f)
                    for (fr in listOfNotNull(refinadoV01, refinadoV02, refinadoV03)) {
                        for (lista in listOf(fr.idle, fr.walk, fr.run, fr.jump, fr.dash,
                            fr.atk1, fr.atk2, fr.atk3, fr.parry, fr.heal, fr.hurt, fr.dead)) {
                            for (img in lista) shapes.register(img, formaRefinada)
                        }
                    }
                    if (framesV01Video != null) {
                        // Celula do video V01: 416x552, idle bbox x19..379 y25..539,
                        // pes ~539, centro ~200, personagem ~514px
                        val formaVideo = BodyShape(416, 552, 539f, 25f,
                            FloatArray(BodyShapes.BANDS) { 200f }, FloatArray(BodyShapes.BANDS) { 80f }, pivotX = 200f)
                        for (lista in listOf(framesV01.idle, framesV01.run, framesV01.jump, framesV01.dash,
                            framesV01.atk1, framesV01.atk2, framesV01.atk3, framesV01.parry)) {
                            for (img in lista) shapes.register(img, formaVideo)
                        }
                    } else {
                        // Celula nova do V01: 512x432, pivo nos pes em (227, 418), topo ~122
                        val formaNova = BodyShape(512, 432, 418f, 122f,
                            FloatArray(BodyShapes.BANDS) { 227f }, FloatArray(BodyShapes.BANDS) { 50f }, pivotX = 227f)
                        for (lista in listOf(framesV01.idle, framesV01.run, framesV01.dash,
                            framesV01.atk1, framesV01.atk2, framesV01.atk3)) {
                            for (img in lista) shapes.register(img, formaNova)
                        }
                    }
                    // Celula do B01: 600x800, pes no fundo, centro 300
                    if (b01Anims != null) {
                        val formaB01 = BodyShape(600, 800, 800f, 50f,
                            FloatArray(BodyShapes.BANDS) { 300f }, FloatArray(BodyShapes.BANDS) { 150f }, pivotX = 300f)
                        for (lista in b01Anims.values) for (img in lista) shapes.register(img, formaB01)
                    }
                    // Celula eletrica do V03: 640x360, medido no idle: topo 24, pes 347,
                    // centro do corpo ~272 (bbox 156..389), altura do personagem ~323
                    if (framesV03 != null) {
                        val formaV03 = BodyShape(640, 360, 347f, 24f,
                            FloatArray(BodyShapes.BANDS) { 272f }, FloatArray(BodyShapes.BANDS) { 90f }, pivotX = 272f)
                        for (lista in listOf(framesV03.idle, framesV03.run, framesV03.jump, framesV03.dash,
                            framesV03.atk1, framesV03.atk2, framesV03.atk3, framesV03.parry)) {
                            for (img in lista) shapes.register(img, formaV03)
                        }
                    }
                }
            )
        }
    }
}
