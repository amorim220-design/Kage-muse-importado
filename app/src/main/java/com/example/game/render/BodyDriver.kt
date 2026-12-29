package com.example.game.render

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import com.example.game.assets.KageAssetStore
import com.example.game.engine.KageGameEngine
import com.example.game.model.*
import kotlin.math.abs
import kotlin.math.sin

/** The living bodies on screen, one per fighter. */
internal object Bodies {
    private var owner: KageGameEngine? = null
    private val kage = BodyMotion()
    private val enemies = HashMap<Int, BodyMotion>()

    /** Comes on when a fight starts and fades after it. */
    var fight = 0f
        private set
    private var fightClock = 0f

    fun updateFight(engine: KageGameEngine) {
        claim(engine)
        val on = engine.isInCombat() || engine.bossArenaLocked || engine.player.comboDisplayTimer > 0f || SwordMoves.of(engine.player.action) != null
        val dt = (engine.fx.bodyTime - fightClock).coerceIn(0f, 0.1f)
        fightClock = engine.fx.bodyTime
        fight = (fight + (if (on) dt * 6f else -dt * 1.6f)).coerceIn(0f, 1f)
    }

    private fun claim(engine: KageGameEngine) {
        if (owner === engine) return
        owner = engine
        kage.reset()
        enemies.clear()
    }

    fun kage(engine: KageGameEngine): BodyMotion {
        claim(engine)
        return kage
    }

    fun enemy(engine: KageGameEngine, e: EnemyEntity): BodyMotion {
        claim(engine)
        val body = enemies.getOrPut(e.id) { BodyMotion() }
        // A new stage brings new enemies under the old numbers
        if (body.owner !== e) {
            body.reset()
            body.owner = e
        }
        return body
    }
}

/** Seconds since this body was last drawn, by the clock that slows down with the hits. */
private fun BodyMotion.tick(now: Float): Float {
    val dt = if (clock < 0f || now < clock) 0f else (now - clock).coerceAtMost(0.05f)
    clock = now
    return dt
}

internal fun BodyMotion.driveKage(p: PlayerState, pose: KagePose, assets: KageAssetStore, now: Float) {
    val dt = tick(now)
    val was = tag as KageAction?
    val dir = if (p.facingRight) 1f else -1f
    // Personagem em pe: ~174px no canvas antigo 260x210, ~296px na celula 512x432,
    // ~514px na celula do video V01 416x552 (bbox idle y25..539)
    val unit = GameConstants.KAGE_HEIGHT / when {
        pose.sprite.width == 640 -> 300f // celula refinada 640x400
        pose.sprite.width in 400..511 -> 514f
        pose.sprite.width >= 512 -> 296f
        else -> 174f
    }
    val sword = SwordMoves.of(p.action)

    if (p.action != was) {
        when (p.action) {
            KageAction.JUMP_RISE -> stretchV += 2.6f
            KageAction.LAND, KageAction.PLUNGE_IMPACT -> stretchV -= 4.4f
            KageAction.DASH -> bendV += dir * 5f
            KageAction.HURT -> {
                bendV -= dir * 11f
                push(0.45f, -dir * 5f)
            }
            KageAction.PARRY_DEFLECT -> bendV -= dir * 5f
            KageAction.LAUNCHER, KageAction.AIR_CUT_UP -> stretchV -= 2.0f
            // The body goes back a little before it goes in
            else -> if (sword != null) bendV -= dir * 2.6f
        }
        serial = 0
        tag = p.action
    }
    if (sword != null && p.moveHitIndex > serial) {
        serial = p.moveHitIndex
        val force = if (sword.strong && serial == sword.hits.size) 8.5f else 4.8f
        bendV += dir * force
        push(0.55f, dir * force * 0.45f)
        when (p.action) {
            KageAction.LAUNCHER, KageAction.AIR_CUT_UP -> stretchV += 4.2f
            KageAction.HEAVY_3, KageAction.THUNDER_FINISH, KageAction.AIR_ATTACK_4 -> stretchV -= 3.4f
            else -> Unit
        }
    }

    // The run keeps its own drawings, one after the other, exactly as they are
    val running = p.action == KageAction.RUN && was == KageAction.RUN
    val spinning = p.action == KageAction.AIR_ATTACK_3 || (p.flipTimer > 0f && sword == null)
    show(pose.sprite, assets.shapes.of(pose.sprite), p.facingRight != pose.mirror, unit, if (pose.mirror) -pose.lean else pose.lean,
        if (pose.mirror) -pose.shift else pose.shift, pose.lift, bridge = !running, spinning = spinning)
    pivot += ((if (pose.spin || !p.onGround) 0.92f else 0f) - pivot) * (dt * 26f).coerceAtMost(1f)

    bendGoal = when (p.action) {
        KageAction.IDLE -> 0.018f * sin(now * 2.1f)
        KageAction.RUN -> dir * 0.055f
        KageAction.DASH -> dir * 0.13f
        KageAction.JUMP_RISE, KageAction.JUMP_APEX, KageAction.JUMP_FALL -> (p.vx * 0.012f).coerceIn(-0.10f, 0.10f)
        else -> if (sword != null) dir * 0.04f else 0f
    }
    // Rising stretches the body, falling and landing squash it: weight instead of paper
    stretchGoal = when {
        !p.onGround -> (p.vy * 0.011f).coerceIn(-0.10f, 0.12f)
        p.action == KageAction.LAND || p.action == KageAction.PLUNGE_IMPACT -> -0.07f
        sword != null -> 0.03f
        else -> 0f
    }
    val pace = when {
        sword != null || p.action == KageAction.PLUNGE_FALL || p.action == KageAction.PLUNGE_IMPACT -> 58f
        p.action == KageAction.DASH || p.action == KageAction.POWER_SLASH || p.action == KageAction.PARRY_GUARD || p.action == KageAction.PARRY_DEFLECT -> 52f
        p.action == KageAction.HURT -> 40f
        p.action == KageAction.RUN -> 34f
        p.action == KageAction.IDLE -> 17f
        else -> 26f
    }
    step(dt, pace, if (p.action == KageAction.RUN) 0f else p.vx)
}

internal fun BodyMotion.driveEnemy(e: EnemyEntity, image: ImageBitmap, assets: KageAssetStore, now: Float, tall: Float) {
    val dt = tick(now)
    val boss = e.type == EnemyType.B01_ASH_GUARDIAN
    val height = e.y - GameConstants.groundElevationAt(e.x)
    val aloft = !boss && height > 0.12f
    val push = e.flinchDir

    if (e.reactSerial != serial) {
        serial = e.reactSerial
        count++
        if (boss) {
            // Too heavy to be thrown around: it takes most cuts standing and rocks on the strong ones
            if (e.reactStrong) {
                bendV += push * 6.5f
                push(0.4f, push * 2.2f)
                stretchV -= 1.6f
            } else if (count % 3 == 0) bendV += push * 2.6f * (if (count % 2 == 0) 1f else -0.6f)
        } else takeBlow(e.react, push, if (e.reactStrong) 1.35f else 1f, aloft)
    }
    if (e.behavior != tag) {
        when (e.behavior) {
            EnemyBehavior.TELEGRAPH -> bendV -= (if (e.facingRight) 1f else -1f) * 2f
            EnemyBehavior.ATTACK -> bendV += (if (e.facingRight) 1f else -1f) * (if (boss) 6f else 5f)
            else -> Unit
        }
        tag = e.behavior
    }
    // Falling flat or landing on its feet
    val down = !boss && (e.downTimer > 0f || (e.behavior == EnemyBehavior.DEAD && !aloft))
    if (wasAloft && !aloft) {
        stretchV -= 5f
        turn = turn.mod(360f).let { if (it > 180f) it - 360f else it }
        spin = 0f
    }
    wasAloft = aloft

    // Turned around by the blow, and back
    val turned = !boss && e.react == HitReact.TWISTED && e.reactAge < 0.13f && (e.behavior == EnemyBehavior.HURT || e.behavior == EnemyBehavior.DEAD)
    show(image, assets.shapes.of(image), e.facingRight != turned, tall / image.height)
    pivot += ((if (aloft) 0.95f else 0f) - pivot) * (dt * 22f).coerceAtMost(1f)

    val hurt = e.behavior == EnemyBehavior.HURT || e.behavior == EnemyBehavior.STAGGER || e.behavior == EnemyBehavior.DEAD
    if (aloft && spin != 0f) {
        turn += spin * dt
        turnGoal = turn
        turnV = 0f
    } else turnGoal = when {
        !aloft || !hurt -> 0f
        e.react == HitReact.DOUBLED -> -push * 26f
        e.react == HitReact.HEAD_BACK -> push * 48f
        else -> push * (34f + 22f * (height / 1.5f).coerceAtMost(1f))
    }
    bendGoal = when {
        boss -> if (e.behavior == EnemyBehavior.STAGGER) 0.05f * sin(now * 5f) else 0.03f * sin(now * 1.6f)
        aloft && hurt -> push * (if (e.react == HitReact.DOUBLED) -0.22f else 0.26f)
        e.behavior == EnemyBehavior.STAGGER -> 0.07f * sin(now * 6.5f + e.id)
        e.behavior == EnemyBehavior.IDLE || e.behavior == EnemyBehavior.RECOVER -> 0.025f * sin(now * 2f + e.id)
        else -> 0f
    }
    stretchGoal = if (aloft) (e.vy * 0.010f).coerceIn(-0.09f, 0.10f) else 0f
    val pace = when {
        boss -> if (e.behavior == EnemyBehavior.ATTACK) 34f else 15f
        down -> 26f
        e.behavior == EnemyBehavior.HURT || e.behavior == EnemyBehavior.DEAD -> if (e.reactAge < 0.12f) 44f else 20f
        e.behavior == EnemyBehavior.ATTACK || e.behavior == EnemyBehavior.TELEGRAPH -> 34f
        e.behavior == EnemyBehavior.STAGGER -> 18f
        else -> 14f
    }
    step(dt, pace, e.vx, bendPace = if (boss) 13f else 21f, bendDamp = if (boss) 0.55f else 0.34f)
}

/** The push each kind of blow gives to head, chest and hips. */
private fun BodyMotion.takeBlow(react: HitReact, push: Float, k: Float, aloft: Boolean) {
    spin = 0f
    when (react) {
        HitReact.HEAD_BACK -> {
            bendV = push * 15f * k
            push(0.35f, -push * 3f)
        }
        HitReact.CRUSHED -> {
            bendV = -push * 6f * k
            stretchV = -6.5f * k
            push(0.5f, push * 2f)
        }
        HitReact.DOUBLED -> {
            bendV = -push * 9f * k
            push(0.40f, push * 11f * k)
            stretchV = -2.5f
        }
        HitReact.TWISTED -> {
            bendV = push * 8f * k
            push(0.8f, push * 6f)
        }
        HitReact.ON_HANDS -> {
            bendV = push * 4f
            stretchV = -5f
        }
        HitReact.ARCHED -> {
            bendV = push * 13f * k
            push(0.45f, push * 7f)
            stretchV = 4.5f
        }
        HitReact.TUMBLING -> {
            stretchV = 2.5f
            if (aloft || k > 1f) spin = push * 620f else bendV = push * 12f
        }
    }
}

private val points = FloatArray(BodyMotion.FLOATS)

/** Where a spot of the drawing (0 to 1 across and down) ended up on the body drawn last, in pixels from its feet. */
internal fun lastBodySpot(u: Float, v: Float): Offset {
    val gx = (u * BodyMotion.COLS).coerceIn(0f, BodyMotion.COLS - 0.001f)
    val gy = (v * BodyMotion.ROWS).coerceIn(0f, BodyMotion.ROWS - 0.001f)
    val c = gx.toInt()
    val r = gy.toInt()
    val fx = gx - c
    val fy = gy - r
    fun at(dc: Int, dr: Int, axis: Int) = points[((r + dr) * (BodyMotion.COLS + 1) + c + dc) * 2 + axis]
    fun mix(axis: Int) = (at(0, 0, axis) * (1f - fx) + at(1, 0, axis) * fx) * (1f - fy) + (at(0, 1, axis) * (1f - fx) + at(1, 1, axis) * fx) * fy
    return Offset(mix(0), mix(1))
}

private val light = BodyLight()

/**
 * A body under the light of the street, with its shadow on the path.
 * @param at    its place in the world, for the lights near it
 * @param tall  its height standing, in world units
 * @param drop  how far under its feet the ground is, in pixels
 * @param rim   colour of the light that catches its edge from above
 * @param fight 0 to 1, how much it is brought out of the dark; over 1 the whole edge burns, as a warning
 */
internal fun DrawScope.drawBody(
    body: BodyMotion, engine: KageGameEngine, at: Float, tall: Float, sx: Float, feetY: Float, drop: Float, ppu: Float,
    alpha: Float, tint: Int, rim: Int, fight: Float
) {
    val image = body.sprite ?: return
    body.mesh(points, ppu)
    light.look(engine, at)
    light.shade(points, ppu, tall)
    val slope = (GameConstants.groundElevationAt(at - 0.45f) - GameConstants.groundElevationAt(at + 0.45f)) / 0.9f
    light.fall(points, ppu, tall, drop, slope, body.angle, body.pivot, 0.42f * alpha)
    val canvas = drawContext.canvas
    canvas.save()
    canvas.translate(sx, feetY)
    MeshCanvas.shade(canvas, image, BodyMotion.COLS, BodyMotion.ROWS, light.shadow, light.shadowColors)
    canvas.restore()
    withTransform({
        translate(sx, feetY)
        val a = body.angle
        if (abs(a) > 0.05f) rotate(a, Offset(0f, -body.pivot * ppu))
    }) {
        val c = drawContext.canvas
        val burning = fight > 1f
        if (fight > 0.05f && alpha > 0.3f) {
            // The same body in one colour, a hair up: what sticks out is the edge that the light catches
            val w = ppu * if (burning) 0.012f else 0.008f
            for (side in 0..(if (burning) 2 else 0)) {
                val dx = if (side == 0) (if (burning) -w else -w * 0.6f) else if (side == 1) w else 0f
                val dy = if (side == 1 || (burning && side == 0)) 0f else -w * 1.2f
                c.save()
                c.translate(dx, dy)
                MeshCanvas.body(c, image, BodyMotion.COLS, BodyMotion.ROWS, points, alpha * fight * (if (burning) 0.34f else 0.40f), rim, 0f)
                c.restore()
            }
        }
        val prev = body.prevSprite
        if (prev != null && body.prevFade > 0.01f) {
            MeshCanvas.lit(c, prev, BodyMotion.COLS, BodyMotion.ROWS, points, light.colors, alpha * body.prevFade * 0.80f, tint, fight.coerceAtMost(1f))
            MeshCanvas.lit(c, image, BodyMotion.COLS, BodyMotion.ROWS, points, light.colors, alpha * (1f - body.prevFade * 0.45f), tint, fight.coerceAtMost(1f))
        } else {
            MeshCanvas.lit(c, image, BodyMotion.COLS, BodyMotion.ROWS, points, light.colors, alpha, tint, fight.coerceAtMost(1f))
        }
    }
}
