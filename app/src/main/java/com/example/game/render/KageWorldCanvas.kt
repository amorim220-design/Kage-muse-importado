package com.example.game.render

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import com.example.game.assets.KageAssetStore
import com.example.game.engine.CombatFx
import com.example.game.engine.KageGameEngine
import com.example.game.engine.SwordCombatController
import com.example.game.model.*
import com.example.ui.theme.*
import kotlin.math.*

/**
 * High-performance 60 FPS Compose Canvas renderer for F01 — Aldeia sem Amanhecer.
 * Renders all 6 real parallax layers (L00-L05), real cut-out sprites (Kage, E01, E02, B01),
 * telegraphed attacks, lightning slash VFX, rain, and dynamic foreground transparency.
 */
@Composable
fun KageWorldCanvas(
    engine: KageGameEngine,
    assets: KageAssetStore,
    frameTick: Long,
    modifier: Modifier = Modifier
) {
    // Reading frameTick binds Compose Canvas redraws directly to our 60fps simulation loop
    val tick = frameTick
    Canvas(modifier = modifier.fillMaxSize()) {
        if (tick < 0L || size.width <= 1f || size.height <= 1f) return@Canvas

        val worldViewHeight = 7.6f
        val ppu = size.height / worldViewHeight
        val worldViewWidth = size.width / ppu
        engine.viewportWorldWidth = worldViewWidth

        val shakeX = if (engine.cameraShake > 0f) {
            sin(engine.worldTime * 75f) * engine.cameraShake * ppu * 0.35f
        } else 0f
        val shakeY = if (engine.cameraShake > 0f) {
            cos(engine.worldTime * 61f) * engine.cameraShake * ppu * 0.25f
        } else 0f
        val fx = engine.fx
        val kickX = shakeX - fx.kickX * ppu
        val kickY = shakeY + fx.kickY * ppu

        val camX = engine.cameraX
        val groundBaseY = size.height * 0.77f

        fun toScreenX(wx: Float): Float = size.width * 0.5f + (wx - camX) * ppu + kickX
        fun toScreenY(wy: Float): Float = groundBaseY - wy * ppu + kickY

        val brightnessFilter = if (engine.highBrightness) {
            ColorFilter.colorMatrix(
                ColorMatrix(
                    floatArrayOf(
                        1.24f, 0f, 0f, 0f, 18f,
                        0f, 1.24f, 0f, 0f, 20f,
                        0f, 0f, 1.24f, 0f, 24f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
        } else null

        // The big hits pull the camera in for an instant, around the fight
        val canvas = drawContext.canvas
        canvas.save()
        if (fx.punch > 0f) {
            drawContext.transform.scale(1f + fx.punch, 1f + fx.punch, Offset(toScreenX(engine.player.x), toScreenY(engine.player.y + 0.9f)))
        }

        // The storm lights the clouds, which leaves the far village dark against them, then the houses and the wet path
        val storm = SceneLife.skyLight(engine)
        val bright = engine.highBrightness
        // A picture added on top of itself is the same picture under more light: that is how the sky and the houses flare
        val flare = SceneLife.flare(storm)
        val shrine = shrineBlend(camX)
        // The shrine of the last zone covers the whole sky, so there is no point in painting what is behind it
        if (shrine < 1f) {
            // 1. L00 SKY (parallax 0.05), down to where the far village covers it
            fun sky(alpha: Float, blend: BlendMode) = drawTiledParallaxLayer(
                image = assets.l00Sky,
                camX = camX,
                parallax = GameConstants.PARALLAX_L00,
                ppu = ppu,
                tileWorldW = 24f,
                topY = 0f,
                drawHeight = size.height,
                alpha = alpha,
                colorFilter = brightnessFilter,
                keep = 0.56f,
                blend = blend
            )
            sky(1f, BlendMode.SrcOver)
            if (flare > 0.03f) sky((flare * 1.3f).coerceAtMost(1f), BlendMode.Plus)
            SceneLife.sky(this, assets.scene, engine, storm, shrine)

            // 2. L01 DISTANT MOUNTAINS (parallax 0.18), only the peaks over the far village
            drawTiledParallaxLayer(
                image = assets.l01Mountains,
                camX = camX,
                parallax = GameConstants.PARALLAX_L01,
                ppu = ppu,
                tileWorldW = 22f,
                topY = size.height * 0.4311f,
                drawHeight = size.height * 0.3544f,
                alpha = 0.96f,
                colorFilter = brightnessFilter,
                keep = 0.36f
            )

            // 3. L02 MIDGROUND VILLAGE & LANTERNS (parallax 0.35)
            drawTiledParallaxLayer(
                image = assets.l02Midground,
                camX = camX,
                parallax = GameConstants.PARALLAX_L02,
                ppu = ppu,
                tileWorldW = 19.5f,
                topY = -1f,
                drawHeight = size.height * 0.727f,
                alpha = 1f,
                colorFilter = brightnessFilter,
                mirrored = false
            )
        }

        // Zone-specific ambient lighting accents (Z02 warm forge glow, Z04 Cracked Bell Shrine backdrop)
        drawZoneAtmosphere(engine, assets, ::toScreenX, ppu, brightnessFilter)
        if (shrine >= 1f) SceneLife.sky(this, assets.scene, engine, storm, shrine)

        // The wet yard that joins the walkable ground to the doorsteps of the houses
        YardFloor.draw(this, assets.yard, camX, ppu, kickX, bright)

        // 4. L03 NEAR BACKGROUND RUINED HOUSES (parallax 0.65): the village ends where the bell shrine opens
        fun houses(alpha: Float, blend: BlendMode) = drawTiledParallaxLayer(
            image = assets.l03NearBg,
            camX = camX,
            parallax = GameConstants.PARALLAX_L03,
            ppu = ppu,
            tileWorldW = 17.5f,
            topY = -1f,
            drawHeight = size.height * 0.7525f,
            alpha = alpha,
            colorFilter = brightnessFilter,
            mirrored = false,
            endTile = VILLAGE_LAST_TILE,
            endImage = assets.l03End,
            blend = blend
        )
        houses(1f, BlendMode.SrcOver)
        if (flare > 0.03f) houses(flare, BlendMode.Plus)

        // Fires, lamps and low mist between the houses and the path
        SceneLife.yard(this, assets.scene, camX, ppu, kickX, engine.worldTime)

        // 5. L04 PLAYABLE GROUND TERRAIN (parallax 1.00) + deep sub-earth fill
        drawPlayableTerrainL04(
            terrain = assets.l04Terrain,
            camX = camX,
            ppu = ppu,
            groundBaseY = groundBaseY + kickY,
            shakeX = kickX,
            colorFilter = brightnessFilter,
            storm = storm
        )

        // World Props: R01 Registro Scroll, Z04 Checkpoint Shrine, Boss Arena Barriers
        drawWorldProps(engine, assets, ::toScreenX, ::toScreenY, ppu)
        SceneLife.air(this, camX, ppu, engine.worldTime, ::toScreenX, ::toScreenY)
        SceneLife.sparks(this, camX, ppu, engine.worldTime, ::toScreenX, ::toScreenY)

        drawFxFlashes(fx, assets.vfx, behind = true, ::toScreenX, ::toScreenY, ppu)

        Bodies.updateFight(engine)
        warnings.clear()
        // 6. ACTORS (Enemies, Boss B01, Kage) — real cut-out sprites with crisp legibility
        for (e in engine.enemies) {
            if (e.behavior == EnemyBehavior.DEAD && e.deathTimer > 3.5f) continue
            drawEnemy(e, engine, assets, ::toScreenX, ::toScreenY, ppu, engine.worldTime)
        }

        drawGhosts(fx, assets, ::toScreenX, ::toScreenY, ppu)
        drawKage(engine.player, engine, assets, ::toScreenX, ::toScreenY, ppu, engine.worldTime)

        SceneLife.grass(this, assets.scene, camX, ppu, engine.worldTime, ::toScreenX, ::toScreenY)

        // 7. PROJECTILES & COMBAT VFX
        warnings.draw(this, assets.vfx, ppu, engine.worldTime)
        drawProjectiles(engine.projectiles, assets.vfx, ::toScreenX, ::toScreenY, ppu, engine.worldTime)
        drawFxSwings(fx, assets.vfx, ::toScreenX, ::toScreenY, ppu)
        drawFxFlashes(fx, assets.vfx, behind = false, ::toScreenX, ::toScreenY, ppu)
        drawFxSparks(fx, ::toScreenX, ::toScreenY, ppu)
        drawVfxEvents(engine.vfxList, ::toScreenX, ::toScreenY, ppu)

        // 8. RAIN STREAKS (light atmospheric rain from F01 Aldeia sem Amanhecer)
        drawRainStreaks(engine.worldTime, camX)

        // 9. L05 FOREGROUND (parallax 1.12) with dynamic combat transparency (KAGE_01 Section 8)
        val fgAlpha = if (engine.isInCombat() || engine.bossArenaLocked) 0.24f else 0.62f
        drawTiledParallaxLayer(
            image = assets.l05Foreground,
            camX = camX,
            parallax = GameConstants.PARALLAX_L05,
            ppu = ppu,
            tileWorldW = 17.0f,
            topY = 0f,
            drawHeight = size.height * 1.03f,
            alpha = fgAlpha,
            colorFilter = brightnessFilter,
            parts = FOREGROUND_PARTS
        )
        canvas.restore()
    }
}

private fun DrawScope.drawTiledParallaxLayer(
    image: ImageBitmap,
    camX: Float,
    parallax: Float,
    ppu: Float,
    tileWorldW: Float,
    topY: Float,
    drawHeight: Float,
    alpha: Float,
    colorFilter: ColorFilter?,
    mirrored: Boolean = true, // false for the pictures whose right edge goes on at their left edge
    endTile: Int = Int.MAX_VALUE, // the layer stops after this tile,
    endImage: ImageBitmap = image, // which may have a picture of its own, narrower
    parts: List<IntRect>? = null, // only these blocks of the picture, for the ones with large empty areas
    blend: BlendMode = BlendMode.SrcOver,
    keep: Float = 1f // how much of the picture is painted, from the top; the rest is behind other layers
) {
    val tilePxW = tileWorldW * ppu
    val scrollPx = camX * parallax * ppu
    val firstTile = floor((scrollPx - size.width * 0.6f) / tilePxW).toInt() - 1
    val lastTile = ceil((scrollPx + size.width * 1.2f) / tilePxW).toInt() + 1

    val dstH = (drawHeight * keep).toInt().coerceAtLeast(1)
    // Solid layers overlap by 2px so no gap shows; on see-through ones the overlap itself would be a line
    val overlap = if (alpha < 1f) 0 else 2
    val dstY = topY.toInt()

    for (tileIdx in firstTile..lastTile) {
        val leftX = floor(tileIdx * tilePxW - scrollPx + size.width * 0.5f)
        val dstW = floor((tileIdx + 1) * tilePxW - scrollPx + size.width * 0.5f).toInt() - leftX.toInt() + overlap
        if (leftX + dstW < -40f || leftX > size.width + 40f) continue
        if (tileIdx > endTile) break
        val picture = if (tileIdx == endTile) endImage else image
        fun paint() {
            if (parts == null) {
                drawImage(
                    image = picture,
                    srcOffset = IntOffset.Zero,
                    srcSize = IntSize(picture.width, (picture.height * keep).toInt()),
                    dstOffset = IntOffset(leftX.toInt(), dstY),
                    dstSize = IntSize(dstW * picture.width / image.width, dstH),
                    alpha = alpha,
                    colorFilter = colorFilter,
                    blendMode = blend
                )
            } else for (r in parts) {
                val x0 = dstW * r.left / PART_COLS; val x1 = dstW * r.right / PART_COLS
                val y0 = dstH * r.top / PART_ROWS; val y1 = dstH * r.bottom / PART_ROWS
                val sx = picture.width / PART_COLS; val sy = picture.height / PART_ROWS
                drawImage(
                    image = picture,
                    srcOffset = IntOffset(r.left * sx, r.top * sy),
                    srcSize = IntSize(r.width * sx, r.height * sy),
                    dstOffset = IntOffset(leftX.toInt() + x0, dstY + y0),
                    dstSize = IntSize(x1 - x0, y1 - y0),
                    alpha = alpha,
                    colorFilter = colorFilter,
                    blendMode = blend
                )
            }
        }
        if (!mirrored || (tileIdx and 1) == 0) paint()
        else withTransform({
            scale(scaleX = -1f, scaleY = 1f, pivot = Offset(leftX + dstW * 0.5f, dstY + dstH * 0.5f))
        }) { paint() }
    }
}

private const val PART_COLS = 16
private const val PART_ROWS = 8

/** Where the foreground picture has something painted: its empty middle would cost the phone the same as the trees. */
private val FOREGROUND_PARTS = listOf(
    IntRect(0, 0, 6, 3), IntRect(9, 0, 16, 3),
    IntRect(0, 3, 4, 4), IntRect(12, 3, 16, 4),
    IntRect(0, 4, 2, 6), IntRect(13, 4, 16, 6),
    IntRect(0, 6, 3, 7), IntRect(12, 6, 16, 7),
    IntRect(0, 7, 5, 8), IntRect(9, 7, 16, 8)
)

private fun DrawScope.drawZoneAtmosphere(
    engine: KageGameEngine,
    assets: KageAssetStore,
    toScreenX: (Float) -> Float,
    ppu: Float,
    colorFilter: ColorFilter?
) {
    // Z02 Rua dos Ferreiros: warm copper forge glow behind the street
    val forgeCenter = toScreenX(34f)
    val forgeReach = size.height * 0.68f
    if (forgeCenter > -forgeReach && forgeCenter < size.width + forgeReach) { // only as far as the glow goes
        drawRect(
            topLeft = Offset(forgeCenter - forgeReach, 0f),
            size = Size(forgeReach * 2f, size.height),
            brush = Brush.radialGradient(
                colors = listOf(KageCopper.copy(alpha = 0.24f), KageAmber.copy(alpha = 0.08f), Color.Transparent),
                center = Offset(forgeCenter, size.height * 0.64f),
                radius = forgeReach
            )
        )
    }

    // Z04 Santuário do Sino: blend the iconic real Cracked Bronze Bell artwork (F01-Z04_A) into the arena backdrop!
    // The shrine stands far behind the end of the village and moves a little with the camera.
    val arenaBlend = shrineBlend(engine.cameraX)
    if (arenaBlend > 0.01f) {
        val bellArt = assets.zoneArt[3]
        val w = size.width * 1.30f
        val drift = ((SHRINE_X - engine.cameraX) * 0.12f * ppu).coerceIn(-size.width * 0.15f, size.width * 0.15f)
        drawImage(
            image = bellArt,
            srcOffset = IntOffset.Zero,
            srcSize = IntSize(bellArt.width, (bellArt.height * 0.66f).toInt()), // the yard covers the rest
            dstOffset = IntOffset((drift - size.width * 0.15f).toInt(), (-size.height * 0.06f).toInt()),
            dstSize = IntSize(w.toInt(), (size.height * 1.2f * 0.66f).toInt()),
            alpha = arenaBlend,
            colorFilter = colorFilter
        )
    }
}

private const val SHRINE_X = 85f
private const val VILLAGE_LAST_TILE = 2
private val warnings = EnemyWarnings()

private fun shrineBlend(camX: Float) = ((camX - 65f) / 8f).coerceIn(0f, 1f)

private fun DrawScope.drawPlayableTerrainL04(
    terrain: ImageBitmap,
    camX: Float,
    ppu: Float,
    groundBaseY: Float,
    shakeX: Float,
    colorFilter: ColorFilter?,
    storm: Float
) {
    // Deep muddy slate sub-layer below terrain so bottom of screen is solid even on tall screens
    drawRect(
        color = Color(0xFF1A1F2B),
        topLeft = Offset(0f, groundBaseY + ppu * 0.35f),
        size = Size(size.width, (size.height - groundBaseY).coerceAtLeast(0f))
    )

    val tileW = GameConstants.L04_TILE_WIDTH * ppu
    val tileH = 9.0f * ppu // Matches GameConstants.groundElevationAt scale factor!
    // Surface reference is normY = 0.465f -> aligns exactly with groundBaseY
    // Only the rows with earth in them: painting the empty ones would cost the phone the same
    val srcY = terrain.height * 3 / 8
    val srcH = terrain.height / 3
    val dstY = (groundBaseY - 0.465f * tileH + tileH * srcY / terrain.height).toInt()
    val dstW = ceil(tileW).toInt() + 2
    val dstH = ceil(tileH * srcH / terrain.height).toInt()

    val minWorldX = camX - (size.width / ppu) * 0.7f
    val maxWorldX = camX + (size.width / ppu) * 0.7f
    val startTile = floor(minWorldX / GameConstants.L04_TILE_WIDTH).toInt().coerceAtLeast(0)
    val endTile = ceil(maxWorldX / GameConstants.L04_TILE_WIDTH).toInt()

    for (tileIdx in startTile..endTile) {
        val worldLeft = tileIdx * GameConstants.L04_TILE_WIDTH
        val screenLeft = size.width * 0.5f + (worldLeft - camX) * ppu + shakeX
        val mirrored = (tileIdx and 1) != 0
        if (!mirrored) {
            drawImage(
                image = terrain,
                srcOffset = IntOffset(0, srcY),
                srcSize = IntSize(terrain.width, srcH),
                dstOffset = IntOffset(screenLeft.toInt(), dstY),
                dstSize = IntSize(dstW, dstH),
                colorFilter = colorFilter
            )
        } else {
            withTransform({
                scale(scaleX = -1f, scaleY = 1f, pivot = Offset(screenLeft + dstW * 0.5f, dstY + dstH * 0.5f))
            }) {
                drawImage(
                    image = terrain,
                    srcOffset = IntOffset(0, srcY),
                    srcSize = IntSize(terrain.width, srcH),
                    dstOffset = IntOffset(screenLeft.toInt(), dstY),
                    dstSize = IntSize(dstW, dstH),
                    colorFilter = colorFilter
                )
            }
        }
    }

    // Subtle moonlit wet-road sheen line along the walkable path for crisp contrast under characters
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(Color.Transparent, KageElectricCyan.copy(alpha = 0.08f + 0.16f * storm), Color.Transparent),
            startY = groundBaseY - ppu * 0.35f,
            endY = groundBaseY + ppu * 0.55f
        ),
        topLeft = Offset(0f, groundBaseY - ppu * 0.35f),
        size = Size(size.width, ppu * 0.9f)
    )
}

private fun DrawScope.drawWorldProps(
    engine: KageGameEngine,
    assets: KageAssetStore,
    toScreenX: (Float) -> Float,
    toScreenY: (Float) -> Float,
    ppu: Float
) {
    fun ground(x: Float) = toScreenY(GameConstants.groundElevationAt(x))
    val time = engine.worldTime
    if (!engine.r01Collected) {
        SceneLife.scroll(this, assets.scene, assets.vfx, toScreenX(GameConstants.R01_WORLD_X), ground(GameConstants.R01_WORLD_X), ppu, time)
    }
    SceneLife.shrine(this, assets.scene, assets.vfx, toScreenX(GameConstants.CHECKPOINT_X), ground(GameConstants.CHECKPOINT_X), ppu, time, engine.checkpointReached, engine.checkpointLitAt)
    if (engine.bossArenaLocked) {
        SceneLife.barrier(this, assets.scene, assets.vfx, toScreenX(GameConstants.BOSS_ARENA_MIN_X), ground(GameConstants.BOSS_ARENA_MIN_X), ppu, time)
        SceneLife.barrier(this, assets.scene, assets.vfx, toScreenX(GameConstants.BOSS_ARENA_MAX_X), ground(GameConstants.BOSS_ARENA_MAX_X), ppu, time)
    }
}

private fun DrawScope.drawKage(
    p: PlayerState,
    engine: KageGameEngine,
    assets: KageAssetStore,
    toScreenX: (Float) -> Float,
    toScreenY: (Float) -> Float,
    ppu: Float,
    worldTime: Float
) {
    val sx = toScreenX(p.x)
    val feetY = toScreenY(p.y)
    val groundY = toScreenY(GameConstants.groundElevationAt(p.x))

    // Where the feet touch: small and soft, along the slope. The body lays its own shadow besides
    val altitude = (p.y - GameConstants.groundElevationAt(p.x)).coerceAtLeast(0f)
    contactShadow(assets.vfx.soft, sx, groundY, p.x, ppu, 1.35f * (1f - altitude * 0.22f).coerceIn(0.35f, 1f), 0.46f * (1f - altitude * 0.30f).coerceIn(0.25f, 1f))

    // A breath of light behind Kage keeps the figure readable on a small screen
    softLight(assets.vfx.soft, sx, feetY - ppu * 0.95f, ppu * 2.9f, ppu * 2.9f, 0.10f + 0.06f * Bodies.fight, HALO_KAGE, BlendMode.SrcOver)

    val pose = kagePose
    if (!pose.setAttack(p.action, p.moveTime, assets)) {
        if (p.flipTimer > 0f) {
            // Turns over once in the air after bouncing off an enemy
            val t = 1f - p.flipTimer / SwordCombatController.FLIP_SEC
            pose.set(assets.kageAtk3.quadroProporcional(6), 48f + 312f * t * (2f - t), spin = true)
        } else pose.set(selectKageSprite(p, assets))
    }
    val body = Bodies.kage(engine)
    body.driveKage(p, pose, assets, engine.fx.bodyTime)

    val blinkAlpha = if (p.invulnTimer > 0f && p.action != KageAction.DASH && ((worldTime * 24f).toInt() % 2 == 0)) {
        0.55f
    } else 1f

    val tint = when {
        p.action == KageAction.PARRY_GUARD || p.action == KageAction.PARRY_DEFLECT ||
            p.action == KageAction.COUNTER_RIPOSTE || p.action == KageAction.DASH_STRIKE -> KageElectricCyan.copy(alpha = 0.28f)
        p.action == KageAction.PHANTOM_CUT && p.moveTime < GameConstants.PHANTOM_TRAVEL -> KageElectricCyan.copy(alpha = 0.80f)
        p.action == KageAction.THUNDER_THRUST || p.action == KageAction.THUNDER_FINISH -> KageElectricCyan.copy(alpha = 0.22f)
        p.action == KageAction.HEAVY_SLASH -> KageAmber.copy(alpha = 0.28f)
        p.action == KageAction.HURT -> KageDangerRed.copy(alpha = 0.42f)
        else -> Color.Transparent
    }

    // Heavy slash charge aura during windup
    if (p.action == KageAction.HEAVY_SLASH) {
        val progress = 1f - (p.actionTimer / 0.46f)
        if (p.moveTime < 0.12f) {
            val chargeR = ppu * (0.45f + progress * 1.8f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(KageAmber.copy(alpha = 0.55f), KageElectricCyan.copy(alpha = 0.25f), Color.Transparent),
                    center = Offset(sx, feetY - ppu * 1.15f),
                    radius = chargeR
                ),
                radius = chargeR,
                center = Offset(sx, feetY - ppu * 1.15f)
            )
        }
    }

    drawBody(body, engine, p.x, GameConstants.KAGE_HEIGHT, sx, feetY, groundY - feetY, ppu, blinkAlpha, if (tint.alpha == 0f) 0 else tint.toArgb(), KAGE_RIM, Bodies.fight)

    // Parry active window bright cyan guard arc
    if (p.action == KageAction.PARRY_GUARD) {
        val elapsed = GameConstants.PARRY_HOLD_MAX - p.actionTimer
        val isPerfectWindow = elapsed <= GameConstants.PARRY_WINDOW
        val guardColor = if (isPerfectWindow) KageElectricCyan else KageAmber
        val dir = if (p.facingRight) 1f else -1f
        drawArc(
            color = guardColor.copy(alpha = if (isPerfectWindow) 0.92f else 0.52f),
            startAngle = if (p.facingRight) -65f else 115f,
            sweepAngle = 130f,
            useCenter = false,
            topLeft = Offset(sx + dir * ppu * 0.15f - ppu * 0.65f, feetY - ppu * 1.55f),
            size = Size(ppu * 1.3f, ppu * 1.3f),
            style = Stroke(width = if (isPerfectWindow) 7f else 4f, cap = StrokeCap.Round)
        )
    }
}

private fun DrawScope.contactShadow(soft: ImageBitmap, sx: Float, groundY: Float, x: Float, ppu: Float, width: Float, alpha: Float) {
    val slope = (GameConstants.groundElevationAt(x - 0.45f) - GameConstants.groundElevationAt(x + 0.45f)) / 0.9f
    withTransform({ rotate(atan(slope) * 57.2958f, Offset(sx, groundY)) }) {
        softLight(soft, sx, groundY + 0.02f * ppu, width * ppu, 0.26f * ppu, alpha, CONTACT, BlendMode.SrcOver)
    }
}

private val kagePose = KagePose()
private val ghostPose = KagePose()

private fun DrawScope.drawKagePose(pose: KagePose, sx: Float, feetY: Float, ppu: Float, facingRight: Boolean, alpha: Float, tint: ColorFilter?) {
    // Canvas antigo 260x210 (personagem ~174px, pes a 8px do fundo) ou celula nova do V01
    // 512x432 (personagem ~296px, pivo nos pes em 227,418): mesmo tamanho e linha dos pes
    val sprite = pose.sprite
    val refinado = sprite.width == 640
    val novo = sprite.width >= 512
    val spriteWorldH = GameConstants.KAGE_HEIGHT * when {
        refinado -> 400f / 300f
        novo -> 432f / 296f
        else -> 210f / 174f
    }
    val drawH = (spriteWorldH * ppu).toInt()
    val drawW = (spriteWorldH * (sprite.width.toFloat() / sprite.height.toFloat()) * ppu).toInt()
    val dir = if (facingRight) 1f else -1f
    val cx = sx + dir * pose.shift * ppu
    val cy = feetY - pose.lift * ppu
    val pivoX = if (refinado || !novo) 0.5f else if (facingRight != pose.mirror) 227f / 512f else 1f - 227f / 512f
    val left = (cx - drawW * pivoX).toInt()
    val top = (cy - drawH * when { refinado -> 1f; novo -> 418f / 432f; else -> 202f / 210f }).toInt()
    val right = facingRight != pose.mirror
    if (pose.lean == 0f) {
        drawSpriteOriented(sprite, left, top, drawW, drawH, right, alpha, tint)
        return
    }
    withTransform({
        rotate(pose.lean * dir, Offset(cx, if (pose.spin) cy - ppu * 0.92f else cy))
    }) {
        drawSpriteOriented(sprite, left, top, drawW, drawH, right, alpha, tint)
    }
}

/** Fading electric copies left behind by the strongest cuts. */
private fun DrawScope.drawGhosts(fx: CombatFx, assets: KageAssetStore, toScreenX: (Float) -> Float, toScreenY: (Float) -> Float, ppu: Float) {
    for (g in fx.ghosts) {
        if (!ghostPose.setAttack(g.action, g.moveTime, assets)) ghostPose.set(if (g.action == KageAction.DASH) assets.kageDash[4.coerceAtMost(assets.kageDash.size - 1)] else assets.kageIdle[0])
        drawKagePose(ghostPose, toScreenX(g.x), toScreenY(g.y), ppu, g.right, 0.45f * (1f - g.age / g.duration), GHOST_TINT)
    }
}

private val GHOST_TINT = ColorFilter.tint(KageElectricCyan, BlendMode.SrcAtop)
private const val BOSS_HIT_TINT = 0x3DFFFFFF
private val KAGE_RIM = 0xFFA6CBEA.toInt()
private val ENEMY_RIM = 0xFFC9B49A.toInt()
private val CONTACT = lightTint(Color.Black)
private val WARN_RIM = 0xFFFF5A24.toInt()
private val HALO_KAGE = lightTint(KageElectricCyan)
private val HALO_VIOLET = lightTint(KageVoidViolet)
private val HALO_AMBER = lightTint(KageAmber)
private val HALO_WARN = lightTint(Color(0xFFFF6A2E))
private const val HIT_TINT = 0x55FFFFFF

private fun selectKageSprite(p: PlayerState, assets: KageAssetStore): ImageBitmap {
    return when (p.action) {
        // V01 novo: nunca a stance antiga (serrilhado branco) apos o golpe; idle novo sempre.
        KageAction.IDLE -> assets.kageIdle[((p.animTimer * 12f).toInt()) % assets.kageIdle.size]
        // V01 do video: folha de corrida de verdade a ~14fps em qualquer velocidade
        KageAction.RUN -> assets.kageRun[((p.animTimer * 24f).toInt()) % assets.kageRun.size]
        KageAction.JUMP_RISE -> if (p.vy > 7.0f) assets.kageJump[1] else assets.kageJump[2]
        KageAction.JUMP_APEX -> assets.kageJump[3]
        KageAction.JUMP_FALL -> assets.kageJump[4]
        KageAction.LAND -> assets.kageJump[5]
        KageAction.DASH -> {
            val progress = 1f - (p.actionTimer / GameConstants.DASH_DURATION)
            assets.kageDash[(progress * assets.kageDash.size).toInt().coerceIn(0, assets.kageDash.size - 1)]
        }
        KageAction.POWER_SLASH -> {
            val idx = ((1f - p.actionTimer / GameConstants.P01_DURATION) * assets.kageAtk3.size).toInt().coerceIn(0, assets.kageAtk3.size - 1)
            assets.kageAtk3[idx]
        }
        KageAction.PARRY_GUARD -> {
            val elapsed = GameConstants.PARRY_HOLD_MAX - p.actionTimer
            if (elapsed < 0.05f) assets.kageParry[0] else assets.kageParry[1]
        }
        KageAction.PARRY_DEFLECT -> assets.kageParry[2]
        KageAction.HEAL -> if (assets.kageFramesV01.heal.isNotEmpty())
            assets.kageFramesV01.heal[((p.animTimer * 8f).toInt()) % assets.kageFramesV01.heal.size]
            else assets.kageJump[0]
        KageAction.HURT -> if (assets.kageFramesV01.hurt.isNotEmpty())
            assets.kageFramesV01.hurt[((p.animTimer * 10f).toInt()) % assets.kageFramesV01.hurt.size]
            else assets.kageParry[0]
        KageAction.DEAD -> if (assets.kageFramesV01.dead.isNotEmpty())
            assets.kageFramesV01.dead[((p.animTimer * 6f).toInt()).coerceAtMost(assets.kageFramesV01.dead.size - 1)]
            else assets.kageJump[5]
        else -> assets.kageIdle[0]          // sword moves have their own poses
    }
}

private fun DrawScope.drawEnemy(
    e: EnemyEntity,
    engine: KageGameEngine,
    assets: KageAssetStore,
    toScreenX: (Float) -> Float,
    toScreenY: (Float) -> Float,
    ppu: Float,
    worldTime: Float
) {
    val sx = toScreenX(e.x)
    if (sx < -ppu * 4f || sx > size.width + ppu * 4f) return
    val feetY = toScreenY(e.y)

    val isBoss = e.type == EnemyType.B01_ASH_GUARDIAN
    val shadowW = if (isBoss) 2.9f else 1.15f
    val deadAlpha = if (e.behavior == EnemyBehavior.DEAD) (1f - e.deathTimer / 3.5f).coerceIn(0f, 1f) else 1f

    val groundY = toScreenY(GameConstants.groundElevationAt(e.x))
    contactShadow(assets.vfx.soft, sx, groundY, e.x, ppu, shadowW * 1.18f, 0.46f * deadAlpha * (1f - (groundY - feetY) / ppu * 0.30f).coerceIn(0.25f, 1f))

    // Subtle enemy silhouette backlight so dark enemies stand out cleanly from the village ruins
    val warning = e.behavior == EnemyBehavior.TELEGRAPH
    val halo = when {
        isBoss && e.behavior == EnemyBehavior.STAGGER -> HALO_AMBER
        warning -> HALO_WARN
        else -> HALO_VIOLET
    }
    val haloAlpha = when (halo) {
        HALO_AMBER -> 0.55f
        HALO_WARN -> 0.22f
        else -> if (isBoss && e.bossPhase == 2) 0.34f else 0.10f
    }
    val haloW = ppu * (if (isBoss) 4.2f else 2.4f)
    softLight(assets.vfx.soft, sx, feetY - ppu * (if (isBoss) 1.5f else 0.95f), haloW, haloW, haloAlpha * deadAlpha, halo, BlendMode.SrcOver)

    val body = Bodies.enemy(engine, e)
    body.driveEnemy(e, selectEnemySprite(e, assets), assets, engine.fx.bodyTime, if (isBoss) 3.45f else 2.15f)
    val tint = if (e.hitFlashTimer <= 0f) 0 else if (isBoss) BOSS_HIT_TINT else HIT_TINT
    val shake = if (e.flinch > 0f) sin(worldTime * 160f) * (e.flinch / 0.20f).coerceAtMost(1f) * ppu * (if (isBoss) 0.02f else 0.04f) else 0f
    // Getting ready to strike, the whole edge of the body turns red hot
    val rim = if (warning) WARN_RIM else ENEMY_RIM
    drawBody(body, engine, e.x, if (isBoss && assets.b01Anims != null) 4.2f else if (isBoss) 2.9f else GameConstants.KAGE_HEIGHT, sx + shake, feetY, groundY - feetY, ppu, deadAlpha, tint, rim, if (e.behavior == EnemyBehavior.DEAD) 0f else if (warning) 1.12f else Bodies.fight)
    warnings.note(e, sx + shake, feetY)

    // Floating compact HP bar for non-boss enemies when damaged
    if (!isBoss && e.behavior != EnemyBehavior.DEAD && e.hp < e.maxHp) {
        val barW = ppu * 1.15f
        val barH = 8f
        val barX = sx - barW * 0.5f
        val barY = feetY - ppu * 2.05f
        drawRect(color = KageGraphiteDeep.copy(alpha = 0.85f), topLeft = Offset(barX - 2f, barY - 2f), size = Size(barW + 4f, barH + 4f))
        drawRect(
            color = KageCopper,
            topLeft = Offset(barX, barY),
            size = Size(barW * (e.hp.toFloat() / e.maxHp).coerceIn(0f, 1f), barH)
        )
    }
}

/**
 * The drawing under each reaction. The springs in BodyMotion do the bending; this only picks the
 * drawing that starts closest, and steps back or gets up with the ones the enemy walks with.
 */
private fun selectEnemySprite(e: EnemyEntity, assets: KageAssetStore): ImageBitmap {
    val blow = e.type != EnemyType.B01_ASH_GUARDIAN && (e.behavior == EnemyBehavior.HURT || e.behavior == EnemyBehavior.STAGGER)
    val ash = e.type == EnemyType.E01_ASH_WANDERER
    if (blow) {
        val height = e.y - GameConstants.groundElevationAt(e.x)
        if (e.downTimer > 0f) return if (e.downTimer > 0.12f) (if (ash) assets.e01Dead else assets.e02Dead) else (if (ash) assets.e01Stagger else assets.e02Stagger)
        // Stumbles back a couple of steps after a strong push
        if (height < 0.1f && e.reactAge > 0.13f && abs(e.vx) > 0.9f) {
            val step = (e.reactAge * 9f).toInt() % 2
            return if (ash) assets.e01Walk[step] else if (step == 0) assets.e02Walk else assets.e02Stagger
        }
        return if (ash) when (e.react) {
            HitReact.HEAD_BACK -> assets.e01Walk[0]
            HitReact.CRUSHED -> assets.e01Stagger
            HitReact.DOUBLED -> assets.e01Hit
            HitReact.TWISTED -> assets.e01Walk[1]
            HitReact.ON_HANDS -> if (e.reactAge < 0.22f) assets.e01Dead else assets.e01Stagger
            HitReact.ARCHED -> assets.e01Idle
            HitReact.TUMBLING -> assets.e01Hit
        } else when (e.react) {
            HitReact.HEAD_BACK, HitReact.ARCHED -> assets.e02Hit
            HitReact.CRUSHED, HitReact.DOUBLED -> assets.e02Stagger
            HitReact.TWISTED -> assets.e02Walk
            HitReact.ON_HANDS -> if (e.reactAge < 0.22f) assets.e02Dead else assets.e02Stagger
            HitReact.TUMBLING -> assets.e02Hit
        }
    }
    // The last blow is taken like the others before the body goes down
    if (e.behavior == EnemyBehavior.DEAD && e.type != EnemyType.B01_ASH_GUARDIAN) {
        val flying = e.y > GameConstants.groundElevationAt(e.x) + 0.15f
        val kneels = e.react == HitReact.CRUSHED || e.react == HitReact.DOUBLED || e.react == HitReact.TWISTED
        return when {
            flying -> if (ash) assets.e01Hit else assets.e02Hit
            e.deathTimer < 0.16f && kneels -> if (ash) assets.e01Stagger else assets.e02Stagger
            ash -> assets.e01Dead
            else -> assets.e02Dead
        }
    }
    return when (e.type) {
        EnemyType.E01_ASH_WANDERER -> when (e.behavior) {
            EnemyBehavior.APPROACH, EnemyBehavior.RETREAT -> assets.e01Walk[((e.animTimer * 5f).toInt()) % 2]
            EnemyBehavior.TELEGRAPH -> assets.e01Windup
            EnemyBehavior.ATTACK -> assets.e01Attack
            else -> assets.e01Idle
        }
        EnemyType.E02_PAPER_WATCHER -> when (e.behavior) {
            EnemyBehavior.APPROACH, EnemyBehavior.RETREAT -> if (((e.animTimer * 4f).toInt()) % 2 == 0) assets.e02Walk else assets.e02Idle
            EnemyBehavior.TELEGRAPH -> assets.e02Aim
            EnemyBehavior.ATTACK -> assets.e02Shoot
            EnemyBehavior.RECOVER -> assets.e02Reload
            else -> assets.e02Idle
        }
        EnemyType.B01_ASH_GUARDIAN -> {
            val anims = assets.b01Anims
            if (anims == null) {
                // Fallback: poses antigas ate os atlas subirem
                if (e.behavior == EnemyBehavior.DEAD) return assets.b01Dead
                if (e.behavior == EnemyBehavior.STAGGER) return if (e.bossPhase == 2) assets.b01P2Stagger else assets.b01P1Stagger
                if (e.bossPhase == 2) {
                    when (e.behavior) {
                        EnemyBehavior.TELEGRAPH -> assets.b01P2Raise
                        EnemyBehavior.ATTACK -> assets.b01P2Slam
                        EnemyBehavior.APPROACH -> if (((e.animTimer * 3.5f).toInt()) % 2 == 0) assets.b01P2Walk else assets.b01P2Idle
                        else -> assets.b01P2Idle
                    }
                } else {
                    when (e.behavior) {
                        EnemyBehavior.APPROACH -> if (((e.animTimer * 3.5f).toInt()) % 2 == 0) assets.b01P1Walk else assets.b01P1Idle
                        EnemyBehavior.TELEGRAPH -> if (e.bossAttackKind == BossAttackKind.SWIPE) assets.b01P1Windup else assets.b01P1Raise
                        EnemyBehavior.ATTACK -> if (e.bossAttackKind == BossAttackKind.SWIPE) assets.b01P1Swipe else assets.b01P1Slam
                        EnemyBehavior.RECOVER -> assets.b01P1Stand
                        else -> assets.b01P1Idle
                    }
                }
            } else {
                // Folhas de Johnny: 12 quadros por acao; preparo = primeira
                // metade (telegrafo), golpe = segunda metade
                fun lista(nome: String) = anims.getValue(nome)
                fun ciclo(nome: String, fps: Float): ImageBitmap {
                    val l = lista(nome)
                    return l[((e.animTimer * fps).toInt() % l.size + l.size) % l.size]
                }
                fun golpe(nome: String): ImageBitmap {
                    val l = lista(nome)
                    val q = when (e.behavior) {
                        EnemyBehavior.TELEGRAPH ->
                            if (e.warnTime > 0f) (1f - e.stateTimer / e.warnTime).coerceIn(0f, 1f) * 0.5f else 0.5f
                        EnemyBehavior.ATTACK -> 0.5f + (1f - (e.stateTimer / 0.7f).coerceIn(0f, 1f)) * 0.5f
                        else -> 0f
                    }
                    return l[(q * l.size).toInt().coerceIn(0, l.size - 1)]
                }
                when {
                    e.behavior == EnemyBehavior.DEAD -> {
                        val l = lista("morte")
                        l[((e.deathTimer / 1.5f) * l.size).toInt().coerceIn(0, l.size - 1)]
                    }
                    e.bossTransformTimer > 0f -> {
                        val l = lista("transformacao")
                        l[(((1.5f - e.bossTransformTimer) / 1.5f) * l.size).toInt().coerceIn(0, l.size - 1)]
                    }
                    e.behavior == EnemyBehavior.STAGGER || e.behavior == EnemyBehavior.HURT ->
                        ciclo("apanhando", 8f)
                    e.behavior == EnemyBehavior.TELEGRAPH || e.behavior == EnemyBehavior.ATTACK ->
                        golpe(when (e.bossAttackKind) {
                            BossAttackKind.SLAM -> "soco"
                            BossAttackKind.SWIPE -> "varredura"
                            BossAttackKind.JUMP_SLAM -> "salto"
                            BossAttackKind.BELL -> "sino"
                            BossAttackKind.ROCK -> "pedra"
                            BossAttackKind.DOUBLE_SLAM -> "soco_duplo"
                            BossAttackKind.CHARGE -> "investida"
                            BossAttackKind.EMBER_RAIN, BossAttackKind.ASH_LINES -> "brasas"
                        })
                    e.behavior == EnemyBehavior.APPROACH -> ciclo("andar", 8f)
                    else -> ciclo("idle", 8f)
                }
            }
        }
    }
}

private fun DrawScope.drawSpriteOriented(
    image: ImageBitmap,
    left: Int,
    top: Int,
    width: Int,
    height: Int,
    facingRight: Boolean,
    alpha: Float,
    colorFilter: ColorFilter?
) {
    if (facingRight) {
        drawImage(
            image = image,
            srcOffset = IntOffset.Zero,
            srcSize = IntSize(image.width, image.height),
            dstOffset = IntOffset(left, top),
            dstSize = IntSize(width, height),
            alpha = alpha,
            colorFilter = colorFilter
        )
    } else {
        withTransform({
            scale(scaleX = -1f, scaleY = 1f, pivot = Offset(left + width * 0.5f, top + height * 0.5f))
        }) {
            drawImage(
                image = image,
                srcOffset = IntOffset.Zero,
                srcSize = IntSize(image.width, image.height),
                dstOffset = IntOffset(left, top),
                dstSize = IntSize(width, height),
                alpha = alpha,
                colorFilter = colorFilter
            )
        }
    }
}

private fun DrawScope.drawProjectiles(
    projectiles: List<ProjectileEntity>,
    sheets: CombatSheets,
    toScreenX: (Float) -> Float,
    toScreenY: (Float) -> Float,
    ppu: Float,
    worldTime: Float
) {
    for (proj in projectiles) {
        val sx = toScreenX(proj.x)
        val sy = toScreenY(proj.y)
        val dir = if (proj.vx >= 0f) 1f else -1f

        when (proj.kind) {
            ProjectileKind.E02_ARROW -> {
                // The shaft in front and a tail of burning paper behind it
                val w = ppu * 2.55f
                val h = w * sheets.arrow.height / sheets.arrow.width
                softLight(sheets.soft, sx, sy, ppu * 1.5f, ppu * 0.8f, 0.45f, HALO_WARN)
                withTransform({ if (dir < 0f) scale(-1f, 1f, Offset(sx, sy)) }) {
                    drawImage(
                        sheets.arrow, IntOffset.Zero, IntSize(sheets.arrow.width, sheets.arrow.height),
                        IntOffset((sx + ppu * 0.42f - w).toInt(), (sy - h * 0.5f + ppu * 0.012f * sin(worldTime * 60f)).toInt()), IntSize(w.toInt(), h.toInt())
                    )
                }
            }
            ProjectileKind.KAGE_LIGHTNING_WAVE -> {
                // P01 Corte Relâmpago: a crescent of light with lightning running through it
                drawLightningWave(sheets, sx, sy, dir, ppu, worldTime)
            }
            ProjectileKind.B01_SHOCKWAVE -> {
                // Low wave of broken, burning earth: jump over it
                val fw = sheets.emberWave.width / 4
                val step = (worldTime * 14f).toInt() % 4
                val h = ppu * 1.15f
                val w = h * fw / sheets.emberWave.height
                val base = toScreenY(GameConstants.groundElevationAt(proj.x)) + ppu * 0.10f
                softLight(sheets.soft, sx, base - ppu * 0.2f, ppu * 3.0f, ppu * 1.3f, 0.45f, HALO_WARN)
                withTransform({ if (dir < 0f) scale(-1f, 1f, Offset(sx, base)) }) {
                    drawImage(
                        sheets.emberWave, IntOffset(step * fw, 0), IntSize(fw, sheets.emberWave.height),
                        IntOffset((sx - w * 0.62f).toInt(), (base - h * 0.93f).toInt()), IntSize(w.toInt(), h.toInt()),
                        alpha = (proj.life / 0.18f).coerceIn(0f, 1f)
                    )
                }
            }
            ProjectileKind.B01_ROCK -> {
                // Bloco de pedra arremessado, girando no arco
                val r = ppu * 0.42f
                softLight(sheets.soft, sx, sy, ppu * 1.6f, ppu * 1.6f, 0.30f, HALO_WARN)
                drawCircle(Color(0xFF4A4238), r, Offset(sx, sy))
                drawCircle(Color(0xFF6B5D4A), r * 0.72f, Offset(sx - r * 0.18f, sy - r * 0.22f))
                drawCircle(Color(0xFFFF9A3C).copy(alpha = 0.55f), r * 0.30f, Offset(sx + r * 0.25f, sy + r * 0.30f), blendMode = BlendMode.Plus)
            }
            ProjectileKind.B01_ASH_PILLAR -> {
                val elapsed = proj.maxLife - proj.life
                val groundY = toScreenY(proj.y)
                if (elapsed < proj.warn) {
                    // The ground cracks open and glows brighter until it bursts
                    val q = (elapsed / proj.warn).coerceIn(0f, 1f)
                    val beat = 0.80f + 0.20f * sin(worldTime * (16f + 14f * q))
                    val w = ppu * (1.5f + 0.7f * q)
                    softLight(sheets.emberCrack, sx, groundY + ppu * 0.04f, w, w * 0.30f, (0.45f + 0.55f * q) * beat)
                    softLight(sheets.soft, sx, groundY, ppu * 2.2f, ppu * (0.5f + 0.9f * q), (0.30f + 0.50f * q) * beat, HALO_WARN)
                    for (s in 0 until 5) {
                        val t = (worldTime * (1.1f + 0.13f * s) + s * 0.27f) % 1f
                        val ex = sx + (s - 2) * ppu * 0.24f
                        drawLine(EMBER_RISE.copy(alpha = q * (1f - t)), Offset(ex, groundY - ppu * 0.9f * t), Offset(ex, groundY - ppu * (0.9f * t + 0.09f)), ppu * 0.035f, StrokeCap.Round, blendMode = BlendMode.Plus)
                    }
                } else {
                    val q = ((elapsed - proj.warn) / (proj.maxLife - proj.warn)).coerceIn(0f, 0.999f)
                    val fw = sheets.ashColumn.width / 6
                    val h = ppu * 3.3f
                    val w = h * fw / sheets.ashColumn.height
                    softLight(sheets.soft, sx, groundY - ppu * 0.8f, ppu * 3.4f, ppu * 3.6f, 0.55f * (1f - q), HALO_WARN)
                    drawImage(
                        sheets.ashColumn, IntOffset((q * 6f).toInt() * fw, 0), IntSize(fw, sheets.ashColumn.height),
                        IntOffset((sx - w * 0.5f).toInt(), (groundY - h * 0.98f).toInt()), IntSize(w.toInt(), h.toInt())
                    )
                }
            }
        }
    }
}

private val EMBER_RISE = Color(0xFFFF9A3C)

private val numberPaint = android.graphics.Paint().apply {
    textAlign = android.graphics.Paint.Align.CENTER
    isFakeBoldText = true
    isAntiAlias = true
    setShadowLayer(6f, 0f, 2f, android.graphics.Color.BLACK)
}

private fun DrawScope.drawVfxEvents(
    vfxList: List<VfxEvent>,
    toScreenX: (Float) -> Float,
    toScreenY: (Float) -> Float,
    ppu: Float
) {
    for (v in vfxList) {
        val t = (v.age / v.duration).coerceIn(0f, 1f)
        val alpha = (1f - t).coerceIn(0f, 1f)
        val sx = toScreenX(v.x)
        val sy = toScreenY(v.y)
        val baseColor = Color(v.colorArgb)

        when (v.kind) {
            VfxKind.PARRY_RING, VfxKind.SHOCK_RING, VfxKind.HEAL_PULSE -> {
                val maxR = ppu * (if (v.kind == VfxKind.SHOCK_RING) 2.2f else 1.45f)
                val curR = maxR * (0.25f + 0.75f * t)
                drawCircle(
                    color = baseColor.copy(alpha = alpha * 0.9f),
                    radius = curR,
                    center = Offset(sx, sy),
                    style = Stroke(width = (9f * alpha).coerceAtLeast(2f))
                )
            }
            VfxKind.DASH_AFTERIMAGE -> {
                drawOval(
                    color = KageElectricCyan.copy(alpha = alpha * 0.42f),
                    topLeft = Offset(sx - ppu * 0.5f, sy - ppu * 1.4f),
                    size = Size(ppu * 1.0f, ppu * 1.35f)
                )
            }
            VfxKind.HIT_BLOOM, VfxKind.ELECTRIC_SPARK -> {
                val r = ppu * (0.35f + 0.55f * t)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color.White.copy(alpha = alpha), baseColor.copy(alpha = alpha * 0.7f), Color.Transparent),
                        center = Offset(sx, sy),
                        radius = r
                    ),
                    radius = r,
                    center = Offset(sx, sy)
                )
            }
            VfxKind.FLOAT_TEXT -> {
                // Rendered crisply via Canvas native paint for zero-allocation combat damage numbers
                drawContext.canvas.nativeCanvas.apply {
                    val paint = numberPaint.apply {
                        color = android.graphics.Color.argb(
                            (alpha * 255).toInt(),
                            (baseColor.red * 255).toInt(),
                            (baseColor.green * 255).toInt(),
                            (baseColor.blue * 255).toInt()
                        )
                        textSize = ppu * 0.34f
                    }
                    drawText(v.text, sx, sy, paint)
                }
            }
        }
    }
}

private fun DrawScope.drawRainStreaks(worldTime: Float, camX: Float) {
    val dropCount = 34
    val rainColor = KageElectricCyan.copy(alpha = 0.14f)
    for (i in 0 until dropCount) {
        val seed = i * 73.137f
        val xFrac = ((seed * 0.013f - camX * 0.06f - worldTime * 0.18f) % 1f + 1f) % 1f
        val yFrac = ((seed * 0.029f + worldTime * (1.25f + (i % 4) * 0.15f)) % 1f + 1f) % 1f
        val sx = xFrac * size.width
        val sy = yFrac * size.height
        val len = 18f + (i % 3) * 10f
        drawLine(
            color = rainColor,
            start = Offset(sx, sy),
            end = Offset(sx - len * 0.24f, sy + len),
            strokeWidth = 1.6f
        )
    }
}
