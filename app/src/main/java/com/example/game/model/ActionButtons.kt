package com.example.game.model

import kotlin.math.cos
import kotlin.math.sin

/**
 * Where each action button sits, in dp from the bottom corner of its side of the controls.
 *
 * They stay small and tucked in the corners, so the middle of the screen belongs to the fight, but each one
 * takes touches in a wider circle than the one drawn. Right: the sword is the biggest, with the three moves
 * used most in an arc around it. Left: flask, guard and lightning over the stick or the arrows. The stick only
 * takes touches below them, so neither can set off the other.
 *
 * @param size of the drawing
 * @param touch size of the circle that answers to the finger
 */
enum class ActionButton(val size: Float, val touch: Float, val left: Boolean, private val a: Float, private val b: Float) {
    // Right side: angle and reach from the sword
    ATTACK(84f, 102f, false, 0f, 0f),
    JUMP(56f, 72f, false, 86f, 90f),
    DASH(56f, 72f, false, 133f, 90f),
    HEAVY(56f, 72f, false, 180f, 90f),

    // Left side: centre from the left and from the bottom
    HEAL(40f, 54f, true, 18f, 142f),
    PARRY(46f, 56f, true, 75f, 146f),
    POWER(44f, 54f, true, 132f, 142f);

    /** Centre of the button, counted from the edge of its own side and upwards from the bottom edge. */
    val fromSide: Float get() = if (left) a else HOME - b * cos(a * DEG)

    fun fromBottom(useStick: Boolean): Float = when {
        !left -> HOME + b * sin(a * DEG)
        useStick -> b
        else -> b - ARROWS_LOWER
    }

    companion object {
        private const val DEG = 0.017453292f
        private const val HOME = 46f

        /** The arrows need less room than the stick, so the buttons over them come closer to the thumb. */
        private const val ARROWS_LOWER = 34f

        /** Each arrow: drawing and touch. */
        const val ARROW = 60f
        const val ARROW_TOUCH = 78f

        /** How high the stick listens: up to the lowest of the buttons above it. */
        val stickTop: Float get() = entries.filter { it.left }.minOf { it.fromBottom(true) - it.touch / 2f } - 2f

        /** Small phones shrink the whole set a little, tall ones let it grow a little. */
        fun scaleFor(availableHeight: Float): Float = (availableHeight / 336f).coerceIn(0.86f, 1.08f)
    }
}
