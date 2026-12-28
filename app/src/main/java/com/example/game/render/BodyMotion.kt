package com.example.game.render

import androidx.compose.ui.graphics.ImageBitmap
import java.util.IdentityHashMap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Where the body runs inside one drawing: the middle and half width of six slices, feet to head.
 * Measured ahead of time by ferramentas/mede_poses.py.
 */
class BodyShape(val width: Int, val height: Int, val foot: Float, val top: Float, val center: FloatArray, val half: FloatArray, val pivotX: Float = width / 2f)

class BodyShapes(private val byImage: IdentityHashMap<ImageBitmap, BodyShape>) {
    /** Forma medida fora do medidas.txt (sprites novos do V01, celula 512x432). */
    fun register(image: ImageBitmap, shape: BodyShape) { byImage[image] = shape }

    fun of(image: ImageBitmap): BodyShape = byImage.getOrPut(image) {
        // A drawing that was not measured still draws, just without the bridge from the one before
        BodyShape(image.width, image.height, image.height - 8f, 8f, FloatArray(BANDS) { image.width / 2f }, FloatArray(BANDS) { image.width / 5f })
    }

    companion object {
        const val BANDS = 6

        fun read(text: String, images: Map<String, ImageBitmap>): BodyShapes {
            val map = IdentityHashMap<ImageBitmap, BodyShape>()
            for (line in text.lineSequence()) {
                val p = line.split(' ')
                if (p.size != 5 + 2 * BANDS) continue
                val image = images[p[0]] ?: continue
                map[image] = BodyShape(
                    p[1].toInt(), p[2].toInt(), p[3].toFloat(), p[4].toFloat(),
                    FloatArray(BANDS) { p[5 + it].toFloat() }, FloatArray(BANDS) { p[5 + BANDS + it].toFloat() }
                )
            }
            return BodyShapes(map)
        }
    }
}

/**
 * Keeps one fighter flowing from drawing to drawing. When the drawing changes, the new one starts
 * bent into the shape of the old one and springs into its own, so head, chest, hips and feet travel
 * instead of jumping. Blows and landings push the same springs, which overshoot a little and settle.
 *
 * All lengths are in world units, x positive to the right. It only shapes the picture: positions,
 * hits and timing belong to the engine.
 */
class BodyMotion {
    var sprite: ImageBitmap? = null
        private set
    /** The drawing just left, fading out over the new one so frames melt instead of snapping. */
    var prevSprite: ImageBitmap? = null
        private set
    var prevFade = 0f
        private set
    private var shape: BodyShape? = null
    private var right = true
    private var unit = 0.01f

    private val off = FloatArray(BodyShapes.BANDS)
    private val offV = FloatArray(BodyShapes.BANDS)
    private val wid = FloatArray(BodyShapes.BANDS)
    private val widV = FloatArray(BodyShapes.BANDS)
    private var tall = 0f
    private var tallV = 0f

    var bend = 0f              // how far the head is pushed
    var bendV = 0f
    var bendGoal = 0f
    var stretch = 0f
    var stretchV = 0f
    var stretchGoal = 0f
    var turn = 0f              // degrees, clockwise positive
    var turnV = 0f
    var turnGoal = 0f
    private var poseTurn = 0f
    private var shiftX = 0f
    private var shiftXV = 0f
    private var liftY = 0f
    private var liftYV = 0f
    private var lastShift = 0f
    private var lastLift = 0f
    private var cloth = 0f
    private var clothV = 0f
    private var phase = 0f

    /** What the fighter was doing last frame, for whoever drives this body. */
    var tag: Any? = null
    var owner: Any? = null
    var pivot = 0f             // height it turns around: 0 the feet, about 0.9 the waist
    var spin = 0f              // free turning in the air, degrees per second
    var wasAloft = false
    var serial = 0
    var count = 0
    var clock = -1f

    fun reset() {
        sprite = null
        shape = null
        off.fill(0f); offV.fill(0f); wid.fill(0f); widV.fill(0f)
        tall = 0f; tallV = 0f; bend = 0f; bendV = 0f; bendGoal = 0f; stretch = 0f; stretchV = 0f; stretchGoal = 0f
        prevSprite = null; prevFade = 0f
        turn = 0f; turnV = 0f; turnGoal = 0f; shiftX = 0f; shiftXV = 0f; liftY = 0f; liftYV = 0f; lastShift = 0f; lastLift = 0f
        tag = null; owner = null; pivot = 0f; spin = 0f; wasAloft = false; serial = 0; count = 0; clock = -1f
    }

    /**
     * @param unit   world units per pixel of the drawing
     * @param bridge false swaps the drawing as it is (the frames of the run, which are already a cycle)
     */
    fun show(image: ImageBitmap, shape: BodyShape, right: Boolean, unit: Float, lean: Float = 0f, shift: Float = 0f, lift: Float = 0f, bridge: Boolean = true, spinning: Boolean = false) {
        val old = this.shape
        val dir = if (right) 1f else -1f
        if (old != null && bridge && (image !== sprite || right != this.right)) {
            val was = if (this.right) 1f else -1f
            for (i in 0 until BodyShapes.BANDS) {
                val before = (old.center[i] - old.pivotX) * this.unit * was + off[i]
                val now = (shape.center[i] - shape.pivotX) * unit * dir
                off[i] = (before - now).coerceIn(-0.60f, 0.60f)
                val w = old.half[i] * this.unit * (1f + wid[i]) / (shape.half[i] * unit)
                // Turning around passes through the narrow side view
                wid[i] = (if (right != this.right) w * 0.45f else w).coerceIn(0.45f, 1.7f) - 1f
            }
            val h = (old.foot - old.top) * this.unit * (1f + tall) / ((shape.foot - shape.top) * unit)
            tall = h.coerceIn(0.55f, 1.5f) - 1f
        }
        // The lean, the reach and the hop of the pose arrive the same way
        val aim = lean * dir
        if (old != null && !spinning) {
            var jump = (poseTurn - aim) % 360f
            if (jump > 180f) jump -= 360f
            if (jump < -180f) jump += 360f
            if (abs(jump) > 1.5f) turn += jump
            shiftX += lastShift - shift * dir
            liftY += lastLift - lift
        }
        if (sprite != null && image !== sprite) {
            prevSprite = sprite
            prevFade = 1f
        }
        poseTurn = aim
        lastShift = shift * dir
        lastLift = lift
        sprite = image
        this.shape = shape
        this.right = right
        this.unit = unit
    }

    /** Pushes a part of the body: 0 feet, 1 head. */
    fun push(at: Float, speed: Float) {
        for (i in 0 until BodyShapes.BANDS) {
            val d = 1f - abs(i / (BodyShapes.BANDS - 1f) - at) * 2.4f
            if (d > 0f) offV[i] += speed * d
        }
    }

    /**
     * @param pace   how fast a drawing settles into its shape, in rad/s
     * @param speedX of the fighter, drags cloth and hair behind it
     */
    fun step(dt: Float, pace: Float, speedX: Float, bendPace: Float = 24f, bendDamp: Float = 0.42f) {
        if (dt <= 0f) return
        val n = 4
        val h = dt / n
        repeat(n) {
            for (i in 0 until BodyShapes.BANDS) {
                // The head arrives after the hips, and the feet first of all
                val w = pace * (1.12f - 0.30f * i / (BodyShapes.BANDS - 1))
                offV[i] += (-off[i] * w * w - offV[i] * 1.5f * w) * h
                off[i] += offV[i] * h
                widV[i] += (-wid[i] * w * w - widV[i] * 1.7f * w) * h
                wid[i] += widV[i] * h
            }
            tallV += (-tall * pace * pace - tallV * 1.6f * pace) * h
            tall += tallV * h
            shiftXV += (-shiftX * pace * pace - shiftXV * 1.7f * pace) * h
            shiftX += shiftXV * h
            liftYV += (-liftY * pace * pace - liftYV * 1.8f * pace) * h
            liftY += liftYV * h
            bendV += ((bendGoal - bend) * bendPace * bendPace - bendV * 2f * bendDamp * bendPace) * h
            bend += bendV * h
            stretchV += ((stretchGoal - stretch) * 520f - stretchV * 22f) * h
            stretch += stretchV * h
            turnV += ((turnGoal - turn) * 420f - turnV * 30f) * h
            turn += turnV * h
            val drag = (-speedX * 0.022f).coerceIn(-0.20f, 0.20f)
            clothV += ((drag - cloth) * 180f - clothV * 11f) * h
            cloth += clothV * h
        }
        if (prevFade > 0f) {
            prevFade = (prevFade - dt / 0.085f).coerceAtLeast(0f)
            if (prevFade == 0f) prevSprite = null
        }
        bend = bend.coerceIn(-0.85f, 0.85f)
        stretch = stretch.coerceIn(-0.30f, 0.30f)
        phase += dt * 7f
    }

    /** The whole turn to draw with, pose and reaction together. */
    val angle: Float get() = turn + poseTurn

    /**
     * Fills [out] with the corners of a [COLS] by [ROWS] grid over the drawing, in pixels, feet at (0, 0) and y down.
     */
    fun mesh(out: FloatArray, ppu: Float) {
        val s = shape ?: return
        val dir = if (right) 1f else -1f
        val body = s.foot - s.top
        val lengthen = (1f + tall) * (1f + stretch)
        val narrow = 1f / sqrt((1f + stretch).coerceAtLeast(0.4f))
        var k = 0
        for (row in 0..ROWS) {
            val py = s.height * row / ROWS.toFloat()
            val up = (s.foot - py) / body                         // 0 feet, 1 top of the head
            val f = (up * BodyShapes.BANDS - 0.5f).coerceIn(0f, BodyShapes.BANDS - 1f)
            val i = f.toInt().coerceAtMost(BodyShapes.BANDS - 2)
            val t = f - i
            fun mix(a: FloatArray) = a[i] + (a[i + 1] - a[i]) * t
            val c = (mix(s.center) - s.pivotX) * unit
            val half = mix(s.half) * unit
            val o = mix(off)
            val w = ((1f + mix(wid)) * narrow).coerceIn(0.35f, 2.0f)
            val hh = up.coerceIn(0f, 1.3f)
            val curve = hh * hh * (3f - 1.4f * hh) / 1.6f
            val sway = (hh - 0.12f).coerceIn(0f, 0.2f) * 5f
            var y = (s.foot - py) * unit * lengthen
            y -= abs(bend) * abs(bend) * curve * 0.30f
            for (col in 0..COLS) {
                val px = s.width * col / COLS.toFloat()
                val d = (px - s.pivotX) * unit - c
                // Only the body gets wider or narrower; sword and bow keep their length
                val e = if (d > half) half * w + (d - half) else if (d < -half) -half * w + (d + half) else d * w
                val behind = ((-d - half * 0.7f) / 0.35f).coerceIn(0f, 1f) * sway
                val x = (c + e) * dir + o + bend * curve + shiftX + lastShift + cloth * behind
                val flap = 0.022f * behind * sin(phase + d * 5f)
                out[k++] = x * ppu
                out[k++] = -(y + liftY + lastLift + flap) * ppu
            }
        }
    }

    companion object {
        const val COLS = 8
        const val ROWS = 12
        const val FLOATS = (COLS + 1) * (ROWS + 1) * 2
        const val DEG = (PI / 180.0).toFloat()
    }
}
