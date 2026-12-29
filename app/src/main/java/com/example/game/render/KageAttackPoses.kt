package com.example.game.render

import androidx.compose.ui.graphics.ImageBitmap
import com.example.game.assets.KageAssetStore
import com.example.game.model.GameConstants
import com.example.game.model.KageAction
import com.example.game.model.SwordMoves

/** Which drawing of Kage to show and how the body leans into the cut. Reused every frame. */
class KagePose {
    lateinit var sprite: ImageBitmap
    var lean = 0f          // degrees, forward is positive
    var spin = false       // turn around the waist instead of the feet
    var mirror = false     // seen from the other side, in the middle of a turn
    var shift = 0f         // forward, world units
    var lift = 0f          // up, world units

    fun set(sprite: ImageBitmap, lean: Float = 0f, shift: Float = 0f, lift: Float = 0f, mirror: Boolean = false, spin: Boolean = false) {
        this.sprite = sprite
        this.lean = lean
        this.shift = shift
        this.lift = lift
        this.mirror = mirror
        this.spin = spin
    }
}

/**
 * Poses of the sword moves, all from the drawings the app already has. The strike drawing always
 * enters on the frame of the hit, and the way out ends where the next move of the chain begins.
 *
 * Returns false when [action] is not a sword move.
 */
/**
 * Indice proporcional entre formatos: os poses foram escritos para listas de
 * 11/12 quadros (preparo 0-2, impacto 5-6, recuperacao 8-9); no V01 do video
 * as listas tem 6, entao o indice escala sem sair da lista.
 */
internal fun List<ImageBitmap>.quadroProporcional(indice: Int): ImageBitmap =
    this[(indice * (size - 1) / 9).coerceIn(0, size - 1)]

fun KagePose.setAttack(action: KageAction, t: Float, a: KageAssetStore): Boolean {
    val move = SwordMoves.of(action)
    val first = move?.hits?.get(0) ?: 0f
    val drive = ((t - first) / 0.05f).coerceIn(0f, 1f)          // 0 at the hit, 1 when fully leaned in
    when (action) {
        // Sequencias do V01 (video: 6 quadros; folhas: 11/11/12) remapeadas
        // aos tempos do golpe: preparo ate o hit, impacto ate o cancelamento, resto na recuperacao
        KageAction.ATTACK_1 -> set(a.kageAtk1[quadroGolpe(t, 0.05f, 0.12f, 0.26f, (a.kageAtk1.size * 4 / 11).coerceAtLeast(1), (a.kageAtk1.size * 7 / 11).coerceAtLeast(2), a.kageAtk1.size)], if (t < 0.05f) -5f else 4f, if (t < 0.05f) 0f else 0.10f * drive)
        KageAction.ATTACK_2 -> set(a.kageAtk2[quadroGolpe(t, 0.05f, 0.12f, 0.26f, (a.kageAtk2.size * 4 / 11).coerceAtLeast(1), (a.kageAtk2.size * 7 / 11).coerceAtLeast(2), a.kageAtk2.size)], if (t < 0.05f) 4f else 2f, if (t < 0.05f) 0f else 0.12f * drive)
        KageAction.ATTACK_3 -> set(a.kageAtk3[quadroGolpe(t, 0.05f, 0.13f, 0.32f, (a.kageAtk3.size * 5 / 12).coerceAtLeast(1), (a.kageAtk3.size * 8 / 12).coerceAtLeast(2), a.kageAtk3.size)], if (t < 0.05f) -6f else 6f, if (t < 0.05f) 0f else 0.12f)
        KageAction.ATTACK_4 -> {
            val hit = move!!.hits.count { t >= it - 0.012f }
            when (hit) {
                0 -> set(a.kageAtk2.quadroProporcional(0), -5f)
                1 -> set(a.kageAtk1.quadroProporcional(5), 6f, 0.10f)
                2 -> set(a.kageAtk2.quadroProporcional(8), -3f, 0.16f)
                3 -> set(a.kageAtk2.quadroProporcional(5), 7f, 0.06f)
                4 -> set(a.kageAtk3.quadroProporcional(6), 2f, 0.18f)
                5 -> set(a.kageAtk1.quadroProporcional(5), -4f, 0.10f)
                else -> set(a.kageAtk3.quadroProporcional(9), 9f, 0.20f)
            }
        }
        KageAction.ATTACK_5 -> {
            // A full turn with the blade out: near side, far side, near side
            val k = (t / 0.075f).toInt()
            if (t < 0.32f) set(a.kageAtk2.quadroProporcional(5), if (k % 2 == 0) 5f else -5f, mirror = k % 2 == 1)
            else set(a.kageAtk3.quadroProporcional(9), 6f, 0.12f)
        }
        KageAction.HEAVY_SLASH -> when {
            t < first - 0.015f -> set(a.kageAtk3.quadroProporcional(0), -11f, -0.08f, 0.05f)
            t < first + 0.09f -> set(a.kageAtk3.quadroProporcional(6), 9f, 0.22f * drive)
            else -> set(a.kageAtk3.quadroProporcional(9), 6f, 0.18f)
        }
        KageAction.HEAVY_2 -> when {
            t < first - 0.012f -> set(a.kageAtk2.quadroProporcional(8), 5f)
            t < move!!.hits[1] - 0.045f -> set(a.kageAtk2.quadroProporcional(5), -3f, 0.12f)
            t < move.hits[1] - 0.012f -> set(a.kageAtk3.quadroProporcional(0), -9f, 0.05f)
            else -> set(a.kageAtk3.quadroProporcional(6), 9f, 0.22f)
        }
        KageAction.HEAVY_3 -> when {
            t < first - 0.03f -> set(a.kageAtk3.quadroProporcional(0), -13f, 0f, 0.60f * (t / (first - 0.03f)).coerceIn(0f, 1f))
            t < first -> set(a.kageAtk3.quadroProporcional(6), 24f, 0.10f, 0.30f)
            else -> set(a.kageDash.quadroProporcional(0), 0f, 0.15f)
        }
        KageAction.THUNDER_THRUST -> set(a.kageAtk1.quadroProporcional(5), if ((t / 0.05f).toInt() % 2 == 0) 5f else 9f, 0.18f)
        KageAction.THUNDER_FINISH -> when {
            t < first - 0.02f -> set(a.kageAtk2.quadroProporcional(2), -4f)
            t < first + 0.03f -> set(a.kageAtk2.quadroProporcional(5), 4f, 0.10f)
            t < move!!.hits[1] - 0.012f -> set(a.kageAtk2.quadroProporcional(5), -4f, mirror = true)
            else -> set(a.kageAtk3.quadroProporcional(9), 11f, 0.28f)
        }
        KageAction.LAUNCHER -> when {
            t < 0.030f -> set(a.kageAtk3.quadroProporcional(9), 7f)
            else -> set(a.kageAtk3.quadroProporcional(9), -12f + 6f * (t / 0.36f), 0.05f)
        }
        KageAction.AIR_ATTACK_1 -> when {
            t < 0.030f -> set(a.kageAtk1.quadroProporcional(0), -8f, spin = true)
            else -> set(a.kageAtk1.quadroProporcional(5), 13f, 0.10f, spin = true)
        }
        KageAction.AIR_ATTACK_2 -> when {
            t < 0.030f -> set(a.kageAtk2.quadroProporcional(8), 10f, spin = true)
            t < 0.13f -> set(a.kageAtk2.quadroProporcional(5), -4f, 0.12f, spin = true)
            else -> set(a.kageAtk2.quadroProporcional(0), -12f, spin = true)
        }
        KageAction.AIR_ATTACK_3 -> set(a.kageAtk2.quadroProporcional(5), (t / 0.28f).coerceAtMost(1f) * 720f, spin = true)
        KageAction.AIR_ATTACK_4 -> when {
            t < first - 0.012f -> set(a.kageAtk3.quadroProporcional(0), -20f, 0f, 0.10f, spin = true)
            else -> set(a.kageAtk3.quadroProporcional(6), 30f, 0.12f, spin = true)
        }
        KageAction.AIR_CUT_UP -> if (t < 0.030f) set(a.kageAtk3.quadroProporcional(9), 4f, spin = true) else set(a.kageAtk3.quadroProporcional(9), -20f, 0.05f, spin = true)
        KageAction.AIR_CUT_DOWN -> if (t < 0.030f) set(a.kageAtk3.quadroProporcional(0), -6f, spin = true) else set(a.kageAtk3.quadroProporcional(6), 48f, spin = true)
        KageAction.LOW_SWEEP -> set(a.kageDash.quadroProporcional(0), 0f, 0.10f, mirror = t in 0.05f..0.11f)
        KageAction.PLUNGE_FALL -> set(a.kageAtk3.quadroProporcional(6), 42f, spin = true)
        KageAction.PLUNGE_IMPACT -> set(a.kageDash.quadroProporcional(0))
        KageAction.DASH_STRIKE -> if (t < 0.16f) set(a.kageAtk1.quadroProporcional(5), 8f, 0.12f) else set(a.kageAtk1.quadroProporcional(8), 5f, 0.08f)
        KageAction.PHANTOM_CUT -> if (t < GameConstants.PHANTOM_TRAVEL) set(a.kageDash.quadroProporcional(4)) else set(a.kageAtk1.quadroProporcional(8), 6f)
        KageAction.COUNTER_RIPOSTE -> when {
            t < first - 0.012f -> set(a.kageAtk2.quadroProporcional(2), -5f)
            t < 0.16f -> set(a.kageAtk1.quadroProporcional(5), 10f, 0.24f)
            else -> set(a.kageAtk3.quadroProporcional(9), 7f, 0.18f)
        }
        else -> return false
    }
    return true
}

/** Indice do quadro: [0, impacto) no preparo, [impacto, recuperacao) no impacto, resto ate [fim]. */
private fun quadroGolpe(t: Float, hit: Float, cancel: Float, fim: Float, impacto: Int, recuperacao: Int, total: Int): Int {
    val idx = when {
        t < hit -> (t / hit * impacto).toInt()
        t < cancel -> impacto + ((t - hit) / (cancel - hit) * (recuperacao - impacto)).toInt()
        else -> recuperacao + ((t - cancel) / (fim - cancel) * (total - recuperacao)).toInt()
    }
    return idx.coerceIn(0, total - 1)
}
