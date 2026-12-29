package com.example.game.render

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.example.game.engine.KageGameEngine
import com.example.game.engine.Storm
import com.example.game.model.GameConstants
import kotlin.math.floor
import kotlin.math.sin

/** Fire, lamps, mist and sky, prepared by ferramentas/faz_ambiente.py. */
class SceneSheets(
    val fire: ImageBitmap,
    val firewood: ImageBitmap,
    val warmth: ImageBitmap,
    val smoke: ImageBitmap,
    val mist: ImageBitmap,
    val post: ImageBitmap,
    val lamp: ImageBitmap,
    val clouds: ImageBitmap,
    val farBolt: ImageBitmap,
    val shrine: ImageBitmap,
    val scroll: ImageBitmap,
    val grass: ImageBitmap
)

/** What moves in the village besides the fighters. Everything follows the clock of the world. */
internal object SceneLife {
    class Prop(val x: Float, val depth: Float, val size: Float)

    // In the yard between the path and the houses, where the ground dips and lets them show
    val fires = listOf(Prop(8.4f, 0.80f, 1.0f), Prop(23.6f, 0.76f, 1.15f), Prop(40.6f, 0.80f, 1.0f), Prop(55.6f, 0.78f, 1.1f))
    private val PUDDLES = listOf(6.5f, 12.8f, 19.4f, 26.2f, 34.8f, 42.5f, 50.6f, 58.3f, 65.8f, 73.5f, 81.2f, 87.6f)
    val lamps = listOf(Prop(2.6f, 0.90f, 1f), Prop(14.6f, 0.92f, 1f), Prop(30.2f, 0.90f, 1f), Prop(47.4f, 0.92f, 1f), Prop(62.6f, 0.90f, 1f), Prop(79.0f, 0.92f, 1f))

    /** Where each fire and lamp falls on the path as it is seen now, how far it reaches and its strength. */
    inline fun eachFire(camX: Float, time: Float, use: (at: Float, reach: Float, power: Float) -> Unit) {
        for (k in fires.indices) use(camX + (fires[k].x - camX) * fires[k].depth, 3.2f, 0.92f + 0.08f * sin((time + k * 3.7f) * 11.3f))
        for (p in lamps) use(camX + (p.x - camX) * p.depth, 1.7f, 0.42f)
    }

    /** Fights ask for a calmer sky. Moves slowly, so the change is never seen. */
    private var calm = 1f
    private const val CALM_FIGHT = 0.60f

    /** 0 to 1, how much the sky is lit right now. */
    fun skyLight(engine: KageGameEngine): Float {
        val goal = if (engine.isInCombat() || engine.bossArenaLocked) CALM_FIGHT else 1f
        calm += (goal - calm) * 0.04f
        val s = Storm.current(engine.worldTime) ?: return 0f
        return Storm.light(s, engine.worldTime) * calm
    }

    /** 1 while exploring, 0 in a fight, where the phone has better things to draw. */
    private fun peace() = ((calm - CALM_FIGHT) / (1f - CALM_FIGHT) - 0.1f).coerceIn(0f, 1f)

    /** How much more light the whole sky and the houses get from the storm. */
    fun flare(light: Float): Float = 0.75f * light * peace()

    /** The cloud that lights up from inside and, now and then, a bolt far away. Pale violet: Kage's lightning is the blue one. */
    fun sky(scope: DrawScope, art: SceneSheets, engine: KageGameEngine, light: Float, shrine: Float) = with(scope) {
        if (light < 0.02f) return@with
        val s = Storm.current(engine.worldTime) ?: return@with
        val x = if (shrine > 0.5f) size.width * (0.20f + 0.10f * s.place) else size.width * (0.14f + 0.72f * s.place)
        val part = (s.place * 2.99f).toInt()
        val pw = art.clouds.width / 3
        val w = size.height * 1.15f
        val h = w * art.clouds.height / pw
        drawImage(
            art.clouds, IntOffset(part * pw, 0), IntSize(pw, art.clouds.height),
            IntOffset((x - w * 0.5f).toInt(), (-size.height * 0.10f).toInt()), IntSize(w.toInt(), h.toInt()),
            alpha = light.coerceAtMost(1f) * (1f - 0.65f * shrine), blendMode = BlendMode.Plus // the sky of the shrine is bright already
        )
        if (s.bolt >= 0 && shrine < 0.5f) {
            val age = engine.worldTime - s.at
            val show = (light / s.power) * (1f - ((age - 0.10f) / 0.42f).coerceIn(0f, 1f))
            if (show > 0.02f) {
                val bw = art.farBolt.width / 2
                val bh = size.height * 0.60f
                drawImage(
                    art.farBolt, IntOffset(s.bolt * bw, 0), IntSize(bw, art.farBolt.height),
                    IntOffset((x - bh * bw / art.farBolt.height * 0.5f).toInt(), (size.height * 0.02f).toInt()), IntSize((bh * bw / art.farBolt.height).toInt(), bh.toInt()),
                    alpha = show.coerceAtMost(1f) * 0.85f, blendMode = BlendMode.Plus
                )
            }
        }
    }

    /** Fires, lamps and mist of the yard. Drawn over the houses and under the path. */
    fun yard(scope: DrawScope, art: SceneSheets, camX: Float, ppu: Float, kickX: Float, time: Float) = with(scope) {
        val half = size.width * 0.5f
        fun place(p: Prop) = half + (p.x - camX) * ppu * p.depth + kickX * p.depth
        // Mist creeps along the yard, a little on its own and a little with the camera
        val mw = 15f * ppu
        val slide = (camX * 0.78f + time * 0.22f) * ppu
        var i = floor(slide / mw).toInt()
        val my = (size.height * 0.60f).toInt()
        while (i * mw - slide < size.width) {
            val left = floor(i * mw - slide).toInt()
            val right = floor((i + 1) * mw - slide).toInt()
            drawImage(art.mist, IntOffset.Zero, IntSize(art.mist.width, art.mist.height), IntOffset(left, my), IntSize(right - left, (size.height * 0.20f).toInt()))
            i++
        }
        for (k in lamps.indices) {
            val p = lamps[k]
            val u = ppu * p.depth
            val x = place(p)
            if (x < -3f * u || x > size.width + 3f * u) continue
            lamp(art, x, YardFloor.heightAt(p.depth) * size.height, u, time, k)
        }
        for (k in fires.indices) {
            val p = fires[k]
            val u = ppu * p.depth * p.size
            val x = place(p)
            if (x < -3f * u || x > size.width + 3f * u) continue
            bonfire(art, x, YardFloor.heightAt(p.depth) * size.height, u, time + k * 3.7f)
        }
    }

    private fun DrawScope.bonfire(art: SceneSheets, x: Float, y: Float, u: Float, time: Float) {
        val flick = 0.80f + 0.09f * sin(time * 11.3f) + 0.07f * sin(time * 17.9f + 1f) + 0.04f * sin(time * 29f)
        // Light on the walls behind and on the wet ground
        softLight(art.warmth, x, y - 0.75f * u, 5.2f * u, 4.2f * u, 0.42f * flick)
        softLight(art.warmth, x, y + 0.05f * u, 3.6f * u, 0.75f * u, 0.60f * flick)
        for (s in 0..4) {
            val t = (time * 0.21f + s / 3f) % 1f
            val d = (0.8f + 1.5f * t) * u
            softLight(art.smoke, x + (0.55f * t * t + 0.10f * sin(time * 0.9f + s * 2f)) * u, y - (0.9f + 2.1f * t) * u, d, d, 0.34f * (t * 5f).coerceAtMost(1f) * (1f - t), null, BlendMode.SrcOver)
        }
        drawImage(
            art.firewood, IntOffset.Zero, IntSize(art.firewood.width, art.firewood.height),
            IntOffset((x - 0.62f * u).toInt(), (y - 0.36f * u).toInt()), IntSize((1.24f * u).toInt(), (0.46f * u).toInt())
        )
        softLight(art.warmth, x, y - 0.12f * u, 1.5f * u, 0.7f * u, 0.75f * flick)
        val step = (time * 15f).toInt()
        flame(art.fire, x - 0.24f * u, y - 0.05f * u, 0.74f * u, step + 5, false, 0.9f)
        flame(art.fire, x + 0.24f * u, y - 0.04f * u, 0.66f * u, step + 11, true, 0.9f)
        flame(art.fire, x, y - 0.02f * u, 1.18f * u, step, (step / 48) % 2 == 0, 1f)
        for (s in 0 until 14) {
            val t = (time * (0.42f + 0.06f * s) + s * 0.37f) % 1f
            val ex = x + (0.34f * sin(s * 2.4f) + 0.22f * sin(time * 1.7f + s * 1.3f) * t) * u
            val ey = y - (0.35f + 1.75f * t) * u
            drawLine(EMBER.copy(alpha = (1f - t) * 0.95f), Offset(ex, ey), Offset(ex + 0.02f * u, ey - 0.05f * u), 0.030f * u, StrokeCap.Round, blendMode = BlendMode.Plus)
        }
    }

    /** One tongue of the fire sheet, standing on ([x], [y]). */
    fun DrawScope.flame(sheet: ImageBitmap, x: Float, y: Float, h: Float, step: Int, flip: Boolean, alpha: Float, tint: ColorFilter? = null) {
        val fw = sheet.width / FRAMES
        val w = h * fw / sheet.height
        withTransform({ if (flip) scale(-1f, 1f, Offset(x, y)) }) {
            drawImage(
                sheet, IntOffset((step.mod(FRAMES)) * fw, 0), IntSize(fw, sheet.height),
                IntOffset((x - w * 0.5f).toInt(), (y - h).toInt()), IntSize(w.toInt().coerceAtLeast(1), h.toInt().coerceAtLeast(1)),
                alpha = alpha, colorFilter = tint, blendMode = BlendMode.Plus
            )
        }
    }

    private fun DrawScope.lamp(art: SceneSheets, x: Float, y: Float, u: Float, time: Float, k: Int) {
        val h = 2.35f * u
        val w = h * art.post.width / art.post.height
        val left = x - w * 0.16f
        val top = y - h * 0.94f
        drawImage(art.post, IntOffset.Zero, IntSize(art.post.width, art.post.height), IntOffset(left.toInt(), top.toInt()), IntSize(w.toInt(), h.toInt()))
        // The lamp hangs from the arm and swings with the wind
        val hook = Offset(left + w * (29f / 70f), top + h * (17f / 150f))
        val lh = h * (50f / 150f)
        val lw = lh * art.lamp.width / art.lamp.height
        val swing = 5.5f * sin(time * 1.55f + k * 1.9f) + 3f * sin(time * 0.63f + k) * sin(time * 2.7f)
        val glow = 0.82f + 0.08f * sin(time * 7.1f + k) + 0.06f * sin(time * 12.7f + k * 2f)
        withTransform({ rotate(swing, hook) }) {
            val c = Offset(hook.x, hook.y + lh * 0.52f)
            softLight(art.warmth, c.x, c.y, 2.3f * u, 2.3f * u, 0.34f * glow, LAMP)
            drawImage(art.lamp, IntOffset.Zero, IntSize(art.lamp.width, art.lamp.height), IntOffset((hook.x - lw * 0.48f).toInt(), (hook.y - lh * 0.06f).toInt()), IntSize(lw.toInt(), lh.toInt()))
            softLight(art.warmth, c.x, c.y, 0.52f * u, 0.62f * u, glow)
        }
    }

    /** Leaves in the wind and drops breaking on the path. Drawn with the fighters' ground. */
    fun air(scope: DrawScope, camX: Float, ppu: Float, time: Float, toScreenX: (Float) -> Float, toScreenY: (Float) -> Float) = with(scope) {
        val span = size.width / ppu + 3f
        for (s in 0 until 9) {
            val speed = 1.5f + 0.35f * (s % 4)
            val raw = s * 7.31f - time * speed + 0.5f * sin(time * 0.8f + s)
            val wx = raw - floor((raw - camX) / span + 0.5f) * span
            val wy = 0.5f + (s * 1.37f) % 3.6f + 0.35f * sin(time * 1.3f + s * 2.1f)
            val a = time * (2.2f + 0.4f * (s % 3)) + s
            val l = 0.055f * ppu
            val c = Offset(toScreenX(wx), toScreenY(wy))
            val dx = l * sin(a)
            val dy = l * 0.6f * sin(a * 1.3f + 1f)
            drawLine(if (s % 3 == 0) LEAF_DRY else LEAF, Offset(c.x - dx, c.y - dy), Offset(c.x + dx, c.y + dy), 0.045f * ppu, StrokeCap.Round)
        }
        // Puddles on the path: still water that shimmers and rings where the rain lands
        for (px in PUDDLES) {
            val x = toScreenX(px)
            if (x < -2f * ppu || x > size.width + 2f * ppu) continue
            val y = toScreenY(GameConstants.groundElevationAt(px)) + 0.10f * ppu
            val w = (1.5f + 0.5f * sin(px * 3.1f)) * ppu
            val shimmer = 0.5f + 0.5f * sin(time * 2.3f + px * 5f)
            drawOval(DROP.copy(alpha = 0.16f + 0.10f * shimmer), Offset(x - w / 2f, y - 0.07f * ppu), androidx.compose.ui.geometry.Size(w, 0.14f * ppu))
            drawLine(DROP.copy(alpha = 0.25f + 0.30f * shimmer), Offset(x - w * 0.32f, y), Offset(x + w * (0.05f + 0.25f * shimmer), y), 1.8f, StrokeCap.Round, blendMode = BlendMode.Plus)
            for (r in 0..1) {
                val t = (time * 0.9f + px * 0.37f + r * 0.5f) % 1f
                val rr = (0.08f + 0.30f * t) * ppu
                drawOval(DROP.copy(alpha = 0.35f * (1f - t)), Offset(x - rr, y - rr * 0.22f), androidx.compose.ui.geometry.Size(rr * 2f, rr * 0.44f), style = androidx.compose.ui.graphics.drawscope.Stroke(1.4f))
            }
        }
        for (s in 0 until 8) {
            val clock = time * 2.6f + s * 0.31f
            val turn = floor(clock)
            val t = clock - turn
            val pick = sin(turn * 12.9898f + s * 78.233f) * 43758.547f
            val wx = camX + ((pick - floor(pick)) - 0.5f) * (span - 3f)
            val x = toScreenX(wx)
            val y = toScreenY(GameConstants.groundElevationAt(wx)) + 0.06f * ppu
            val r = (0.03f + 0.09f * t) * ppu
            val up = 0.09f * ppu * t * (1.6f - t)
            val color = DROP.copy(alpha = 0.42f * (1f - t))
            drawLine(color, Offset(x - r * 0.4f, y - up * 0.3f), Offset(x - r, y - up), 1.6f)
            drawLine(color, Offset(x + r * 0.4f, y - up * 0.3f), Offset(x + r, y - up), 1.6f)
        }
    }

    /**
     * Faiscas ambientes subindo do chao (pedido de Johnny, 29/12/2026):
     * pontinhos luminosos ambar/ciano nascendo perto do chao, subindo
     * devagar com leve balanco e apagando no topo. Quantidade moderada
     * (26) e tudo por formula do relogio, sem estado nem alocacao por frame.
     */
    fun sparks(scope: DrawScope, camX: Float, ppu: Float, time: Float, toScreenX: (Float) -> Float, toScreenY: (Float) -> Float) = with(scope) {
        val span = size.width / ppu + 3f
        for (s in 0 until 26) {
            val ciclo = 2.6f + 0.37f * (s % 5)
            val t = ((time / ciclo) + s * 0.618f) % 1f
            val pick = sin(s * 12.9898f) * 43758.547f
            val base = camX + ((pick - floor(pick)) - 0.5f) * (span - 2f)
            val wx = base + 0.16f * sin(time * 1.6f + s * 2.3f) * t
            val wy = GameConstants.groundElevationAt(base) + 0.06f + 1.55f * t
            val x = toScreenX(wx)
            val y = toScreenY(wy)
            val alpha = (sin(t * 3.1416f) * 0.85f).coerceIn(0f, 1f)
            val cor = if (s % 3 == 0) SPARK_CYAN else SPARK_AMBER
            val r = (0.016f + 0.014f * (s % 3)) * ppu
            drawCircle(cor.copy(alpha = alpha * 0.28f), r * 2.6f, Offset(x, y), blendMode = BlendMode.Plus)
            drawCircle(cor.copy(alpha = alpha), r, Offset(x, y), blendMode = BlendMode.Plus)
        }
    }

    /** The checkpoint: an old stone lantern that wakes up with a blue flame when Kage goes by. */
    fun shrine(scope: DrawScope, art: SceneSheets, vfx: CombatSheets, x: Float, y: Float, ppu: Float, time: Float, on: Boolean, litAt: Float) = with(scope) {
        val h = 2.28f * ppu
        val w = h * art.shrine.width / art.shrine.height
        if (x < -3f * ppu || x > size.width + 3f * ppu) return@with
        val age = time - litAt
        val wake = if (!on) 0f else (age / 0.45f).coerceIn(0f, 1f)
        val glow = wake * (0.86f + 0.08f * sin(time * 6.3f) + 0.06f * sin(time * 13.1f))
        val fx = x
        val top = y + 0.07f * ppu - h * SHRINE_FOOT
        val fy = top + h * SHRINE_FLAME
        // Its shadow lies on the path, the way every body's does; the flame takes it away
        softLight(vfx.soft, x + 0.42f * ppu, y + 0.10f * ppu, 2.5f * ppu, 0.46f * ppu, 0.62f * (1f - 0.75f * wake), DARK, BlendMode.SrcOver)
        softLight(vfx.soft, x, y + 0.04f * ppu, 1.7f * ppu, 0.34f * ppu, 0.75f, DARK, BlendMode.SrcOver)
        // On the wall behind, only a breath of light
        if (wake > 0f) softLight(vfx.soft, x, fy, 3.6f * ppu, 3.0f * ppu, 0.26f * glow, BLUE)
        drawImage(art.shrine, IntOffset.Zero, IntSize(art.shrine.width, art.shrine.height), IntOffset((x - w * 0.5f).toInt(), top.toInt()), IntSize(w.toInt(), h.toInt()))
        if (wake <= 0f) return@with
        val step = (time * 13f).toInt()
        softLight(vfx.soft, fx, fy - 0.10f * ppu, 0.80f * ppu, 0.72f * ppu, 0.85f * glow, BLUE)
        flame(art.fire, fx, fy, 0.34f * ppu * (0.4f + 0.6f * wake), step, false, wake, BLUE_FIRE)
        // Cold light runs over the wet stones around the base
        softLight(vfx.soft, x, y + 0.16f * ppu, 4.2f * ppu, 0.62f * ppu, 0.42f * glow, BLUE)
        // The flame leaps out as it catches
        if (age < 0.9f) {
            val out = (age / 0.9f)
            val burst = (1f - out) * (1f - out)
            softLight(vfx.soft, x, fy, (3f + 5f * out) * ppu, (3f + 5f * out) * ppu, 0.8f * burst, BLUE)
            softLight(vfx.glint, x, fy - 0.1f * ppu, (1.2f + 1.6f * out) * ppu, (1.2f + 1.6f * out) * ppu, burst, BLUE)
            flame(art.fire, x, fy + 0.05f * ppu, (0.5f + 1.1f * sin(out * 3.1416f)) * ppu, step, true, burst, BLUE_FIRE)
        }
        for (s in 0 until 3) {
            val t = (time * (0.30f + 0.05f * s) + s * 0.41f) % 1f
            val ex = x + (0.16f * sin(s * 2.4f) + 0.16f * sin(time * 1.4f + s * 2f) * t) * ppu
            drawLine(BLUE_EMBER.copy(alpha = (1f - t) * 0.9f * wake), Offset(ex, fy - (0.5f + 1.1f * t) * ppu), Offset(ex, fy - (0.54f + 1.1f * t) * ppu), 0.026f * ppu, StrokeCap.Round, blendMode = BlendMode.Plus)
        }
    }

    /** Grass along the edge of the path, in front of the fighters, so their feet walk through it. */
    fun grass(scope: DrawScope, art: SceneSheets, camX: Float, ppu: Float, time: Float, toScreenX: (Float) -> Float, toScreenY: (Float) -> Float) = with(scope) {
        val half = size.width * 0.5f / ppu + 1f
        val cell = art.grass.width / TUFTS
        for (i in floor((camX - half) / TUFT_STEP).toInt()..floor((camX + half) / TUFT_STEP).toInt()) {
            val r = sin(i * 12.9898f) * 43758.547f
            val pick = r - floor(r)
            val wx = (i + 0.15f + 0.7f * pick) * TUFT_STEP
            if (wx < 0f || !GameConstants.grassAt(wx)) continue
            val w = (0.80f + 0.45f * pick) * ppu
            val h = w * art.grass.height / cell
            val x = toScreenX(wx)
            val y = toScreenY(GameConstants.groundElevationAt(wx)) + 0.13f * ppu
            withTransform({
                // The wind leans it from the root
                transform(Matrix().apply { this[1, 0] = 0.07f * sin(time * 1.3f + wx) + 0.03f * sin(time * 3.1f + wx * 2f); this[3, 0] = -this[1, 0] * y })
            }) {
                drawImage(art.grass, IntOffset((i.mod(TUFTS)) * cell, 0), IntSize(cell, art.grass.height), IntOffset((x - w * 0.5f).toInt(), (y - h).toInt()), IntSize(w.toInt(), h.toInt()))
            }
        }
    }

    /** The lost record: a scroll that floats over the path. */
    fun scroll(scope: DrawScope, art: SceneSheets, vfx: CombatSheets, x: Float, y: Float, ppu: Float, time: Float) = with(scope) {
        val cy = y - (0.85f + 0.06f * sin(time * 2f)) * ppu
        softLight(vfx.soft, x, cy, 2.1f * ppu, 2.1f * ppu, 0.40f + 0.10f * sin(time * 3f), AMBER)
        softLight(vfx.soft, x, y, 1.4f * ppu, 0.30f * ppu, 0.35f, AMBER)
        val w = 0.80f * ppu
        val h = w * art.scroll.height / art.scroll.width
        withTransform({ rotate(4f * sin(time * 1.3f), Offset(x, cy)) }) {
            drawImage(art.scroll, IntOffset.Zero, IntSize(art.scroll.width, art.scroll.height), IntOffset((x - w * 0.5f).toInt(), (cy - h * 0.5f).toInt()), IntSize(w.toInt(), h.toInt()))
        }
    }

    /** What closes the arena while the Guardian stands: a wall of violet fire. */
    fun barrier(scope: DrawScope, art: SceneSheets, vfx: CombatSheets, x: Float, y: Float, ppu: Float, time: Float) = with(scope) {
        if (x < -2f * ppu || x > size.width + 2f * ppu) return@with
        softLight(vfx.soft, x, y - 1.2f * ppu, 1.5f * ppu, 4.2f * ppu, 0.44f + 0.06f * sin(time * 5f), VIOLET)
        val step = (time * 14f).toInt()
        flame(art.fire, x + 0.20f * ppu, y + 0.10f * ppu, 1.9f * ppu, step + 9, true, 0.50f, VIOLET_FIRE)
        flame(art.fire, x, y + 0.12f * ppu, 2.9f * ppu, step, false, 0.62f, VIOLET_FIRE)
    }

    private const val FRAMES = 16
    private const val TUFTS = 4
    private const val TUFT_STEP = 0.95f
    private const val SHRINE_FLAME = 110f / 301f              // in the drawing: the bottom of the window
    private const val SHRINE_FOOT = 270f / 301f               // and where the stone meets the ground
    private val DARK = lightTint(Color.Black)
    private val EMBER = Color(0xFFFF9A3C)
    private val SPARK_AMBER = Color(0xFFFFC46B)
    private val SPARK_CYAN = Color(0xFF7FE8FF)
    private val BLUE_EMBER = Color(0xFF7FD8FF)
    private val LEAF = Color(0xB0202A26)
    private val LEAF_DRY = Color(0xB04A3A26)
    private val DROP = Color(0xFFB8D4F0)
    private val LAMP = ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(0.55f, 0f, 0f, 0f, 0f, 0f, 1.25f, 0f, 0f, 0f, 0f, 0f, 4.2f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)))
    private val BLUE = lightTint(Color(0xFF4FB4FF))
    private val AMBER = lightTint(Color(0xFFFFB45A))
    private val VIOLET = lightTint(Color(0xFF8A50E0))
    // The same fire with its colours turned round
    private val BLUE_FIRE = ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(0f, 0.25f, 0.9f, 0f, 0f, 0.15f, 0.85f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)))
    private val VIOLET_FIRE = ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(0.55f, 0.10f, 0.3f, 0f, 0f, 0.05f, 0.35f, 0.4f, 0f, 0f, 0.95f, 0.1f, 0f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)))
}
