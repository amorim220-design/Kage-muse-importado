package com.example.game.engine

import com.example.game.model.*
import kotlin.math.abs
import kotlin.math.sign
import kotlin.math.sqrt

/**
 * Runs Kage's sword: which move answers a tap, how moves chain, what they hit and how it feels.
 * The moves themselves (timing, damage, what follows) are data in SwordMoves.kt.
 *
 * What keeps it fast:
 * - taps are remembered in order, even while a hit freezes the screen;
 * - every move hands over to the next one long before it ends, and so do run, jump, dash and parry;
 * - each cut steps in to the next enemy, turning around when the ones in front are gone;
 * - connecting gives the dash back, and hits in a row speed the blade up.
 */
object SwordCombatController {

    fun isAirAttack(action: KageAction): Boolean = SwordMoves.of(action)?.air == true

    fun isAnySwordAttack(action: KageAction): Boolean =
        SwordMoves.of(action) != null || action == KageAction.PLUNGE_FALL || action == KageAction.PLUNGE_IMPACT

    /** Moves that hold Kage in the air on their own, without gravity. */
    fun ignoresGravity(p: PlayerState): Boolean =
        p.action == KageAction.DASH_STRIKE || (p.action == KageAction.PHANTOM_CUT && p.moveTime < GameConstants.PHANTOM_TRAVEL + 0.10f)

    private fun rhythmSpeed(p: PlayerState) = GameConstants.RHYTHM_SPEED[GameConstants.rhythmLevel(p.comboCount)]

    /** The running move is past the point where something else may take over. */
    fun canLeaveMove(p: PlayerState): Boolean = when (p.action) {
        KageAction.PLUNGE_IMPACT -> p.moveTime >= GameConstants.PLUNGE_IMPACT_CANCEL
        KageAction.PLUNGE_FALL -> false
        else -> SwordMoves.of(p.action)?.let { p.moveTime >= it.next } ?: false
    }

    // ---------------------------------------------------------------- starting moves

    fun tryStartSwordMove(engine: KageGameEngine, moveAxis: Float): Boolean {
        val p = engine.player
        val tap = p.strikeQueue.next ?: return false
        val light = tap != StrikeInput.HEAVY

        if (p.action == KageAction.DASH) {
            // The dash becomes a cut at any moment: light pierces, heavy goes through and cuts from behind
            return start(engine, if (light) KageAction.DASH_STRIKE else KageAction.PHANTOM_CUT, moveAxis)
        }
        val canCounter = p.riposteWindowTimer > 0f && p.onGround &&
            (p.action == KageAction.PARRY_DEFLECT || p.action == KageAction.PARRY_GUARD || isFree(p.action))
        if (canCounter) {
            p.riposteWindowTimer = 0f
            p.invulnTimer = maxOf(p.invulnTimer, 0.28f)
            return start(engine, KageAction.COUNTER_RIPOSTE, moveAxis)
        }

        val current = SwordMoves.of(p.action)
        // A slide right after the tap turns the cut that is still winding up
        val turning = (tap == StrikeInput.UP || tap == StrikeInput.DOWN) && current != null && p.moveHitIndex == 0 && !current.strong
        val ready = turning || isFree(p.action) || canLeaveMove(p) ||
            (!light && current?.air == true && p.moveHitIndex > 0) ||       // the plunge cuts in as soon as an air cut lands
            (p.action == KageAction.POWER_SLASH && p.actionTimer <= GameConstants.P01_DURATION - 0.16f)
        if (!ready) return false

        if (!p.onGround) {
            if (!light) return startPlunge(engine)
            if (tap == StrikeInput.UP) return start(engine, KageAction.AIR_CUT_UP, moveAxis)
            if (tap == StrikeInput.DOWN) return start(engine, KageAction.AIR_CUT_DOWN, moveAxis)
            val nextAir = AIR_CHAIN.getOrNull(p.airComboStep) ?: return false
            return start(engine, nextAir, moveAxis)
        }
        val next = when {
            tap == StrikeInput.UP || engine.input.aimsUp -> KageAction.LAUNCHER
            tap == StrikeInput.DOWN -> KageAction.LOW_SWEEP
            p.action == KageAction.PLUNGE_IMPACT -> if (light) KageAction.ATTACK_3 else KageAction.HEAVY_2
            current != null && !current.air -> if (light) current.nextLight else current.nextHeavy
            // The chain stays open for a moment after the last cut
            p.comboResetTimer > 0f -> p.lastMove?.let { SwordMoves.of(it) }?.takeIf { !it.air }?.let { if (light) it.nextLight else it.nextHeavy }
            else -> null
        } ?: if (light) KageAction.ATTACK_1 else KageAction.HEAVY_SLASH
        return start(engine, if (next == KageAction.PLUNGE_FALL) KageAction.HEAVY_SLASH else next, moveAxis)
    }

    private fun isFree(a: KageAction): Boolean =
        a == KageAction.IDLE || a == KageAction.RUN || a == KageAction.JUMP_RISE || a == KageAction.JUMP_APEX ||
            a == KageAction.JUMP_FALL || a == KageAction.LAND

    private fun start(engine: KageGameEngine, action: KageAction, moveAxis: Float): Boolean {
        val p = engine.player
        val move = SwordMoves.of(action) ?: return false
        p.strikeQueue.take()
        leaveGhost(engine)
        p.action = action
        p.moveTime = 0f
        p.flipTimer = 0f
        p.moveHitIndex = 0
        p.moveConnected = false
        p.airGaveBack = false
        p.actionTimer = move.end
        p.animTimer = 0f
        p.attackHitIds.clear()
        p.phantomMarks.clear()
        p.outOfCombatTimer = 0f
        p.lastMoveName = move.name
        p.lastMoveTimer = 1.35f

        p.lastMove = action
        p.comboResetTimer = move.end + GameConstants.COMBO_CHAIN_WINDOW
        val airIndex = AIR_CHAIN.indexOf(action)
        if (airIndex >= 0) p.airComboStep = airIndex + 1

        aim(engine, move, moveAxis)
        when {
            action == KageAction.LAUNCHER -> {
                // Kage rises with the enemy, so the air chain flows right out of the cut
                p.vy = LAUNCHER_KAGE_VY
                p.onGround = false
                p.airComboStep = 0
                p.airRefreshUsed = false
            }
            action == KageAction.PHANTOM_CUT -> {
                p.invulnTimer = maxOf(p.invulnTimer, GameConstants.PHANTOM_TRAVEL + 0.06f)
                p.vy = 0f
            }
            action == KageAction.DASH_STRIKE -> p.vy = 0f
            // Falls with the blade down until it finds somebody
            action == KageAction.AIR_CUT_DOWN -> p.vy = CUT_DOWN_SPEED
            // The first cut in the air holds Kage up for an instant; the others only slow the fall
            move.air && !p.airHangUsed -> {
                p.airHangUsed = true
                p.vy = riseFor(p, p.vy.coerceIn(if (action == KageAction.AIR_CUT_UP) 4.5f else 0.5f, 6.0f))
            }
            move.air -> p.vy = p.vy.coerceIn(-1.6f, 3.4f)
        }
        engine.fx.cue(move.swing)
        engine.fx.dropPending()
        for (i in move.hits.indices) if (action != KageAction.THUNDER_FINISH || i == 1) trail(engine, move, i, move.hits[i] / rhythmSpeed(p))
        if (action == KageAction.THUNDER_FINISH) gather(engine)
        if (action == KageAction.THUNDER_THRUST || action == KageAction.DASH_STRIKE) thrustLight(engine, move)
        return true
    }

    private fun startPlunge(engine: KageGameEngine): Boolean {
        val p = engine.player
        p.strikeQueue.take()
        p.action = KageAction.PLUNGE_FALL
        p.actionTimer = 1.2f
        p.moveTime = 0f
        p.moveHitIndex = 0
        p.moveConnected = false
        p.animTimer = 0f
        p.attackHitIds.clear()
        p.vx *= 0.25f
        val height = p.y - GameConstants.groundElevationAt(p.x)
        p.plungeRise = ((PLUNGE_MIN_HEIGHT - height) / PLUNGE_HOP_SPEED).coerceAtLeast(0f)
        p.vy = if (p.plungeRise > 0f) PLUNGE_HOP_SPEED else GameConstants.PLUNGE_FALL_SPEED
        p.outOfCombatTimer = 0f
        p.lastMoveName = "MERGULHO DA LÂMINA"
        p.lastMoveTimer = 1.35f
        engine.fx.cue("corte3")
        return true
    }

    /**
     * Picks who this cut is for and sets the step that closes the gap.
     * The held direction decides; without one, whoever is in front comes first, then whoever is behind.
     */
    private fun aim(engine: KageGameEngine, move: SwordMove, moveAxis: Float) {
        val p = engine.player
        val facing = if (p.facingRight) 1f else -1f
        var best: EnemyEntity? = null
        var bestScore = Float.MAX_VALUE
        for (e in engine.enemies) {
            if (e.behavior == EnemyBehavior.DEAD || !engine.canBeHit(e)) continue
            val dx = e.x - p.x
            val gap = abs(dx)
            if (gap > GameConstants.STEP_IN_REACH || abs(e.y - p.y) > (if (move.air) 3.4f else 2.6f)) continue
            if (moveAxis != 0f && dx * moveAxis < -0.35f) continue
            var score = gap
            if (moveAxis == 0f && dx * facing < 0f) score += 1.6f     // turning around costs a little
            if (e.id == p.targetId) score -= 0.5f                     // finish what was started
            if (score < bestScore) {
                bestScore = score
                best = e
            }
        }
        p.targetId = best?.id ?: -1
        if (moveAxis != 0f) p.facingRight = moveAxis > 0f
        else if (best != null && abs(best.x - p.x) > 0.15f) p.facingRight = best.x > p.x
        val dir = if (p.facingRight) 1f else -1f

        p.lungeSpeed = move.step
        if (best != null && move.seek) {
            val halfWidth = if (best.type == EnemyType.B01_ASH_GUARDIAN) 0.9f else 0.25f
            val gap = (best.x - p.x) * dir - GameConstants.STEP_IN_DISTANCE - halfWidth
            val time = move.hits[0] + 0.03f
            p.lungeSpeed = if (gap <= 0f) 0.6f else (gap / time).coerceIn(1.0f, GameConstants.STEP_IN_MAX_SPEED)
        }
        p.vx = dir * p.lungeSpeed
    }

    // ---------------------------------------------------------------- running moves

    fun updateActiveSwordAction(engine: KageGameEngine, dt: Float) {
        val p = engine.player
        when (p.action) {
            KageAction.PLUNGE_FALL -> {
                p.moveTime += dt
                p.actionTimer -= dt
                // From near the ground Kage hops first, so the plunge always has a fall to show
                p.vy = if (p.moveTime < p.plungeRise) PLUNGE_HOP_SPEED else GameConstants.PLUNGE_FALL_SPEED
                p.vx *= (1f - (6f * dt).coerceAtMost(0.8f))
                if (p.moveTime < p.plungeRise) return
                if (p.moveHitIndex == 0) {
                    p.moveHitIndex = 1
                    engine.fx.flash(FxFlash(FxSheet.THRUST, p.x, p.y + 1.1f, 3.4f, 0.20f, p.facingRight, rotation = 90f, followKage = true))
                }
                // Drags down whoever it passes through
                strike(engine, PLUNGE_PASS, 0, 1.6f, around = true) { e ->
                    if (e.y > GameConstants.groundElevationAt(e.x) + 0.3f) {
                        e.vy = GameConstants.PLUNGE_FALL_SPEED * 0.8f
                        e.slammed = true
                    }
                }
                return
            }
            KageAction.PLUNGE_IMPACT -> {
                p.moveTime += dt
                p.actionTimer -= dt
                p.vx *= (1f - (12f * dt).coerceAtMost(0.9f))
                if (p.actionTimer <= 0f) p.action = KageAction.IDLE
                return
            }
            else -> Unit
        }

        val move = SwordMoves.of(p.action) ?: return
        val step = dt * rhythmSpeed(p)
        p.moveTime += step
        p.actionTimer = move.end - p.moveTime
        steer(engine, move, dt)

        while (p.moveHitIndex < move.hits.size && p.moveTime >= move.hits[p.moveHitIndex]) {
            landHit(engine, move, p.moveHitIndex)
            p.moveHitIndex++
        }
        // A cut that has started stays sharp for a few frames, so a late step-in still connects
        val last = p.moveHitIndex - 1
        if (last >= 0 && p.moveTime <= move.hits[last] + move.active) strikeWith(engine, move, last)
        if (p.action == KageAction.AIR_CUT_DOWN && p.moveConnected) return bounce(engine)

        if (p.moveTime >= move.end || (move.air && p.onGround)) {
            p.action = if (p.onGround) KageAction.IDLE else KageAction.JUMP_FALL
        }
    }

    /** The most upward speed that still keeps Kage on screen. */
    fun riseFor(p: PlayerState, vy: Float): Float {
        val room = GameConstants.AIR_CEILING - (p.y - GameConstants.groundElevationAt(p.x))
        return minOf(vy, sqrt(2f * GameConstants.GRAVITY * room.coerceAtLeast(0.15f)))
    }

    /** Off the enemy and up again, ready for the next cut. */
    private fun bounce(engine: KageGameEngine) {
        val p = engine.player
        if (!p.airGaveBack) return          // this enemy has nothing left to give: Kage goes on down
        p.airGaveBack = false
        p.vy = riseFor(p, GameConstants.BOUNCE_SPEED)
        p.flipTimer = FLIP_SEC
        p.onGround = false
        p.action = KageAction.JUMP_RISE
        p.animTimer = 0f
        p.moveConnected = false
        engine.fx.kick(0f, -0.8f)
    }

    /** Hitting in the air gives back the jump, the dash and the chain, a few times for each enemy until Kage lands. */
    private fun giveAirBack(p: PlayerState, e: EnemyEntity) {
        if (p.onGround) return
        val given = p.airGifts[e.id] ?: 0
        if (given >= GameConstants.AIR_GIFTS_PER_ENEMY) return
        p.airGifts[e.id] = given + 1
        p.airGaveBack = true
        p.airJumps = 1
        p.airRefreshUsed = false
        p.airHangUsed = false
        if (p.action == KageAction.AIR_CUT_DOWN || p.action == KageAction.AIR_CUT_UP) p.airComboStep = 0
    }

    private fun steer(engine: KageGameEngine, move: SwordMove, dt: Float) {
        val p = engine.player
        val dir = if (p.facingRight) 1f else -1f
        if (p.action == KageAction.PHANTOM_CUT) {
            if (p.moveTime < GameConstants.PHANTOM_TRAVEL) {
                p.vx = dir * move.step
                p.vy = 0f
                markPhantom(engine)
            } else p.vx *= (1f - (22f * dt).coerceAtMost(0.95f))
            return
        }
        val target = engine.enemies.firstOrNull { it.id == p.targetId && it.behavior != EnemyBehavior.DEAD }
        val until = if (move.seek) move.hits[0] + 0.03f else move.hits.last()
        if (p.moveTime <= until) {
            p.vx = dir * p.lungeSpeed
            // Never step past the enemy being cut
            if (move.seek && target != null && (target.x - p.x) * dir < GameConstants.STEP_IN_DISTANCE) p.vx *= 0.15f
        } else if (move.hits.size > 2 && move.seek && target != null) {
            // Flurries walk along with the enemy they push
            val gap = (target.x - p.x) * dir - GameConstants.STEP_IN_DISTANCE
            p.vx = dir * (gap * 9f).coerceIn(0f, 7f)
        } else p.vx *= (1f - (14f * dt).coerceAtMost(0.92f))

        if (move.air) {
            // Meets the enemy at its height; without one, hangs for a moment
            val floating = target != null && target.y > GameConstants.groundElevationAt(target.x) + 0.3f
            if (p.action == KageAction.AIR_CUT_DOWN) p.vy = CUT_DOWN_SPEED
            else if (p.action == KageAction.AIR_CUT_UP) Unit
            else if (floating) p.vy = ((target!!.y - p.y) * 9f).coerceIn(-5f, 7f)
            else if (p.vy < -2.5f) p.vy = -2.5f
        }
    }

    private fun markPhantom(engine: KageGameEngine) {
        val p = engine.player
        for (e in engine.enemies) {
            if (e.behavior == EnemyBehavior.DEAD || !engine.canBeHit(e) || e.id in p.phantomMarks) continue
            if (abs(e.x - p.x) <= 1.1f && abs(e.y - p.y) <= 2.4f) p.phantomMarks.add(e.id)
        }
    }

    private fun landHit(engine: KageGameEngine, move: SwordMove, index: Int) {
        val p = engine.player
        p.attackHitIds.clear()
        val fx = engine.fx
        val dir = if (p.facingRight) 1f else -1f
        when (move.action) {
            KageAction.ATTACK_4, KageAction.AIR_ATTACK_3, KageAction.HEAVY_2, KageAction.ATTACK_3 ->
                if (index > 0) {
                    fx.cue(if (index % 2 == 0) "corte" else "corte2")
                }
            KageAction.HEAVY_3 -> groundBreak(engine, p.x + dir * 1.1f, 1.0f)
            KageAction.THUNDER_FINISH -> if (index == 1) thunderBurst(engine)
            KageAction.PHANTOM_CUT -> if (index == 0) {
                // Out the other side: turn back to the enemies just crossed
                if (p.phantomMarks.isNotEmpty()) p.facingRight = !p.facingRight
                fx.flash(FxFlash(FxSheet.BOLT, p.x - dir * 2.0f, p.y + 1.0f, 4.6f, 0.22f, p.facingRight, variant = 1))
                fx.cue("raio")
            }
            else -> Unit
        }
        strikeWith(engine, move, index)
    }

    private fun strikeWith(engine: KageGameEngine, move: SwordMove, index: Int) {
        if (move.action == KageAction.PHANTOM_CUT) {
            val p = engine.player
            for (e in engine.enemies) {
                if (e.id !in p.phantomMarks || e.id in p.attackHitIds || e.behavior == EnemyBehavior.DEAD) continue
                p.attackHitIds.add(e.id)
                hit(engine, move, index, e, if (e.x >= p.x) 1f else -1f)
            }
            return
        }
        strike(engine, move, index, move.reach, move.around) {}
    }

    private inline fun strike(engine: KageGameEngine, move: SwordMove, index: Int, reach: Float, around: Boolean, extra: (EnemyEntity) -> Unit) {
        val p = engine.player
        val dir = if (p.facingRight) 1f else -1f
        for (e in engine.enemies) {
            if (e.behavior == EnemyBehavior.DEAD || e.id in p.attackHitIds || !engine.canBeHit(e)) continue
            val boss = e.type == EnemyType.B01_ASH_GUARDIAN
            val half = if (boss) 1.25f else 0.58f
            val tall = if (boss) 2.75f else 1.85f
            val dx = e.x - p.x
            val inReach = if (around) abs(dx) <= reach + half else dx * dir >= -0.45f - half * 0.5f && dx * dir <= reach + half
            if (!inReach || p.y > e.y + tall + move.below || p.y + GameConstants.KAGE_HEIGHT + move.above < e.y) continue
            p.attackHitIds.add(e.id)
            hit(engine, move, index, e, if (around && abs(dx) > 0.2f) sign(dx) else dir)
            extra(e)
        }
    }

    // ---------------------------------------------------------------- what a hit does

    private fun hit(engine: KageGameEngine, move: SwordMove, index: Int, e: EnemyEntity, push: Float) {
        val p = engine.player
        val fx = engine.fx
        val boss = e.type == EnemyType.B01_ASH_GUARDIAN
        val lastHit = index == move.hits.size - 1
        val strong = move.strong && lastHit
        val rhythm = GameConstants.rhythmLevel(p.comboCount)
        var damage = move.damage[index] * GameConstants.RHYTHM_DAMAGE[rhythm]
        if (boss && e.behavior == EnemyBehavior.STAGGER) damage *= 1.4f
        val airborne = !boss && e.y > GameConstants.groundElevationAt(e.x) + 0.10f

        val firm = engine.standsFirm(e, strong)
        engine.damageEnemy(e, damage.toInt(), push, isHeavy = strong)
        val dead = e.behavior == EnemyBehavior.DEAD

        // Freeze, camera and sound follow the strongest thing that happened this frame
        val freeze = when {
            !lastHit -> move.hitstop * 0.33f
            dead -> move.hitstop + 0.018f
            else -> move.hitstop
        }
        engine.freeze(freeze)
        if (lastHit || index % 2 == 0) fx.kick(push * (0.5f + move.kick * 4f), if (move.launch > 0f && lastHit) move.kick * 2.4f else 0f)
        if (move.finisher && lastHit) {
            fx.zoom(if (move.action == KageAction.THUNDER_FINISH) 0.050f else 0.026f)
            engine.addCameraShake(move.kick * 0.45f)
        }
        fx.cue(if (strong) "forte" else "acerto")
        hitLights(engine, e, push, strong, lastHit, move, rhythm)
        e.flinch = if (strong) 0.20f else 0.11f
        e.flinchDir = push
        takeBlow(e, move, strong, airborne || (move.launch > 0f && lastHit && !boss))

        if (dead) {
            // The blow carries the body away
            e.vx = push * (if (strong) 8.5f else 4.5f)
            e.vy = when {
                airborne && move.action == KageAction.AIR_ATTACK_4 -> -14f
                move.launch > 0f -> move.launch * 0.75f
                strong || airborne -> 4.2f
                else -> 2.4f
            }
            fx.embers(e.x, e.y, 1.7f, 16)
            fx.cue("cinza")
            if (strong && engine.nobodyLeftNearby()) {
                engine.slowMotion(0.30f, 0.22f)
                fx.zoom(0.045f)
                fx.cue("final")
            }
        } else if (firm) Unit
        else if (!boss) react(p, move, e, push, lastHit, airborne)
        else if (move.stagger >= 1.0f && lastHit) {
            e.behavior = EnemyBehavior.STAGGER
            e.stateTimer = 1.15f
        }

        if (!p.moveConnected) {
            p.moveConnected = true
            // Connecting gives the dash back, and once per jump the air chain too
            p.dashCooldown = minOf(p.dashCooldown, 0.05f)
            giveAirBack(p, e)
        }
        p.energy = (p.energy + if (p.attackHitIds.size == 1) move.energy else 1f).coerceAtMost(GameConstants.KAGE_MAX_ENERGY)
        p.comboCount++
        p.comboDisplayTimer = GameConstants.COMBO_KEEP_SEC
    }

    /** The way of the cut picks how the body takes it; two in a row never look alike. */
    private fun takeBlow(e: EnemyEntity, move: SwordMove, strong: Boolean, lifted: Boolean) {
        val options = when {
            lifted && move.action == KageAction.AIR_ATTACK_4 -> SLAMMED
            lifted -> if (strong) THROWN else HELD_UP
            else -> when (move.trail) {
                TrailKind.OVERHEAD -> if (strong) FROM_ABOVE_STRONG else FROM_ABOVE
                TrailKind.CUT_UP, TrailKind.RISING -> FROM_BELOW
                TrailKind.THRUST -> PIERCED
                TrailKind.SPIN, TrailKind.LOW -> if (strong) SWEPT_STRONG else SWEPT
                TrailKind.FALLING -> FROM_ABOVE
                else -> SIDEWAYS
            }
        }
        var pick = options[e.reactSerial % options.size]
        if (pick == e.react) pick = options[(e.reactSerial + 1) % options.size]
        e.react = pick
        e.reactSerial++
        e.reactAge = 0f
        e.reactStrong = strong
        e.downTimer = 0f
    }

    private fun react(p: PlayerState, move: SwordMove, e: EnemyEntity, push: Float, lastHit: Boolean, airborne: Boolean) {
        e.behavior = EnemyBehavior.HURT
        e.stateTimer = if (lastHit && move.strong) 0.46f else 0.34f
        val launch = if (lastHit) move.launch else 0f
        when {
            airborne -> {
                e.juggleHits++
                e.stateTimer = 0.50f
                val tired = e.juggleHits > GameConstants.JUGGLE_LIMIT
                when {
                    move.action == KageAction.AIR_ATTACK_4 || move.action == KageAction.PLUNGE_IMPACT -> {
                        // Hammered down; it bounces once, right into the next cut
                        e.vy = -19f
                        e.vx = push * 2.0f
                        e.floatTimer = 0f
                        e.slammed = true
                    }
                    tired -> {
                        e.floatTimer = 0f
                        e.vx = push * 2.5f
                    }
                    move.action == KageAction.AIR_CUT_DOWN -> {
                        e.vy = -13f
                        e.vx = push * 1.0f
                        e.floatTimer = 0f
                        e.slammed = true
                    }
                    launch > 0f -> {
                        e.vy = liftFor(e, launch * 0.8f)
                        e.vx = push * move.knock * 0.5f
                    }
                    else -> {
                        // Held up at the height of the blade
                        e.vy = ((p.y + 0.30f - e.y) * 5f).coerceIn(-4f, 1.6f)
                        e.floatTimer = 0.24f
                        e.vx = push * 0.9f
                    }
                }
            }
            launch > 0f -> {
                e.vy = launch
                e.vx = push * move.knock * 0.6f
                e.juggleHits = 0
                e.floatTimer = 0f
                e.stateTimer = 0.65f
            }
            else -> e.vx = push * (if (lastHit) move.knock else move.knock * 0.5f)
        }
        if (move.stagger > 0f && lastHit && !airborne) {
            e.behavior = EnemyBehavior.STAGGER
            e.stateTimer = move.stagger
        }
    }

    /** Keeps a juggled enemy inside the reach of the blade, however many times it is thrown up. */
    private fun liftFor(e: EnemyEntity, vy: Float): Float {
        val room = JUGGLE_CEILING - (e.y - GameConstants.groundElevationAt(e.x))
        return if (room <= 0f) 0f else minOf(vy, sqrt(2f * 28f * room))
    }

    fun triggerPlungeGroundImpact(engine: KageGameEngine) {
        val p = engine.player
        p.action = KageAction.PLUNGE_IMPACT
        p.actionTimer = GameConstants.PLUNGE_IMPACT_DURATION
        p.moveTime = 0f
        p.vx = 0f
        p.attackHitIds.clear()
        p.lastMove = KageAction.ATTACK_2       // a light tap after the crash goes on to the double cut
        p.comboResetTimer = GameConstants.PLUNGE_IMPACT_DURATION + GameConstants.COMBO_CHAIN_WINDOW
        groundBreak(engine, p.x, 1.1f)
        engine.addCameraShake(0.16f)
        // Hits both sides and throws everyone up, ready for the next cut
        strike(engine, PLUNGE_BLAST, 0, GameConstants.PLUNGE_AOE_RADIUS, around = true) {}
    }

    /** The thrown lightning and returned arrows hit with the same weight as the blade. */
    fun projectileHit(engine: KageGameEngine, e: EnemyEntity, push: Float) {
        val fx = engine.fx
        val y = e.y + if (e.type == EnemyType.B01_ASH_GUARDIAN) 1.45f else 1.05f
        fx.flash(FxFlash(FxSheet.BURST, e.x, y, 2.8f, 0.22f, push > 0f, behind = true))
        fx.hitSparks(e.x, y, push, 8, 4)
        fx.kick(push * 0.8f, 0f)
        fx.cue("forte")
        engine.freeze(0.035f)
        engine.player.comboCount++
        engine.player.comboDisplayTimer = GameConstants.COMBO_KEEP_SEC
        e.flinch = 0.16f
        e.flinchDir = push
        takeBlow(e, THROWN_BY_LIGHT, true, false)
        if (e.behavior == EnemyBehavior.DEAD) {
            e.vx = push * 7f
            e.vy = 4f
            fx.embers(e.x, e.y, 1.7f, 16)
            fx.cue("cinza")
        }
    }

    // ---------------------------------------------------------------- lights

    private fun leaveGhost(engine: KageGameEngine) {
        val p = engine.player
        val m = SwordMoves.of(p.action)
        engine.fx.ghost(FxGhost(p.x, p.y, p.facingRight, p.action, if (m == null) 0f else p.moveTime, 0.20f))
    }

    /**
     * The ribbon of the blade. Each cut starts at the angle where the wind-up drawing holds the sword and
     * ends where the strike drawing leaves it, seen from the shoulder: 0 ahead, 90 straight up.
     */
    private fun trail(engine: KageGameEngine, move: SwordMove, index: Int, hitAt: Float) {
        val p = engine.player
        val k = move.trailSize * (1f + 0.05f * GameConstants.rhythmLevel(p.comboCount))
        val t = 0.19f + 0.05f * move.trailSize
        fun swing(from: Float, to: Float, tip: Float, squash: Float, tilt: Float = 0f, x: Float = 0.10f, y: Float = 1.28f, time: Float = t, width: Float = 0.52f) {
            val sweep = if (abs(to - from) > 300f) 0.10f else 0.055f
            engine.fx.swing(FxSwing(p.x, p.y + y, x, p.facingRight, from, to, tip * k, width * k, squash, tilt, time, sweep, (hitAt - sweep + 0.006f).coerceAtLeast(0f)))
        }
        when (move.trail) {
            TrailKind.CUT_DOWN -> swing(128f, -36f, 1.70f, 0.84f)
            TrailKind.CUT_UP -> swing(-58f, 96f, 1.70f, 0.80f)
            TrailKind.CUT_FLAT -> if (index % 2 == 0) swing(FLURRY_FROM[index % 6], FLURRY_TO[index % 6], 1.75f, 0.66f, time = 0.15f, width = 0.42f)
                else swing(FLURRY_FROM[index % 6], FLURRY_TO[index % 6], 1.65f, 0.74f, time = 0.15f, width = 0.42f)
            TrailKind.OVERHEAD -> if (index == 0 && move.hits.size > 1) swing(-70f, 118f, 1.80f, 0.88f) else swing(158f, -52f, 1.90f, 0.96f, width = 0.72f)
            TrailKind.RISING -> swing(-82f, 128f, 1.85f, 0.98f, y = 1.15f, width = 0.66f)
            TrailKind.SPIN -> {
                val back = index % 2 == 1
                if (move.air) swing(if (back) 20f else 200f, if (back) -330f else -150f, 1.95f, 0.88f, x = 0f, y = 0.95f, time = 0.17f)
                else swing(if (back) -190f else 200f, if (back) 175f else -170f, 2.35f, 0.34f, tilt = 5f, x = 0f, y = 1.05f, time = t + 0.05f)
            }
            TrailKind.FALLING -> swing(62f, -148f, 1.75f, 0.95f, x = 0f, y = 0.95f)
            TrailKind.LOW -> swing(200f, -170f, 2.35f, 0.20f, x = 0f, y = 0.35f)
            TrailKind.THRUST, TrailKind.NONE -> Unit
        }
    }

    private fun thrustLight(engine: KageGameEngine, move: SwordMove) {
        val p = engine.player
        val dir = if (p.facingRight) 1f else -1f
        engine.fx.flash(FxFlash(FxSheet.THRUST, p.x + dir * 1.2f, p.y + 1.0f, 4.4f * move.trailSize, 0.22f, p.facingRight, followKage = true))
        if (move.action == KageAction.THUNDER_THRUST) {
            engine.fx.flash(FxFlash(FxSheet.BOLT, p.x + dir * 0.6f, p.y + 1.0f, 5.4f, 0.20f, p.facingRight, followKage = true))
        }
    }

    /** Lightning runs into the blade before the big finisher. */
    private fun gather(engine: KageGameEngine) {
        val p = engine.player
        engine.fx.flash(FxFlash(FxSheet.GLOW, p.x, p.y + 1.5f, 3.2f, 0.16f, followKage = true, behind = true))
        for (i in 0..2) engine.fx.flash(FxFlash(FxSheet.BOLT, p.x, p.y + 1.6f, 2.8f, 0.14f, i % 2 == 0, rotation = -70f + i * 60f, variant = i, followKage = true, behind = true))
    }

    private fun thunderBurst(engine: KageGameEngine) {
        val p = engine.player
        val fx = engine.fx
        val move = SwordMoves.of(KageAction.THUNDER_FINISH)!!
        fx.flash(FxFlash(FxSheet.GLOW, p.x, p.y + 1.0f, 9.0f, 0.26f, behind = true, strength = 0.9f))
        fx.flash(FxFlash(FxSheet.BURST, p.x, p.y + 1.1f, 5.6f, 0.34f, behind = true))
        for (i in 0..4) fx.flash(FxFlash(FxSheet.BOLT, p.x, p.y + 1.1f, 6.8f, 0.24f, true, rotation = -14f - i * 38f, variant = i, behind = true))
        groundBreak(engine, p.x, 1.35f)
        fx.radialSparks(p.x, p.y + 1.0f, 26, 15f)
        fx.kick(0f, 1.6f)
        fx.cue("trovao")
    }

    private fun groundBreak(engine: KageGameEngine, x: Float, k: Float, behind: Boolean = true) {
        val g = GameConstants.groundElevationAt(x)
        val fx = engine.fx
        fx.flash(FxFlash(FxSheet.CRACK, x, g + 0.02f, 4.6f * k, 1.5f, behind = true))
        fx.flash(FxFlash(FxSheet.SLAM, x, g, 4.8f * k, 0.34f, behind = behind))
        fx.radialSparks(x, g + 0.3f, 10, 11f)
        fx.kick(0f, -1.7f * k)
        fx.cue("pancada")
    }

    private fun hitLights(engine: KageGameEngine, e: EnemyEntity, push: Float, strong: Boolean, lastHit: Boolean, move: SwordMove, rhythm: Int) {
        val fx = engine.fx
        val p = engine.player
        val boss = e.type == EnemyType.B01_ASH_GUARDIAN
        val x = if (boss) (p.x + (if (p.facingRight) 1.4f else -1.4f)).coerceIn(e.x - 1.0f, e.x + 1.0f) else e.x - push * 0.15f
        val y = e.y + (if (boss) 1.45f else 1.05f)
        val flurry = move.hits.size > 2 && !lastHit
        val big = move.finisher && lastHit
        // The flash opens behind the bodies, so the pose and the blow stay in sight; in front there is only a small spark on the blade
        if (strong) {
            fx.flash(FxFlash(FxSheet.BURST, x + push * 0.3f, y, if (big) 3.6f else 2.7f, if (big) 0.28f else 0.20f, push > 0f, rotation = p.moveHitIndex * 40f, behind = true))
            fx.flash(FxFlash(FxSheet.EMBER_BURST, x + push * 0.5f, y, if (big) 3.0f else 2.3f, 0.26f, push > 0f, rotation = 25f, behind = true))
        } else if (!flurry) fx.flash(FxFlash(FxSheet.EMBER_BURST, x + push * 0.35f, y, 1.7f, 0.16f, push > 0f, rotation = p.moveHitIndex * 40f, behind = true))
        val dy = floatArrayOf(0.25f, -0.10f, 0.45f, 0.05f)[e.reactSerial % 4]
        fx.flash(FxFlash(FxSheet.BURST, x - push * 0.28f, y + dy, if (strong) 1.05f else 0.75f, 0.10f, push > 0f, rotation = p.moveHitIndex * 70f))
        fx.hitSparks(x, y + dy, push, if (big) 14 else if (strong) 8 else if (flurry) 2 else 4, if (big) 8 else if (strong) 4 else if (flurry) 1 else 2)
        if (move.action == KageAction.PHANTOM_CUT || (rhythm >= 3 && lastHit && e.reactSerial % 3 == 0)) {
            for (i in 0..2) fx.flash(FxFlash(FxSheet.BOLT, x, y, 3.4f, 0.16f, i % 2 == 0, rotation = -60f + i * 55f, variant = i + 1, behind = true))
        }
    }

    const val FLIP_SEC = 0.34f
    private const val CUT_DOWN_SPEED = -12f
    private const val JUGGLE_CEILING = 2.0f
    private const val PLUNGE_MIN_HEIGHT = 1.5f
    private const val PLUNGE_HOP_SPEED = 13f
    private const val LAUNCHER_KAGE_VY = 8.4f
    private val SIDEWAYS = arrayOf(HitReact.HEAD_BACK, HitReact.DOUBLED, HitReact.TWISTED, HitReact.CRUSHED)
    private val FROM_BELOW = arrayOf(HitReact.HEAD_BACK, HitReact.TWISTED, HitReact.ARCHED)
    private val FROM_ABOVE = arrayOf(HitReact.CRUSHED, HitReact.DOUBLED)
    private val FROM_ABOVE_STRONG = arrayOf(HitReact.ON_HANDS, HitReact.CRUSHED)
    private val PIERCED = arrayOf(HitReact.DOUBLED, HitReact.HEAD_BACK)
    private val SWEPT = arrayOf(HitReact.TWISTED, HitReact.DOUBLED, HitReact.HEAD_BACK)
    private val SWEPT_STRONG = arrayOf(HitReact.TWISTED, HitReact.ON_HANDS)
    private val HELD_UP = arrayOf(HitReact.ARCHED, HitReact.DOUBLED, HitReact.HEAD_BACK)
    private val THROWN = arrayOf(HitReact.TUMBLING, HitReact.ARCHED)
    private val SLAMMED = arrayOf(HitReact.TUMBLING, HitReact.DOUBLED)
    private val FLURRY_FROM = floatArrayOf(78f, -62f, 112f, -40f, 60f, 135f)
    private val FLURRY_TO = floatArrayOf(-30f, 48f, -12f, 84f, -58f, -44f)
    private val AIR_CHAIN = listOf(KageAction.AIR_ATTACK_1, KageAction.AIR_ATTACK_2, KageAction.AIR_ATTACK_3, KageAction.AIR_ATTACK_4)
    private val THROWN_BY_LIGHT = SwordMove(KageAction.POWER_SLASH, "", floatArrayOf(0f), intArrayOf(0), next = 0f, end = 0f, strong = true, trail = TrailKind.THRUST)
    private val PLUNGE_PASS = SwordMove(KageAction.PLUNGE_FALL, "", floatArrayOf(0f), intArrayOf(8), next = 9f, end = 9f, hitstop = 0.010f, kick = 0f, energy = 3f, knock = 0.6f, trail = TrailKind.NONE)
    private val PLUNGE_BLAST = SwordMove(
        KageAction.PLUNGE_IMPACT, "", floatArrayOf(0f), intArrayOf(GameConstants.PLUNGE_DAMAGE), next = 0f, end = 0f,
        launch = 8.6f, knock = 1.4f, hitstop = 0.070f, kick = 0.22f, energy = 6f, strong = true, finisher = true, trail = TrailKind.NONE
    )
}
