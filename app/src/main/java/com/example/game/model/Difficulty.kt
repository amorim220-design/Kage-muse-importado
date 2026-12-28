package com.example.game.model

/**
 * How hard the enemies hit and how much time they give. Normal is the game as it was tuned; Difícil takes the
 * harm and life of the "Mestre" mode of KAGE_03 and adds speed; Pesadelo goes past it.
 * Kage never changes: same blows, same run, same parry window.
 */
enum class Difficulty(
    val title: String,
    val summary: String,
    private val harm: Float,        // damage of every enemy blow
    private val life: Float,        // life of every enemy
    private val warning: Float,     // time between the first sign of a blow and the blow
    private val pace: Float,        // walking and arrows
    private val rest: Float,        // pauses after an attack
    val attackersAtOnce: Int,
    val standsFirm: Boolean,        // once the weapon flares, only a strong cut stops the blow
    private val aggression: Float   // how far away they notice Kage and come for him
) {
    // Wide gaps on purpose: the player must feel the mode in the first fight, not in a spreadsheet.
    EASY("FÁCIL", "Inimigos fracos e lentos: metade do dano, bem menos vida e pausas longas.", 0.55f, 0.65f, 1.35f, 0.80f, 1.60f, 1, false, 0.75f),
    NORMAL("NORMAL", "O ritmo de sempre.", 1f, 1f, 1f, 1f, 1f, 2, false, 1f),
    HARD("DIFÍCIL", "Muito mais vida e dano, avisos curtos e quase sem pausa.", 1.70f, 1.45f, 0.78f, 1.25f, 0.50f, 3, false, 1.25f),
    NIGHTMARE("PESADELO", "Quase o dobro de vida, dano brutal: eles atacam juntos e sem descanso.", 2.40f, 1.90f, 0.62f, 1.45f, 0.30f, 3, true, 1.45f);

    fun damage(base: Int): Int = Math.round(base * harm)
    fun lifeOf(base: Int): Int = Math.round(base * life)

    /** Never less than what an eye and a thumb need. */
    fun warningOf(base: Float): Float = (base * warning).coerceAtLeast(minOf(base, SHORTEST_WARNING))
    fun speed(base: Float): Float = base * pace
    fun pause(base: Float): Float = base * rest
    fun aggro(base: Float): Float = base * aggression

    /** The Guardian's open core is the moment to strike back, so it shrinks less than the other pauses. */
    fun opening(base: Float): Float = base * (1f + rest) * 0.5f

    companion object {
        const val SHORTEST_WARNING = 0.30f
    }
}
