package com.example.game.assets

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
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
    val stance: ImageBitmap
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
            // V01 novo (folhas separadas): idle 8, run 12, dash 9, atk1/2 11, atk3 12, celula 512x432.
            // V02/V03 seguem no formato antigo (36 quadros 260x210). Pulo/aparo/stance: antigos nas tres.
            fun frames(prefixo: String, novo: Boolean): KageFrames {
                fun f(nome: String) = decodeAsset(context, "sprites/$prefixo$nome")
                // So os desenhos antigos entram no medidas.txt; os novos tem forma propria abaixo
                fun antiga(nome: String) = f(nome).also { if (prefixo.isEmpty()) drawings[nome.removeSuffix(".png")] = it }
                return KageFrames(
                    idle = (0 until if (novo) 8 else 4).map { f("kage_idle_$it.png") },
                    run = (0 until if (novo) 12 else 8).map { f("kage_run_$it.png") },
                    jump = (0..5).map { antiga("kage_jump_$it.png") },
                    atk1 = (0 until if (novo) 11 else 4).map { f("kage_atk1_$it.png") },
                    atk2 = (0 until if (novo) 11 else 4).map { f("kage_atk2_$it.png") },
                    atk3 = (0 until if (novo) 12 else 4).map { f("kage_atk3_$it.png") },
                    parry = (0..2).map { antiga("kage_parry_$it.png") },
                    dash = (0 until if (novo) 9 else 2).map { f("kage_dash_$it.png") },
                    stance = antiga("kage_stance.png")
                )
            }
            fun framesOpcionais(prefixo: String): KageFrames? = try {
                frames(prefixo, novo = false)
            } catch (e: Exception) {
                null
            }
            val framesV01 = frames("", novo = true)
            val framesV02 = framesOpcionais("v02/")
            val framesV03 = framesOpcionais("v03/")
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
                    // Celula nova do V01: 512x432, pivo nos pes em (227, 418), topo ~122
                    val formaNova = BodyShape(512, 432, 418f, 122f,
                        FloatArray(BodyShapes.BANDS) { 227f }, FloatArray(BodyShapes.BANDS) { 50f }, pivotX = 227f)
                    for (lista in listOf(framesV01.idle, framesV01.run, framesV01.dash,
                        framesV01.atk1, framesV01.atk2, framesV01.atk3)) {
                        for (img in lista) shapes.register(img, formaNova)
                    }
                }
            )
        }
    }
}
