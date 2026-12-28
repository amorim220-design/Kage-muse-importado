package com.example.game.render

import com.example.game.engine.KageGameEngine
import com.example.game.model.GameConstants
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * The light of the street on one body: the cold night from above, the ground giving little back to the legs, the fires
 * and lamps on the side they stand, and the blue flame of the checkpoint. Also where its shadow falls.
 */
internal class BodyLight {
    val colors = IntArray((BodyMotion.COLS + 1) * (BodyMotion.ROWS + 1))
    val shadow = FloatArray(BodyMotion.FLOATS)
    val shadowColors = IntArray(colors.size)
    private var warm = 0f
    private var warmSide = 0f
    private var blue = 0f
    private var blueSide = 0f

    /** Which way and how hard the light comes at [x], a place of the path. */
    fun look(engine: KageGameEngine, x: Float) {
        warm = 0f
        warmSide = 0f
        SceneLife.eachFire(engine.cameraX, engine.worldTime) { at, reach, power ->
            val d = (at - x) / reach
            if (abs(d) < 1f) {
                val k = (1f - d * d) * (1f - d * d) * power
                warm += k
                warmSide += k * (d * 2.6f).coerceIn(-1f, 1f)
            }
        }
        if (warm > 0.001f) warmSide /= warm
        warm = warm.coerceAtMost(1f)
        blue = 0f
        if (engine.checkpointReached) {
            val d = (GameConstants.CHECKPOINT_X - x) / 2.8f
            if (abs(d) < 1f) {
                blue = (1f - d * d) * (1f - d * d) * ((engine.worldTime - engine.checkpointLitAt) / 0.45f).coerceIn(0f, 1f)
                blueSide = (d * 3f).coerceIn(-1f, 1f)
            }
        }
    }

    /** Fills [colors] for a body whose corners are [points], in pixels from its feet. */
    fun shade(points: FloatArray, ppu: Float, tall: Float) {
        val half = 0.34f * tall * ppu
        for (i in colors.indices) {
            val side = (points[i * 2] / half).coerceIn(-1f, 1f)
            val up = (-points[i * 2 + 1] / (tall * ppu)).coerceIn(0f, 1f)
            // The moon is behind the clouds, high on the left
            val night = 0.60f + 0.22f * up - 0.07f * side
            val w = warm * (0.42f + 0.58f * side * warmSide).coerceAtLeast(0f) * (1.05f - 0.45f * up)
            val b = blue * (0.40f + 0.60f * side * blueSide).coerceAtLeast(0f) * (1f - 0.5f * abs(up - 0.62f))
            // Cold rim where the silhouette turns away, and ground mist swallowing the feet,
            // so the body sits in the scene instead of on top of it
            val rim = ((abs(side) - 0.70f) / 0.30f).coerceIn(0f, 1f) * (0.35f + 0.65f * up)
            val fog = (1f - up) * (1f - up) * 0.38f
            var r = night * 0.88f * (1f - 0.12f * b) + 0.95f * w + 0.05f * rim
            var g = night * 0.95f + 0.42f * w + 0.13f * b + 0.10f * rim
            var l = night * 1.08f * (1f - 0.25f * w) + 0.26f * b + 0.20f * rim
            r = r * (1f - fog) + 0.14f * fog
            g = g * (1f - fog) + 0.18f * fog
            l = l * (1f - fog) + 0.26f * fog
            colors[i] = OPAQUE or (level(r) shl 16) or (level(g) shl 8) or level(l)
        }
    }

    private fun level(v: Float) = (v * 255f).toInt().coerceIn(0, 255)

    /**
     * Lays the body down on the path, towards us and away from the light.
     * @param drop how far the ground is under the feet, in pixels
     * @param slope how much the ground goes down on the screen for each pixel to the right
     */
    fun fall(points: FloatArray, ppu: Float, tall: Float, drop: Float, slope: Float, angle: Float, pivot: Float, alpha: Float) {
        val lean = 0.42f - (0.42f + warmSide * 0.9f) * (warm * 1.4f).coerceAtMost(1f) - (0.42f + blueSide * 0.9f) * blue * 0.9f
        val turn = angle * BodyMotion.DEG
        val c = cos(turn)
        val s = sin(turn)
        val py = -pivot * ppu
        val far = 1f / (1f + drop / ppu * 0.55f)
        for (i in shadowColors.indices) {
            val x0 = points[i * 2]
            val y0 = points[i * 2 + 1] - py
            val x = x0 * c - y0 * s
            val h = -(x0 * s + y0 * c + py)                      // over the feet, now that the body is turned
            val sx = x + (h + drop) * lean
            shadow[i * 2] = sx
            shadow[i * 2 + 1] = drop + sx * slope + h * LAID + drop * LAID * 0.5f
            val fade = (1f - 0.75f * (h / (tall * ppu)).coerceIn(0f, 1f)) * alpha * far
            shadowColors[i] = level(fade) shl 24
        }
    }

    companion object {
        private const val OPAQUE = 0xFF shl 24
        private const val LAID = 0.25f
    }
}
