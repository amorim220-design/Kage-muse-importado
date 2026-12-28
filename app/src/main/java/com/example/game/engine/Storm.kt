package com.example.game.engine

import kotlin.math.exp
import kotlin.math.floor

/**
 * The storm behind the village: when the sky lights up, how brightly, and when its thunder arrives.
 * Everything comes from the clock of the world, so there is nothing to keep or to restart.
 *
 * Each strike is one single swell of light, at least five seconds away from the next: never a
 * quick run of flashes, which can hurt people who are sensitive to them.
 */
object Storm {
    private const val EVERY = 8f

    class Strike(val at: Float, val place: Float, val power: Float, val bolt: Int, val thunderAfter: Float)

    fun strike(n: Int): Strike {
        val power = 0.72f + 0.28f * hash(n, 3)
        return Strike(
            at = n * EVERY + 1.5f + 2.5f * hash(n, 1),
            place = hash(n, 2),
            power = power,
            bolt = if (hash(n, 4) < 0.80f) (hash(n, 5) * 2f).toInt() else -1, // -1: only the clouds light up
            thunderAfter = 0.55f + 1.5f * (1f - power)
        )
    }

    /** The strike that is lighting the sky at this moment, or null. */
    fun current(time: Float): Strike? {
        val s = strike(floor(time / EVERY).toInt())
        return if (time >= s.at && time < s.at + LASTS) s else null
    }

    /** 0 to 1: a quick but soft rise and a long fall. */
    fun light(s: Strike, time: Float): Float {
        val t = time - s.at
        if (t < 0f || t > LASTS) return 0f
        val rise = (t / 0.12f).coerceAtMost(1f)
        return s.power * rise * rise * (3f - 2f * rise) * exp(-(t - 0.12f).coerceAtLeast(0f) / 0.42f) * ((LASTS - t) / 0.4f).coerceAtMost(1f)
    }

    /** Whether a thunder starts between these two instants. */
    fun thunderBetween(from: Float, to: Float): Boolean {
        for (n in floor(from / EVERY).toInt() - 1..floor(to / EVERY).toInt()) {
            val s = strike(n)
            val t = s.at + s.thunderAfter
            if (t > from && t <= to) return true
        }
        return false
    }

    const val LASTS = 1.9f

    private fun hash(n: Int, salt: Int): Float {
        var h = n * 374761393 + salt * 668265263
        h = (h xor (h ushr 13)) * 1274126177
        return ((h xor (h ushr 16)) and 0xFFFF) / 65536f
    }
}
