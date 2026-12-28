package com.example

import com.example.game.engine.KageGameEngine
import com.example.game.engine.Storm
import com.example.game.model.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class KageEngineTest {

    @Test
    fun kageRunJumpDashAndComboFollowKage03Specs() {
        val engine = KageGameEngine()
        engine.resetStage(ZoneId.Z01, keepTitle = false)

        // 1. Run right for 0.5s -> should approach 7.5 u/s
        engine.input.moveRight = true
        repeat(30) { engine.stepFrame(1f / 60f) }
        assertTrue("Expected Kage to move right", engine.player.x > 4.5f)
        assertEquals(GameConstants.RUN_SPEED, engine.player.vx, 0.25f)
        engine.input.moveRight = false

        // 2. Jump -> reaches peak near 2.1 units above ground
        val baseGround = GameConstants.groundElevationAt(engine.player.x)
        engine.input.jumpPressed = true
        var maxDeltaY = 0f
        repeat(45) {
            engine.stepFrame(1f / 60f)
            val dy = engine.player.y - baseGround
            if (dy > maxDeltaY) maxDeltaY = dy
        }
        assertTrue("Expected jump peak ~2.1u, got $maxDeltaY", maxDeltaY in 1.7f..2.5f)

        // 3. Dash -> covers ~3.4u in 0.20s with i-frames
        val preDashX = engine.player.x
        engine.input.dashPressed = true
        engine.stepFrame(1f / 60f)
        assertEquals(KageAction.DASH, engine.player.action)
        assertTrue("Expected dash i-frames", engine.player.invulnTimer > 0f)
        repeat(12) { engine.stepFrame(1f / 60f) }
        val dashed = engine.player.x - preDashX
        assertTrue("Expected dash ~3.4u, got $dashed", dashed in 2.6f..4.0f)
    }

    @Test
    fun kageThreeHitComboAndPerfectParryWorkAgainstE01() {
        val engine = KageGameEngine()
        engine.resetStage(ZoneId.Z01, keepTitle = false)

        val e01 = engine.enemies.first { it.type == EnemyType.E01_ASH_WANDERER }
        engine.player.x = e01.x - 1.3f
        engine.player.facingRight = true

        // Perfect parry within 0.14s window restores +10 energy and staggers attacker
        val energyBefore = engine.player.energy
        engine.input.parryPressed = true
        engine.stepFrame(1f / 60f)
        val parried = engine.applyDamageToPlayer(GameConstants.E01_DAMAGE, e01, -1f, parryable = true)
        assertTrue("Expected perfect parry", parried)
        assertEquals(GameConstants.KAGE_MAX_HP, engine.player.hp)
        assertEquals(energyBefore + GameConstants.PARRY_ENERGY_GAIN, engine.player.energy, 0.1f)
        assertEquals(EnemyBehavior.STAGGER, e01.behavior)

        // Clear hitstop & parry deflect then land the first cut of the chain
        repeat(45) { engine.stepFrame(1f / 60f) }          // past the counter window
        engine.player.x = e01.x - 1.2f
        val hpStart = e01.hp
        engine.input.attackPressed = true
        repeat(20) { engine.stepFrame(1f / 60f) }
        assertEquals(hpStart - 10, e01.hp)
    }

    @Test
    fun bossB01TransitionsToPhase2AtHalfHp() {
        val engine = KageGameEngine()
        engine.resetStage(ZoneId.Z04, keepTitle = false)
        // Walk into boss arena trigger
        engine.player.x = GameConstants.BOSS_ARENA_TRIGGER_X + 0.5f
        engine.stepFrame(1f / 60f)
        assertTrue("Expected Boss B01 arena locked", engine.bossArenaLocked)

        val boss = engine.enemies.first { it.type == EnemyType.B01_ASH_GUARDIAN }
        assertEquals(1, boss.bossPhase)
        engine.damageEnemy(boss, boss.maxHp / 2 + 5, 1f, isHeavy = true)
        engine.stepFrame(1f / 60f)
        assertEquals(2, boss.bossPhase)
    }

    @Test
    fun l04TerrainSeamIsContinuousAcrossTiles() {
        val left = GameConstants.groundElevationAt(GameConstants.L04_TILE_WIDTH - 0.01f)
        val right = GameConstants.groundElevationAt(GameConstants.L04_TILE_WIDTH + 0.01f)
        assertTrue("Expected smooth mirrored L04 seam, diff=${abs(left - right)}", abs(left - right) < 0.05f)
    }

    @Test
    fun expandedSwordMovesWorkCleanly() {
        val engine = KageGameEngine()
        engine.resetStage(ZoneId.Z02, keepTitle = false)
        val enemy = engine.enemies.first { it.zone == ZoneId.Z02 && it.type == EnemyType.E01_ASH_WANDERER }

        // 1. Heavy Slash deals 25 dmg and staggers enemy
        engine.player.x = enemy.x - 1.5f
        engine.player.facingRight = true
        val startHp = enemy.hp
        engine.input.heavyPressed = true
        repeat(35) { engine.stepFrame(1f / 60f) }
        assertEquals(startHp - SwordMoves.of(KageAction.HEAVY_SLASH)!!.damage.sum(), enemy.hp)

        // 2. Dash-Strike cancels Dash into piercing thrust (14 dmg)
        val enemy2 = engine.enemies.first { it.zone == ZoneId.Z02 && it.id != enemy.id }
        engine.player.x = enemy2.x - 2.0f
        engine.player.dashCooldown = 0f
        engine.input.dashPressed = true
        engine.stepFrame(1f / 60f)
        assertEquals(KageAction.DASH, engine.player.action)
        engine.input.attackPressed = true
        engine.stepFrame(1f / 60f)
        assertEquals(KageAction.DASH_STRIKE, engine.player.action)

        // 3. Launcher (Attack 1 -> Heavy) lifts both Kage and enemy into the air, then Air Combo & Plunge!
        engine.resetStage(ZoneId.Z02, keepTitle = false)
        val target = engine.enemies.first { it.zone == ZoneId.Z02 }
        engine.player.x = target.x - 1.3f
        engine.player.facingRight = true
        engine.input.attackPressed = true
        repeat(12) { engine.stepFrame(1f / 60f) } // Late in Attack 1
        engine.input.heavyPressed = true
        engine.stepFrame(1f / 60f)
        assertEquals(KageAction.LAUNCHER, engine.player.action)
        assertFalse("Kage should lift off ground on Launcher", engine.player.onGround)

        // Advance slightly so Launcher connects and launches enemy upward
        repeat(10) { engine.stepFrame(1f / 60f) }
        assertTrue("Enemy should be launched upward", target.vy > 0f || target.y > GameConstants.groundElevationAt(target.x) + 0.2f)

        // Chain into Air Attack 1 then Plunge Slash
        repeat(8) { engine.stepFrame(1f / 60f) }
        engine.input.attackPressed = true
        engine.stepFrame(1f / 60f)
        assertEquals(KageAction.AIR_ATTACK_1, engine.player.action)

        engine.input.heavyPressed = true
        repeat(6) { engine.stepFrame(1f / 60f) }          // comes out as soon as the air cut lands
        assertEquals(KageAction.PLUNGE_FALL, engine.player.action)

        // 4. Perfect Parry -> Counter-Riposte (24 dmg)
        engine.resetStage(ZoneId.Z01, keepTitle = false)
        val e01 = engine.enemies.first { it.type == EnemyType.E01_ASH_WANDERER }
        engine.player.x = e01.x - 1.3f
        engine.player.facingRight = true
        engine.input.parryPressed = true
        engine.stepFrame(1f / 60f)
        assertTrue(engine.applyDamageToPlayer(GameConstants.E01_DAMAGE, e01, -1f, parryable = true))
        // Wait out brief hitstop, then press Attack for Counter-Riposte
        repeat(8) { engine.stepFrame(1f / 60f) }
        engine.input.attackPressed = true
        engine.stepFrame(1f / 60f)
        assertEquals(KageAction.COUNTER_RIPOSTE, engine.player.action)
    }

    // ---- Frantic combat ------------------------------------------------------------

    private val frame = 1f / 60f

    /** An engine with only still enemies in front of Kage, on flat ground of Z01. */
    private fun arena(targets: Int = 1, hp: Int = 5000): KageGameEngine {
        val engine = KageGameEngine()
        engine.resetStage(ZoneId.Z01, keepTitle = false)
        val base = engine.enemies.first { it.type == EnemyType.E01_ASH_WANDERER }
        engine.enemies.removeAll { it.type != EnemyType.B01_ASH_GUARDIAN }
        engine.player.x = 12f
        engine.player.y = GameConstants.groundElevationAt(12f)
        repeat(targets) { k ->
            val x = 13.8f + k * 0.8f
            engine.enemies.add(base.copy(id = 900 + k, x = x, y = GameConstants.groundElevationAt(x), hp = hp, maxHp = hp, attackCooldown = 99f, behavior = EnemyBehavior.IDLE))
        }
        return engine
    }

    /** Taps in order, one every [gap] frames, and lists the moves that came out. */
    private fun play(engine: KageGameEngine, taps: String, gap: Int = 9, tail: Int = 40): List<KageAction> {
        val seen = mutableListOf<KageAction>()
        fun step() {
            engine.stepFrame(frame)
            val a = engine.player.action
            if (seen.lastOrNull() != a) seen.add(a)
        }
        for (c in taps) {
            when (c) {
                'L' -> engine.input.attackPressed = true
                'H' -> engine.input.heavyPressed = true
                'D' -> engine.input.dashPressed = true
                'J' -> engine.input.jumpPressed = true
            }
            repeat(gap) { step() }
        }
        repeat(tail) { step() }
        return seen
    }

    @Test
    fun runJumpAndDashKeepTheirSpeeds() {
        assertEquals(7.5f, GameConstants.RUN_SPEED, 0f)
        val engine = arena(targets = 0)
        engine.input.moveRight = true
        repeat(8) { engine.stepFrame(frame) }
        assertEquals("Full speed after 0.12 s", 7.5f, engine.player.vx, 0.3f)
        assertEquals(KageAction.RUN, engine.player.action)
    }

    @Test
    fun lightTapsFlowThroughTheWholeChainAndStartOver() {
        val seen = play(arena(), "LLLLLLLLLLLLLLLLLL", gap = 7)
        val chain = listOf(KageAction.ATTACK_1, KageAction.ATTACK_2, KageAction.ATTACK_3, KageAction.ATTACK_4, KageAction.ATTACK_5, KageAction.ATTACK_1, KageAction.ATTACK_2)
        assertEquals(chain, seen.filter { it != KageAction.IDLE }.take(chain.size))
        assertFalse("No idle frame between cuts", KageAction.IDLE in seen.dropWhile { it == KageAction.IDLE }.take(chain.size))
    }

    @Test
    fun tapsDuringAHitFreezeAreKeptInOrder() {
        val engine = arena()
        engine.input.attackPressed = true
        engine.stepFrame(frame)
        engine.freeze(0.10f)
        engine.input.attackPressed = true
        engine.stepFrame(frame)
        engine.input.heavyPressed = true
        engine.stepFrame(frame)
        val seen = play(engine, "", tail = 40)
        assertTrue("Second cut came out: $seen", KageAction.ATTACK_2 in seen)
        assertTrue("Then the launcher: $seen", seen.indexOf(KageAction.LAUNCHER) > seen.indexOf(KageAction.ATTACK_2))
    }

    @Test
    fun heavyBranchesOutOfEveryPointOfTheChain() {
        assertTrue(KageAction.LAUNCHER in play(arena(), "LH"))
        assertTrue(KageAction.LAUNCHER in play(arena(), "LLH"))
        assertTrue(KageAction.THUNDER_THRUST in play(arena(), "LLLH", gap = 11))
        assertTrue(KageAction.THUNDER_FINISH in play(arena(), "LLLLH", gap = 14))
        val heavies = play(arena(), "HHH", gap = 16)
        assertTrue("$heavies", heavies.containsAll(listOf(KageAction.HEAVY_SLASH, KageAction.HEAVY_2, KageAction.HEAVY_3)))
        assertTrue(KageAction.PHANTOM_CUT in play(arena(), "DH", gap = 4))
        assertTrue(KageAction.DASH_STRIKE in play(arena(), "DL", gap = 4))
    }

    @Test
    fun everySwordMoveLeadsSomewhereAndHandsOverBeforeItEnds() {
        for (action in KageAction.entries) {
            val move = SwordMoves.of(action) ?: continue
            assertEquals(action.name, move.hits.size, move.damage.size)
            assertTrue(action.name, move.next < move.end && move.hits.last() < move.end)
            assertTrue("$action has no way on", move.nextLight != null || move.nextHeavy != null)
        }
    }

    @Test
    fun launcherAirChainAndHammerKeepTheEnemyUpThenBringItDown() {
        val engine = arena()
        val seen = play(engine, "LHLLLL", gap = 11, tail = 5)
        assertTrue("$seen", seen.containsAll(listOf(KageAction.LAUNCHER, KageAction.AIR_ATTACK_1, KageAction.AIR_ATTACK_2, KageAction.AIR_ATTACK_3, KageAction.AIR_ATTACK_4)))
        assertTrue("Long combo, got ${engine.player.comboCount}", engine.player.comboCount >= 8)
        val e = engine.enemies.first { it.id == 900 }
        repeat(150) { engine.stepFrame(frame) }
        assertEquals("Back on the ground", GameConstants.groundElevationAt(e.x), e.y, 0.05f)
    }

    @Test
    fun nobodyIsJuggledForever() {
        val engine = arena()
        val e = engine.enemies.first { it.id == 900 }
        var aloft = 0
        var longest = 0
        play(engine, "LH", gap = 9, tail = 0)
        repeat(1200) { i ->
            if (i % 7 == 0) engine.input.attackPressed = true
            engine.stepFrame(frame)
            val height = e.y - GameConstants.groundElevationAt(e.x)
            assertTrue("Out of reach: $height", height < 3.2f)
            aloft = if (height > 0.05f) aloft + 1 else 0
            longest = maxOf(longest, aloft)
        }
        assertTrue("Stayed up for ${longest / 60f} s", longest < 60 * 8)
    }

    @Test
    fun dashCancelsACutAndTheComboGoesOn() {
        val engine = arena()
        play(engine, "LL", gap = 9, tail = 0)
        val before = engine.player.comboCount
        assertTrue(before >= 2)
        val seen = play(engine, "DL", gap = 5, tail = 20)
        assertTrue("$seen", KageAction.DASH in seen && KageAction.DASH_STRIKE in seen)
        assertTrue(engine.player.comboCount > before)
    }

    @Test
    fun attackTurnsToTheEnemyBehindWhenNobodyIsAhead() {
        val engine = arena()
        engine.enemies.first { it.id == 900 }.x = 10.2f
        engine.player.facingRight = true
        play(engine, "L", gap = 6, tail = 0)
        assertFalse(engine.player.facingRight)
        assertTrue(engine.player.comboCount >= 1)
    }

    @Test
    fun victoryWaitsForTheLastCutToBeSeen() {
        val engine = KageGameEngine()
        engine.resetStage(ZoneId.Z04, keepTitle = false)
        val boss = engine.enemies.first { it.type == EnemyType.B01_ASH_GUARDIAN }
        engine.damageEnemy(boss, boss.hp, 1f, isHeavy = true)
        engine.stepFrame(frame)
        assertEquals(ScreenMode.PLAYING, engine.screenMode)
        repeat(110) { engine.stepFrame(frame) }
        assertEquals(ScreenMode.VICTORY, engine.screenMode)
    }

    // ---- Up, down and staying in the air ---------------------------------------------

    /** Plays only from the air: bounces off whoever is below, cuts whoever is level, jumps on when out of reach. */
    private fun stayAirborne(engine: KageGameEngine, frames: Int): Pair<Int, Set<Int>> {
        val p = engine.player
        engine.input.jumpPressed = true
        repeat(8) { engine.stepFrame(frame) }
        var aloft = 0
        val touched = mutableSetOf<Int>()
        for (i in 0 until frames) {
            val alive = engine.enemies.filter { it.behavior != EnemyBehavior.DEAD && it.type != EnemyType.B01_ASH_GUARDIAN }
            val goal = alive.filter { it.id !in touched }.ifEmpty { alive }.minByOrNull { abs(it.x - p.x) }
            engine.input.moveRight = goal != null && goal.x - p.x > 0.4f
            engine.input.moveLeft = goal != null && goal.x - p.x < -0.4f
            if (goal != null && i % 5 == 0) {
                val near = abs(goal.x - p.x) < 1.3f
                if (near && p.y - goal.y > 0.9f && p.vy < 3f) engine.input.slashDownPressed = true
                else if (p.vy < 0f && p.airJumps > 0) engine.input.jumpPressed = true
            }
            val before = alive.associate { it.id to it.hp }
            engine.stepFrame(frame)
            alive.filter { it.hp < before.getValue(it.id) }.forEach { touched.add(it.id) }
            if (p.onGround) break
            aloft++
        }
        return aloft to touched
    }

    @Test
    fun kageCanGoFromEnemyToEnemyWithoutLanding() {
        val engine = arena(targets = 4)
        engine.enemies.filter { it.id >= 900 }.forEachIndexed { k, e -> e.x = 13.5f + k * 2.6f; e.y = GameConstants.groundElevationAt(e.x) }
        engine.player.facingRight = true
        val (aloft, touched) = stayAirborne(engine, 900)
        assertTrue("Reached ${touched.size} enemies in ${aloft / 60f} s", touched.size >= 3 && aloft > 90)
    }

    @Test
    fun oneEnemyCannotKeepKageInTheAirForever() {
        val engine = arena(targets = 1, hp = 100000)
        engine.enemies.first { it.id == 900 }.x = 12.6f
        val (aloft, _) = stayAirborne(engine, 3600)
        assertTrue("Stayed up ${aloft / 60f} s", aloft in 60..(60 * 12))
    }

    @Test
    fun cutDownBouncesAndGivesTheAirJumpOnlyAfterAHit() {
        val engine = arena(targets = 0)
        engine.input.jumpPressed = true
        repeat(20) { engine.stepFrame(frame) }
        engine.input.jumpPressed = true
        val vy = engine.player.vy
        engine.stepFrame(frame)
        assertTrue("No free double jump", engine.player.vy < vy)

        val fight = arena()
        val e = fight.enemies.first { it.id == 900 }
        fight.player.x = e.x - 0.3f
        fight.player.y = e.y + 2.2f
        fight.player.onGround = false
        fight.input.slashDownPressed = true
        var bounced = false
        repeat(16) { fight.stepFrame(frame); if (fight.player.vy > 6f) bounced = true }
        assertTrue("Bounced", bounced)
        assertEquals(1, fight.player.airJumps)
    }

    @Test
    fun slidingAfterTheTapTurnsTheSameCut() {
        val engine = arena()
        engine.input.attackPressed = true
        engine.stepFrame(frame)
        assertEquals(KageAction.ATTACK_1, engine.player.action)
        engine.input.slashUpPressed = true
        engine.stepFrame(frame)
        assertEquals(KageAction.LAUNCHER, engine.player.action)
    }

    // ---- The stick and the reactions ------------------------------------------------

    @Test
    fun stickWalksWhenTiltedALittleAndRunsFromTheMiddleOn() {
        fun speedAt(tilt: Float): Float {
            val engine = arena(targets = 0)
            engine.input.stickX = tilt
            repeat(30) { engine.stepFrame(frame) }
            return engine.player.vx
        }
        assertEquals("Dead zone", 0f, speedAt(0.10f), 0.01f)
        assertTrue("Walks", speedAt(0.30f) in 2.0f..5.0f)
        assertEquals("Runs", GameConstants.RUN_SPEED, speedAt(0.55f), 0.01f)
        assertEquals("Runs left", -GameConstants.RUN_SPEED, speedAt(-1f), 0.01f)
    }

    @Test
    fun stickAimsTheCutAndNeverJumps() {
        val engine = arena()
        engine.input.stickY = 1f
        repeat(30) { engine.stepFrame(frame) }
        assertTrue("Up alone does nothing", engine.player.onGround)
        assertEquals(KageAction.IDLE, engine.player.action)
        engine.input.attackPressed = true
        engine.stepFrame(frame)
        assertEquals(KageAction.LAUNCHER, engine.player.action)
    }

    @Test
    fun enemiesNeverTakeTwoBlowsInARowTheSameWay() {
        val engine = arena()
        val e = engine.enemies.first { it.id == 900 }
        val seen = mutableListOf<HitReact>()
        var serial = 0
        repeat(400) { i ->
            if (i % 7 == 0) if (i % 35 == 28) engine.input.heavyPressed = true else engine.input.attackPressed = true
            engine.stepFrame(frame)
            if (e.reactSerial != serial) {
                assertEquals("One blow at a time", serial + 1, e.reactSerial)
                serial = e.reactSerial
                seen.add(e.react)
            }
        }
        assertTrue("${seen.size} blows", seen.size > 20)
        assertTrue("Repeated: $seen", seen.zipWithNext().none { (a, b) -> a == b })
        assertTrue("Varied: ${seen.toSet()}", seen.toSet().size >= 5)
    }

    @Test
    fun buttonsKeepApartAndInsideOnEveryPhone() {
        // width and height in dp, already without the camera notch
        for ((w, h) in listOf(568f to 320f, 640f to 360f, 700f to 360f, 780f to 360f, 860f to 393f, 914f to 411f, 960f to 540f)) for (stick in listOf(true, false)) {
            val areaW = w - 32f
            val areaH = h - 24f
            val k = ActionButton.scaleFor(areaH)
            class Spot(val name: String, val x: Float, val y: Float, val size: Float, val touch: Float)
            val spots = ActionButton.entries.map { Spot(it.name, if (it.left) it.fromSide * k else areaW - it.fromSide * k, it.fromBottom(stick) * k, it.size * k, it.touch * k) }.toMutableList()
            if (!stick) {
                val t = ActionButton.ARROW_TOUCH * k
                spots.add(Spot("LEFT", t / 2f, t / 2f, ActionButton.ARROW * k, t))
                spots.add(Spot("RIGHT", t * 1.5f, t / 2f, ActionButton.ARROW * k, t))
            }
            for ((i, s) in spots.withIndex()) {
                val r = s.touch / 2f
                assertTrue("${s.name} off the side at ${w}x$h", s.x - r > -12f && s.x + r < areaW + 12f)
                assertTrue("${s.name} off the bottom at ${w}x$h", s.y - r > -12f)
                assertTrue("${s.name} under the top bar at ${w}x$h", s.y + r < areaH - 48f)
                assertTrue("${s.name} takes only ${s.touch} dp of finger", s.touch >= 44f)
                assertTrue("${s.name} is drawn bigger than it answers", s.touch >= s.size + 8f * k)
                for (o in spots.drop(i + 1)) {
                    val gap = kotlin.math.hypot(s.x - o.x, s.y - o.y) - r - o.touch / 2f
                    assertTrue("${s.name} and ${o.name} are $gap apart at ${w}x$h stick=$stick", gap >= -0.5f)
                }
            }
            // The middle of the screen belongs to the fight
            for (s in spots) assertTrue("${s.name} in the middle at ${w}x$h", s.x + s.size / 2f < areaW * 0.36f || s.x - s.size / 2f > areaW * 0.66f)
            if (stick) for (b in ActionButton.entries) if (b.left) assertTrue("$b inside the stick", b.fromBottom(true) - b.touch / 2f > ActionButton.stickTop)
        }
    }

    @Test
    fun harderModesOnlyChangeTheEnemies() {
        val bases = listOf(GameConstants.E01_TELEGRAPH, GameConstants.E02_TELEGRAPH, 0.78f, 0.60f)
        for (b in bases) {
            assertEquals(b, Difficulty.NORMAL.warningOf(b), 0f)
            for (m in Difficulty.entries) assertTrue("$m warns only ${m.warningOf(b)} s", m.warningOf(b) >= 0.30f)
            assertTrue(Difficulty.HARD.warningOf(b) < b && Difficulty.NIGHTMARE.warningOf(b) < Difficulty.HARD.warningOf(b))
        }
        assertEquals(17, Difficulty.NORMAL.damage(17))
        assertEquals(11, Difficulty.EASY.damage(20))
        assertEquals(34, Difficulty.HARD.damage(20))
        assertEquals(48, Difficulty.NIGHTMARE.damage(20))
        // Life and aggression move a lot too, so the mode is felt in the first fight
        assertTrue(Difficulty.EASY.lifeOf(100) < 70 && Difficulty.HARD.lifeOf(100) > 140 && Difficulty.NIGHTMARE.lifeOf(100) > 180)
        assertTrue(Difficulty.EASY.aggro(10f) < 10f && Difficulty.HARD.aggro(10f) > 12f && Difficulty.NIGHTMARE.aggro(10f) > Difficulty.HARD.aggro(10f))
        assertTrue(Difficulty.EASY.attackersAtOnce == 1 && Difficulty.HARD.attackersAtOnce == 3)
        assertTrue(Difficulty.EASY.pause(1f) > 1.5f && Difficulty.NIGHTMARE.pause(1f) < 0.35f)
        // The left cluster hugs the corner: nothing of it reaches past 160 dp from the edge
        for (b in ActionButton.entries) if (b.left) assertTrue("$b too far from the corner", 4f + b.fromSide + b.size / 2f <= 160f)
        // Changing it in the middle keeps the wounds the enemies already have
        val engine = KageGameEngine()
        val e = engine.enemies.first()
        e.hp = e.maxHp / 2
        engine.chooseDifficulty(Difficulty.NIGHTMARE)
        assertEquals(0.5f, e.hp / e.maxHp.toFloat(), 0.03f)
        engine.chooseDifficulty(Difficulty.NORMAL)
        assertEquals(0.5f, e.hp / e.maxHp.toFloat(), 0.03f)
    }

    @Test
    fun guardingAnArrowAndFinishingTheGuardianWithTheWaveDoNotBreakTheList() {
        val engine = arena()
        val p = engine.player
        p.action = KageAction.PARRY_GUARD
        p.actionTimer = GameConstants.PARRY_HOLD_MAX
        for (k in 0..1) engine.projectiles.add(ProjectileEntity(900 + k, ProjectileKind.E02_ARROW, p.x + 0.3f + k * 0.2f, p.y + 0.9f, -9f, 10, fromPlayer = false, life = 2f, maxLife = 2f))
        repeat(4) { engine.stepFrame(frame) }
        assertTrue("No arrow went back", engine.projectiles.any { it.fromPlayer })

        val last = KageGameEngine()
        last.resetStage(ZoneId.Z04, keepTitle = false)
        val boss = last.enemies.first { it.type == EnemyType.B01_ASH_GUARDIAN }
        boss.hp = 1
        for (k in 0..2) last.projectiles.add(ProjectileEntity(900 + k, ProjectileKind.KAGE_LIGHTNING_WAVE, boss.x - 0.2f * k, boss.y + 1f, 4f, 50, fromPlayer = true, life = 2f, maxLife = 2f))
        last.projectiles.add(ProjectileEntity(950, ProjectileKind.B01_SHOCKWAVE, boss.x + 3f, boss.y, 4f, 10, fromPlayer = false, life = 2f, maxLife = 2f))
        repeat(5) { last.stepFrame(frame) }
        assertTrue(boss.hp <= 0)
    }

    @Test
    fun stormNeverFlashesQuickly() {
        var last = -99f
        for (n in 0 until 400) {
            val s = Storm.strike(n)
            assertTrue("Strikes ${s.at - last}s apart", s.at - last >= 4.9f)
            last = s.at
        }
        // One swell each: the light goes up once and then only down
        for (n in 0 until 40) {
            val s = Storm.strike(n)
            var before = 0f
            var falling = false
            for (i in 0..200) {
                val v = Storm.light(s, s.at + i * 0.01f)
                if (v < before - 1e-5f) falling = true
                if (falling) assertTrue("Lit up again", v <= before + 1e-5f)
                before = v
            }
        }
    }

    @Test
    fun enemyWarningsKeepTheirTime() {
        val engine = arena()
        val e = engine.enemies.first { it.id == 900 }
        e.attackCooldown = 0f
        e.behavior = EnemyBehavior.APPROACH
        var warned = 0
        var flared = false
        repeat(240) {
            engine.stepFrame(frame)
            engine.fx.drainCues { cue -> if (cue == "aviso" && warned > 0) flared = true }
            if (e.behavior == EnemyBehavior.TELEGRAPH) warned++
            if (e.behavior == EnemyBehavior.ATTACK && warned > 0) {
                assertEquals(GameConstants.E01_TELEGRAPH, warned * frame, 0.03f)
                assertTrue("The weapon flares before the blow", flared)
                return
            }
        }
        assertTrue("It never attacked", false)
    }
}
