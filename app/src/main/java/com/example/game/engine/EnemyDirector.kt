package com.example.game.engine

import com.example.game.model.*
import kotlin.math.abs
import kotlin.math.sign

/**
 * Manages F01 enemy encounters, combat director limits (no off-screen cheap shots,
 * staggered simultaneous attacks), E01/E02 behaviors, and Boss B01 two-phase state machine.
 */
object EnemyDirector {

    fun createF01Encounters(mode: Difficulty = Difficulty.NORMAL): MutableList<EnemyEntity> {
        var nextId = 100
        fun spawn(type: EnemyType, zone: ZoneId, x: Float): EnemyEntity {
            val hp = mode.lifeOf(baseLife(type))
            return EnemyEntity(
                id = nextId++,
                type = type,
                zone = zone,
                x = x,
                y = GameConstants.groundElevationAt(x),
                facingRight = false,
                hp = hp,
                maxHp = hp
            )
        }

        return mutableListOf(
            // Z01 — Sepultura: lone Ash Wanderer to practice 3-hit combo, parry & dash
            spawn(EnemyType.E01_ASH_WANDERER, ZoneId.Z01, 15.5f),

            // Z02 — Rua dos Ferreiros: 2 E01, then 1 E01 + 1 E02
            spawn(EnemyType.E01_ASH_WANDERER, ZoneId.Z02, 27.5f),
            spawn(EnemyType.E01_ASH_WANDERER, ZoneId.Z02, 31.0f),
            spawn(EnemyType.E01_ASH_WANDERER, ZoneId.Z02, 39.0f),
            spawn(EnemyType.E02_PAPER_WATCHER, ZoneId.Z02, 43.2f),

            // Z03 — Moinho das Águas: 2 E02 + 1 E01 guarding the bridge & Registro R01
            spawn(EnemyType.E02_PAPER_WATCHER, ZoneId.Z03, 54.0f),
            spawn(EnemyType.E01_ASH_WANDERER, ZoneId.Z03, 60.5f),
            spawn(EnemyType.E02_PAPER_WATCHER, ZoneId.Z03, 66.0f),

            // Z04 — Santuário do Sino: Boss B01 Guardião de Cinzas
            spawn(EnemyType.B01_ASH_GUARDIAN, ZoneId.Z04, 89.5f)
        )
    }

    fun baseLife(type: EnemyType): Int = when (type) {
        EnemyType.E01_ASH_WANDERER -> GameConstants.E01_MAX_HP
        EnemyType.E02_PAPER_WATCHER -> GameConstants.E02_MAX_HP
        EnemyType.B01_ASH_GUARDIAN -> GameConstants.B01_MAX_HP
    }

    fun updateEnemies(
        dt: Float,
        engine: KageGameEngine,
        cameraHalfSpan: Float
    ) {
        val player = engine.player
        val enemies = engine.enemies

        // Combat director: count currently telegraphing/attacking regular enemies
        var activeAttackers = enemies.count {
            it.type != EnemyType.B01_ASH_GUARDIAN &&
                (it.behavior == EnemyBehavior.TELEGRAPH || it.behavior == EnemyBehavior.ATTACK)
        }

        for (e in enemies) {
            e.animTimer += dt
            if (e.hitFlashTimer > 0f) e.hitFlashTimer = (e.hitFlashTimer - dt).coerceAtLeast(0f)
            if (e.attackCooldown > 0f) e.attackCooldown = (e.attackCooldown - dt).coerceAtLeast(0f)

            if (e.flinch > 0f) e.flinch = (e.flinch - dt).coerceAtLeast(0f)
            if (e.floatTimer > 0f) e.floatTimer -= dt
            e.reactAge += dt
            if (e.downTimer > 0f) e.downTimer = (e.downTimer - dt).coerceAtLeast(0f)

            if (e.behavior == EnemyBehavior.DEAD) {
                e.deathTimer += dt
                if (e.type != EnemyType.B01_ASH_GUARDIAN) flyAway(e, dt, engine)
                continue
            }

            // Boss stays dormant until arena is triggered
            if (e.type == EnemyType.B01_ASH_GUARDIAN && !engine.bossArenaLocked) {
                e.facingRight = player.x > e.x
                e.y = GameConstants.groundElevationAt(e.x)
                continue
            }

            val dx = player.x - e.x
            val dist = abs(dx)
            val onScreen = abs(e.x - engine.cameraX) <= (cameraHalfSpan - 0.6f)

            // Handle hurt / stagger / airborne juggle recovery
            val groundY = GameConstants.groundElevationAt(e.x)
            val isAirborne = e.y > groundY + 0.05f || e.vy > 0.1f
            if (e.behavior == EnemyBehavior.HURT || e.behavior == EnemyBehavior.STAGGER || isAirborne) {
                e.stateTimer -= dt
                e.x = (e.x + e.vx * dt).coerceIn(
                    if (e.type == EnemyType.B01_ASH_GUARDIAN) GameConstants.BOSS_ARENA_MIN_X + 1.0f else GameConstants.WORLD_MIN_X,
                    GameConstants.WORLD_MAX_X - 0.8f
                )
                e.vx *= (1f - (7f * dt).coerceAtMost(0.9f))
                if (isAirborne) {
                    e.vy -= (if (e.floatTimer > 0f) 7.0f else 28.0f) * dt
                    e.y += e.vy * dt
                    val newGround = GameConstants.groundElevationAt(e.x)
                    if (e.y <= newGround) land(e, newGround, engine)
                } else {
                    e.y = groundY
                }
                if (e.stateTimer <= 0f && e.y <= GameConstants.groundElevationAt(e.x) + 0.05f) {
                    e.behavior = EnemyBehavior.IDLE
                    e.vx = 0f
                    e.vy = 0f
                }
                continue
            }

            when (e.type) {
                EnemyType.E01_ASH_WANDERER -> {
                    activeAttackers = updateE01(e, dt, dx, dist, onScreen, activeAttackers, engine)
                }
                EnemyType.E02_PAPER_WATCHER -> {
                    activeAttackers = updateE02(e, dt, dx, dist, onScreen, activeAttackers, engine)
                }
                EnemyType.B01_ASH_GUARDIAN -> {
                    updateB01(e, dt, dx, dist, engine)
                }
            }
            e.y = GameConstants.groundElevationAt(e.x)
        }
    }

    /** Hammered to the ground, an enemy bounces once, high enough for the next cut to catch it. */
    private fun land(e: EnemyEntity, ground: Float, engine: KageGameEngine) {
        e.y = ground
        if (e.slammed) {
            e.slammed = false
            e.vy = 8.0f
            e.stateTimer = e.stateTimer.coerceAtLeast(0.55f)
            engine.fx.flash(FxFlash(FxSheet.SLAM, e.x, ground, 3.0f, 0.28f))
            engine.fx.kick(0f, -0.9f)
            engine.fx.cue("pancada")
        } else {
            // A hard fall leaves it on the ground for a moment, and then it gets up
            if (e.vy < -6f) {
                e.downTimer = 0.34f
                e.stateTimer = e.stateTimer.coerceAtLeast(0.56f)
                engine.fx.flash(FxFlash(FxSheet.SLAM, e.x, ground, 1.7f, 0.22f, strength = 0.6f))
            }
            e.vy = 0f
            e.juggleHits = 0
        }
    }

    /** The body follows the blow that killed it, then settles as ash. */
    private fun flyAway(e: EnemyEntity, dt: Float, engine: KageGameEngine) {
        val ground = GameConstants.groundElevationAt(e.x)
        if (e.y <= ground + 0.02f && e.vy <= 0f && e.vx == 0f) {
            e.y = ground
            return
        }
        e.x = (e.x + e.vx * dt).coerceIn(GameConstants.WORLD_MIN_X, GameConstants.WORLD_MAX_X)
        e.vy -= 28.0f * dt
        e.y += e.vy * dt
        val g = GameConstants.groundElevationAt(e.x)
        if (e.y <= g) {
            e.y = g
            e.vy = if (e.vy < -9f) -e.vy * 0.35f else 0f
            e.vx *= 0.45f
            if (kotlin.math.abs(e.vx) < 0.4f) e.vx = 0f
            engine.fx.embers(e.x, g, 0.4f, 3)
        }
    }

    /** How long the warning of the coming attack lasts in all, before the chosen difficulty shortens it. */
    private fun warningTime(e: EnemyEntity): Float = when (e.type) {
        EnemyType.E01_ASH_WANDERER -> GameConstants.E01_TELEGRAPH
        EnemyType.E02_PAPER_WATCHER -> GameConstants.E02_TELEGRAPH
        EnemyType.B01_ASH_GUARDIAN -> when (e.bossAttackKind) {
            BossAttackKind.SLAM -> if (e.bossPhase == 2) 0.68f else 0.78f
            BossAttackKind.SWIPE -> 0.56f
            BossAttackKind.JUMP_SLAM -> 0.82f
            BossAttackKind.BELL -> 0.85f
            BossAttackKind.ROCK -> 0.90f
            BossAttackKind.DOUBLE_SLAM -> 0.72f
            BossAttackKind.CHARGE -> 0.80f
            BossAttackKind.EMBER_RAIN -> 0.85f
            BossAttackKind.ASH_LINES -> 0.72f
        }
    }

    /** The weapon flares this long before the blow leaves: the moment to parry. */
    const val GLINT = 0.20f

    private const val PILLAR_WARNING = 0.72f       // the ground glows this long before a pillar bursts
    private const val PILLAR_WARNING_OFF = 0.73f   // and the pillar itself lasts this long

    private fun warn(e: EnemyEntity, engine: KageGameEngine) {
        e.behavior = EnemyBehavior.TELEGRAPH
        e.warnTime = engine.difficulty.warningOf(warningTime(e))
        e.stateTimer = e.warnTime
        e.hasDealtHit = false
    }

    private fun glint(e: EnemyEntity, dt: Float, engine: KageGameEngine) {
        if (e.stateTimer <= GLINT && e.stateTimer + dt > GLINT) engine.fx.cue("aviso")
    }

    /** The Guardian's fists on the ground: broken, glowing earth. Only a picture and a sound. */
    private fun poundGround(x: Float, engine: KageGameEngine, k: Float) {
        val g = GameConstants.groundElevationAt(x)
        engine.fx.flash(FxFlash(FxSheet.EMBER_CRACK, x, g + 0.02f, 4.4f * k, 1.6f, behind = true))
        engine.fx.flash(FxFlash(FxSheet.EMBER_SLAM, x, g, 5.4f * k, 0.42f))
        engine.fx.embers(x, g, 0.6f, 9)
        engine.fx.emberSpray(x, g + 0.2f, 1f, 6)
        engine.fx.emberSpray(x, g + 0.2f, -1f, 6)
        engine.fx.cue("pancada")
        engine.fx.cue("coluna")
    }

    private fun updateE01(
        e: EnemyEntity,
        dt: Float,
        dx: Float,
        dist: Float,
        onScreen: Boolean,
        activeAttackers: Int,
        engine: KageGameEngine
    ): Int {
        var attackers = activeAttackers
        val mode = engine.difficulty
        when (e.behavior) {
            EnemyBehavior.IDLE -> {
                if (dist < mode.aggro(11.5f) && onScreen) {
                    e.behavior = EnemyBehavior.APPROACH
                }
            }
            EnemyBehavior.APPROACH -> {
                e.facingRight = dx >= 0f
                if (dist > mode.aggro(14f)) {
                    e.behavior = EnemyBehavior.IDLE
                } else if (dist <= 1.95f && e.attackCooldown <= 0f && attackers < mode.attackersAtOnce && onScreen) {
                    warn(e, engine)
                    attackers++
                } else if (dist > 1.55f) {
                    val dir = if (dx >= 0f) 1f else -1f
                    e.x = (e.x + dir * mode.speed(GameConstants.E01_SPEED) * dt)
                        .coerceIn(GameConstants.WORLD_MIN_X, GameConstants.WORLD_MAX_X)
                }
            }
            EnemyBehavior.TELEGRAPH -> {
                e.stateTimer -= dt
                glint(e, dt, engine)
                if (e.stateTimer <= 0f) {
                    e.behavior = EnemyBehavior.ATTACK
                    e.stateTimer = GameConstants.E01_ATTACK_DUR
                    e.hasDealtHit = false
                    engine.fx.swing(FxSwing(e.x, e.y + 1.05f, 0.30f, e.facingRight, 116f, -44f, 1.52f, 0.95f, 1f, 0f, 0.30f, sweep = 0.075f, ash = true))
                    engine.fx.emberSpray(e.x + (if (e.facingRight) 1.2f else -1.2f), e.y + 0.8f, if (e.facingRight) 1f else -1f, 5)
                    engine.fx.cue("golpe_errante")
                }
            }
            EnemyBehavior.ATTACK -> {
                e.stateTimer -= dt
                val lungeDir = if (e.facingRight) 1f else -1f
                e.x = (e.x + lungeDir * 2.8f * dt)
                    .coerceIn(GameConstants.WORLD_MIN_X, GameConstants.WORLD_MAX_X)

                if (!e.hasDealtHit && e.stateTimer <= GameConstants.E01_ATTACK_DUR * 0.72f) {
                    val strikeX = e.x + lungeDir * 1.15f
                    if (abs(engine.player.x - strikeX) <= 1.25f && abs(engine.player.y - e.y) <= 1.35f) {
                        e.hasDealtHit = true
                        engine.applyDamageToPlayer(
                            damage = mode.damage(GameConstants.E01_DAMAGE),
                            attacker = e,
                            knockDir = lungeDir,
                            parryable = true
                        )
                    }
                }
                if (e.stateTimer <= 0f) {
                    e.behavior = EnemyBehavior.RECOVER
                    e.stateTimer = mode.pause(GameConstants.E01_RECOVER)
                    e.attackCooldown = mode.pause(0.85f)
                }
            }
            EnemyBehavior.RECOVER -> {
                e.stateTimer -= dt
                if (e.stateTimer <= 0f) {
                    e.behavior = EnemyBehavior.APPROACH
                }
            }
            else -> Unit
        }
        return attackers
    }

    private fun updateE02(
        e: EnemyEntity,
        dt: Float,
        dx: Float,
        dist: Float,
        onScreen: Boolean,
        activeAttackers: Int,
        engine: KageGameEngine
    ): Int {
        var attackers = activeAttackers
        val mode = engine.difficulty
        when (e.behavior) {
            EnemyBehavior.IDLE -> {
                if (dist < mode.aggro(13.5f) && onScreen) {
                    e.behavior = EnemyBehavior.APPROACH
                }
            }
            EnemyBehavior.APPROACH -> {
                e.facingRight = dx >= 0f
                if (!onScreen) {
                    // Never shoot off-screen (KAGE_01/03 rule)
                    return attackers
                }
                if (dist < 3.4f && e.attackCooldown > 0.2f) {
                    // Step back slightly to keep archer spacing
                    val awayDir = if (dx >= 0f) -1f else 1f
                    e.x = (e.x + awayDir * mode.speed(GameConstants.E02_SPEED) * dt)
                        .coerceIn(GameConstants.WORLD_MIN_X + 1f, GameConstants.WORLD_MAX_X - 1f)
                } else if (dist > 9.5f) {
                    val dir = if (dx >= 0f) 1f else -1f
                    e.x = (e.x + dir * mode.speed(GameConstants.E02_SPEED) * dt)
                        .coerceIn(GameConstants.WORLD_MIN_X, GameConstants.WORLD_MAX_X)
                } else if (e.attackCooldown <= 0f && attackers < mode.attackersAtOnce) {
                    warn(e, engine)
                    attackers++
                }
            }
            EnemyBehavior.TELEGRAPH -> {
                e.facingRight = dx >= 0f
                e.stateTimer -= dt
                glint(e, dt, engine)
                if (e.stateTimer <= 0f) {
                    e.behavior = EnemyBehavior.ATTACK
                    e.stateTimer = 0.28f
                    val dir = if (e.facingRight) 1f else -1f
                    engine.fx.flash(FxFlash(FxSheet.EMBER_BURST, e.x + dir * 0.95f, e.y + 1.14f, 1.1f, 0.16f, e.facingRight))
                    engine.fx.emberSpray(e.x + dir * 0.9f, e.y + 1.14f, dir, 4)
                    engine.fx.cue("flecha")
                    engine.spawnProjectile(
                        kind = ProjectileKind.E02_ARROW,
                        x = e.x + dir * 0.9f,
                        y = e.y + 1.12f,
                        vx = dir * mode.speed(GameConstants.E02_ARROW_SPEED),
                        damage = mode.damage(GameConstants.E02_DAMAGE),
                        fromPlayer = false,
                        life = 1.6f,
                        radius = 0.42f
                    )
                }
            }
            EnemyBehavior.ATTACK -> {
                e.stateTimer -= dt
                if (e.stateTimer <= 0f) {
                    e.behavior = EnemyBehavior.RECOVER
                    e.stateTimer = mode.pause(GameConstants.E02_RECOVER)
                    e.attackCooldown = mode.pause(1.25f)
                }
            }
            EnemyBehavior.RECOVER -> {
                e.stateTimer -= dt
                if (e.stateTimer <= 0f) {
                    e.behavior = EnemyBehavior.APPROACH
                }
            }
            else -> Unit
        }
        return attackers
    }

    private fun updateB01(
        e: EnemyEntity,
        dt: Float,
        dx: Float,
        dist: Float,
        engine: KageGameEngine
    ) {
        val mode = engine.difficulty
        // Trigger Phase 2 at 50% HP
        if (e.bossPhase == 1 && e.hp <= e.maxHp / 2) {
            // Transformacao completa (folha 09): sino racha, invulneravel
            e.bossPhase = 2
            e.bossTransformTimer = 1.5f
            e.behavior = EnemyBehavior.RECOVER
            e.stateTimer = 1.5f
            e.attackCooldown = 0.7f
            engine.triggerBossPhase2Effects(e)
            return
        }
        if (e.bossTransformTimer > 0f) {
            e.bossTransformTimer -= dt
            e.stateTimer = e.bossTransformTimer
            if (e.bossTransformTimer <= 0f) e.behavior = EnemyBehavior.APPROACH
            return
        }

        val minX = GameConstants.BOSS_ARENA_MIN_X + 1.2f
        val maxX = GameConstants.BOSS_ARENA_MAX_X - 1.2f

        when (e.behavior) {
            EnemyBehavior.IDLE -> {
                e.facingRight = dx >= 0f
                e.behavior = EnemyBehavior.APPROACH
            }
            EnemyBehavior.APPROACH -> {
                e.facingRight = dx >= 0f
                val desiredRange = if (e.bossPhase == 2) 3.4f else 2.85f
                if (e.attackCooldown <= 0f && dist <= desiredRange) {
                    // Perto: etapa 1 soco/varredura; etapa 2 soco duplo/investida/brasas
                    e.bossAttackKind = if (e.bossPhase == 2) when (e.bossComboCounter % 3) {
                        0 -> BossAttackKind.DOUBLE_SLAM
                        1 -> BossAttackKind.CHARGE
                        else -> BossAttackKind.EMBER_RAIN
                    } else if (e.bossComboCounter % 2 == 0) BossAttackKind.SLAM else BossAttackKind.SWIPE
                    warn(e, engine)
                } else if (e.attackCooldown <= 0f && dist > desiredRange + 1.6f && e.bossPhase == 1) {
                    // Longe (etapa 1): pedra, sino ou salto esmagador, em ciclo
                    e.bossAttackKind = when (e.bossComboCounter % 3) {
                        0 -> BossAttackKind.ROCK
                        1 -> BossAttackKind.BELL
                        else -> BossAttackKind.JUMP_SLAM
                    }
                    warn(e, engine)
                } else if (dist > 2.1f) {
                    val dir = sign(dx)
                    val speed = mode.speed(if (e.bossPhase == 2) GameConstants.B01_SPEED * 1.18f else GameConstants.B01_SPEED)
                    e.x = (e.x + dir * speed * dt).coerceIn(minX, maxX)
                }
            }
            EnemyBehavior.TELEGRAPH -> {
                e.stateTimer -= dt
                glint(e, dt, engine)
                if (e.stateTimer <= 0f) {
                    e.behavior = EnemyBehavior.ATTACK
                    e.stateTimer = when (e.bossAttackKind) {
                        BossAttackKind.CHARGE -> 0.85f
                        BossAttackKind.JUMP_SLAM -> 0.70f
                        BossAttackKind.ROCK, BossAttackKind.BELL, BossAttackKind.EMBER_RAIN -> 0.55f
                        else -> 0.36f
                    }
                    e.hasDealtHit = false
                    if (e.bossAttackKind == BossAttackKind.SWIPE) {
                        // Three claws tearing the air
                        for (i in 0..2) engine.fx.swing(
                            FxSwing(e.x, e.y + 1.75f - i * 0.12f, 0.35f, e.facingRight, 128f - i * 7f, -34f - i * 7f, 2.95f - i * 0.38f, 0.62f, 0.72f, 0f, 0.38f, sweep = 0.10f, delay = i * 0.012f, ash = true)
                        )
                        engine.fx.cue("garra")
                    }
                }
            }
            EnemyBehavior.ATTACK -> {
                e.stateTimer -= dt
                val dir = if (e.facingRight) 1f else -1f
                // Investida atropela; salto esmagador voa ate o Kage
                if (e.bossAttackKind == BossAttackKind.CHARGE && e.stateTimer > 0.15f) {
                    e.x = (e.x + dir * 9.5f * dt).coerceIn(minX, maxX)
                    if (!e.hasDealtHit && abs(engine.player.x - e.x) <= 1.5f && abs(engine.player.y - e.y) <= 1.6f) {
                        e.hasDealtHit = true
                        engine.applyDamageToPlayer(mode.damage(GameConstants.B01_SWIPE_DAMAGE + 4), e, dir, parryable = false)
                    }
                }
                if (e.bossAttackKind == BossAttackKind.JUMP_SLAM && e.stateTimer > 0.30f) {
                    e.x = (e.x + dir * 6.5f * dt).coerceIn(minX, maxX)
                }

                if (!e.hasDealtHit && e.stateTimer <= 0.28f) {
                    e.hasDealtHit = true
                    when (e.bossAttackKind) {
                        BossAttackKind.SLAM -> {
                            engine.addCameraShake(0.28f)
                            poundGround(e.x + dir * 1.5f, engine, 1f)
                            // Direct slam hitbox
                            if (abs(engine.player.x - (e.x + dir * 1.6f)) <= 1.95f && abs(engine.player.y - e.y) <= 1.4f) {
                                engine.applyDamageToPlayer(mode.damage(GameConstants.B01_SLAM_DAMAGE), e, dir, parryable = true)
                            }
                            // Jumpable ground shockwave toward Kage
                            engine.spawnProjectile(
                                kind = ProjectileKind.B01_SHOCKWAVE,
                                x = e.x + dir * 1.4f,
                                y = e.y + 0.35f,
                                vx = dir * 8.2f,
                                damage = mode.damage(GameConstants.B01_WAVE_DAMAGE),
                                fromPlayer = false,
                                life = 1.65f,
                                radius = 0.58f
                            )
                        }
                        BossAttackKind.SWIPE -> {
                            e.x = (e.x + dir * 0.9f).coerceIn(minX, maxX)
                            engine.fx.emberSpray(e.x + dir * 1.6f, e.y + 1.3f, dir, 10)
                            if (abs(engine.player.x - (e.x + dir * 1.75f)) <= 2.1f && abs(engine.player.y - e.y) <= 1.55f) {
                                engine.applyDamageToPlayer(mode.damage(GameConstants.B01_SWIPE_DAMAGE), e, dir, parryable = true)
                            }
                        }
                        BossAttackKind.JUMP_SLAM, BossAttackKind.DOUBLE_SLAM -> {
                            engine.addCameraShake(0.36f)
                            poundGround(e.x + dir * 1.5f, engine, 1.25f)
                            if (abs(engine.player.x - (e.x + dir * 1.6f)) <= 2.3f && abs(engine.player.y - e.y) <= 1.4f) {
                                engine.applyDamageToPlayer(mode.damage(GameConstants.B01_SLAM_DAMAGE + 4), e, dir, parryable = true)
                            }
                            engine.spawnProjectile(ProjectileKind.B01_SHOCKWAVE, e.x + dir * 1.4f, e.y + 0.35f,
                                dir * 8.2f, mode.damage(GameConstants.B01_WAVE_DAMAGE), false, 1.65f, 0.58f)
                            if (e.bossAttackKind == BossAttackKind.DOUBLE_SLAM) {
                                engine.spawnProjectile(ProjectileKind.B01_SHOCKWAVE, e.x - dir * 1.4f, e.y + 0.35f,
                                    -dir * 8.2f, mode.damage(GameConstants.B01_WAVE_DAMAGE), false, 1.65f, 0.58f)
                            }
                        }
                        BossAttackKind.BELL -> {
                            // Toque do sino: onda de choque nos dois sentidos
                            engine.addCameraShake(0.30f)
                            engine.fx.cue("coluna")
                            for (s in listOf(1f, -1f)) engine.spawnProjectile(
                                ProjectileKind.B01_SHOCKWAVE, e.x + s * 1.2f, e.y + 0.35f,
                                s * 7.4f, mode.damage(GameConstants.B01_WAVE_DAMAGE), false, 1.9f, 0.62f)
                        }
                        BossAttackKind.ROCK -> {
                            engine.fx.cue("pancada")
                            engine.spawnProjectile(ProjectileKind.B01_ROCK, e.x + dir * 1.0f, e.y + 3.4f,
                                dir * 7.0f, mode.damage(GameConstants.B01_SLAM_DAMAGE), false, 2.2f, 0.55f)
                        }
                        BossAttackKind.CHARGE -> {
                            engine.addCameraShake(0.24f)
                            poundGround(e.x, engine, 0.9f)
                        }
                        BossAttackKind.EMBER_RAIN -> {
                            engine.addCameraShake(0.32f)
                            poundGround(e.x + dir * 1.4f, engine, 1.2f)
                            val startX = (engine.player.x - 3.9f).coerceIn(minX + 0.8f, maxX - 8.2f)
                            for (i in 0..3) {
                                val px = (startX + i * 2.6f).coerceIn(minX + 0.5f, maxX - 0.5f)
                                engine.spawnProjectile(ProjectileKind.B01_ASH_PILLAR, px,
                                    GameConstants.groundElevationAt(px), 0f,
                                    mode.damage(GameConstants.B01_ASH_LINE_DAMAGE), false,
                                    PILLAR_WARNING_OFF + mode.warningOf(PILLAR_WARNING), 0.85f,
                                    warn = mode.warningOf(PILLAR_WARNING))
                            }
                        }
                        BossAttackKind.ASH_LINES -> {
                            engine.addCameraShake(0.32f)
                            poundGround(e.x + dir * 1.4f, engine, 1.2f)
                            // Spawn 3 telegraphed slow ash eruption pillars across the arena
                            val startX = (engine.player.x - 2.6f).coerceIn(minX + 0.8f, maxX - 5.5f)
                            for (i in 0..2) {
                                val px = (startX + i * 2.7f).coerceIn(minX + 0.5f, maxX - 0.5f)
                                engine.spawnProjectile(
                                    kind = ProjectileKind.B01_ASH_PILLAR,
                                    x = px,
                                    y = GameConstants.groundElevationAt(px),
                                    vx = 0f,
                                    damage = mode.damage(GameConstants.B01_ASH_LINE_DAMAGE),
                                    fromPlayer = false,
                                    life = PILLAR_WARNING_OFF + mode.warningOf(PILLAR_WARNING),
                                    radius = 0.85f,
                                    warn = mode.warningOf(PILLAR_WARNING)
                                )
                            }
                        }
                    }
                }

                if (e.stateTimer <= 0f) {
                    e.bossComboCounter++
                    // After every 2nd attack, expose glowing cracked core (KAGE_01 punish window!)
                    if (e.bossComboCounter % 2 == 0) {
                        e.behavior = EnemyBehavior.STAGGER
                        e.stateTimer = mode.opening(GameConstants.B01_STAGGER_DURATION)
                        e.attackCooldown = mode.pause(1.1f)
                        engine.spawnVfx(
                            VfxKind.FLOAT_TEXT,
                            e.x,
                            e.y + 2.8f,
                            true,
                            0.95f,
                            text = "NÚCLEO EXPOSTO!",
                            colorArgb = 0xFFEDB965L
                        )
                    } else {
                        e.behavior = EnemyBehavior.RECOVER
                        e.stateTimer = mode.pause(if (e.bossPhase == 2) 0.55f else 0.72f)
                        e.attackCooldown = mode.pause(if (e.bossPhase == 2) 0.65f else 0.85f)
                    }
                }
            }
            EnemyBehavior.RECOVER -> {
                e.stateTimer -= dt
                if (e.stateTimer <= 0f) {
                    e.behavior = EnemyBehavior.APPROACH
                }
            }
            else -> Unit
        }
    }
}
