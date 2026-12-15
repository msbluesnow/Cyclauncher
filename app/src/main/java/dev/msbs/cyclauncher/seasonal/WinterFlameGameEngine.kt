package dev.msbs.cyclauncher.seasonal

import androidx.compose.ui.graphics.Color
import dev.msbs.cyclauncher.model.AppColorBucket
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * Five high-contrast game colors sourced from Cyclauncher's Chromatic Color Search palette
 * plus White (excluding Orange and Purple).
 */
enum class GameColor(val color: Color) {
    RED(AppColorBucket.RED.displayColor),
    YELLOW(AppColorBucket.YELLOW.displayColor),
    GREEN(AppColorBucket.GREEN.displayColor),
    BLUE(AppColorBucket.BLUE.displayColor),
    WHITE(Color.White)
}

enum class GamePhase {
    READY,
    PLAYING,
    PAUSED,
    GAME_OVER
}

enum class GameOverReason {
    NONE,
    WRONG_COLOR,
    OUT_OF_LIVES
}

/**
 * Frame-step event flags returned without object allocation so the Compose host
 * can trigger haptics and persist personal bests cleanly.
 */
@JvmInline
value class GameStepEvents(val mask: Int) {
    val caughtMatch: Boolean get() = (mask and FLAG_CAUGHT_MATCH) != 0
    val caughtRainbow: Boolean get() = (mask and FLAG_CAUGHT_RAINBOW) != 0
    val missedMatch: Boolean get() = (mask and FLAG_MISSED_MATCH) != 0
    val gameOver: Boolean get() = (mask and FLAG_GAME_OVER) != 0

    companion object {
        const val NONE = 0
        const val FLAG_CAUGHT_MATCH = 1 shl 0
        const val FLAG_CAUGHT_RAINBOW = 1 shl 1
        const val FLAG_MISSED_MATCH = 1 shl 2
        const val FLAG_GAME_OVER = 1 shl 3
    }
}

class SnowflakeEntity {
    var active: Boolean = false
    var x: Float = 0f
    var baseX: Float = 0f
    var y: Float = 0f
    var speedPx: Float = 0f
    var radiusPx: Float = 0f
    var rotationRad: Float = 0f
    var rotationSpeedRad: Float = 0f
    var swayPhase: Float = 0f
    var swayFreq: Float = 0f
    var swayAmpPx: Float = 0f
    var isRainbow: Boolean = false
    var missForgiven: Boolean = false
    var color: GameColor = GameColor.BLUE
    var ageSec: Float = 0f
}

class SparkParticle {
    var active: Boolean = false
    var x: Float = 0f
    var y: Float = 0f
    var vx: Float = 0f
    var vy: Float = 0f
    var life: Float = 0f
    var maxLife: Float = 0.4f
    var radiusPx: Float = 4f
    var color: Color = Color.White
}

class PulseRing {
    var active: Boolean = false
    var x: Float = 0f
    var y: Float = 0f
    var progress: Float = 0f
    var maxRadiusPx: Float = 100f
    var color: Color = Color.White
    var isRainbow: Boolean = false
}

/**
 * Allocation-free simulation engine for the "Winter Flame" mini-game.
 */
class WinterFlameGameEngine(
    private val random: Random = Random.Default
) {
    companion object {
        const val DEFAULT_LIVES = 3
        const val MAX_LIVES = 6
        const val SLOW_MO_DURATION_SEC = 4.5f
        const val SLOW_MO_SPEED_MULT = 0.52f
        const val SLOW_MO_EASE_SEC = 0.8f
        const val SWAY_START_SEC = 60.0f
        const val SWAY_RAMP_SEC = 10.0f

        private const val SNOWFLAKE_POOL_SIZE = 28
        private const val PARTICLE_POOL_SIZE = 56
        private const val PULSE_RING_POOL_SIZE = 5
        private const val TWO_PI = (2.0 * PI).toFloat()
    }

    val snowflakes = Array(SNOWFLAKE_POOL_SIZE) { SnowflakeEntity() }
    val particles = Array(PARTICLE_POOL_SIZE) { SparkParticle() }
    val pulseRings = Array(PULSE_RING_POOL_SIZE) { PulseRing() }

    var phase: GamePhase = GamePhase.READY
        private set
    var gameOverReason: GameOverReason = GameOverReason.NONE
        private set

    var score: Int = 0
        private set
    var lives: Int = DEFAULT_LIVES
        private set
    var elapsedPlaySec: Float = 0f
        private set
    var animTimeSec: Float = 0f
        private set
    var slowMoRemainingSec: Float = 0f
        private set

    var flameColor: GameColor = GameColor.entries[random.nextInt(GameColor.entries.size)]
        private set
    var flameX: Float = 0f
        private set
    var targetFlameX: Float = 0f
        private set
    var flameY: Float = 0f
        private set
    var flameVelocityX: Float = 0f
        private set
    var flameRadiusPx: Float = 44f
        private set

    var missFlashAlpha: Float = 0f
        private set
    var missFlashX: Float = 0f
        private set
    var missFlashColor: Color = Color.White
        private set
    var flameShakeSec: Float = 0f
        private set

    var widthPx: Float = 0f
        private set
    var heightPx: Float = 0f
        private set
    private var density: Float = 3f
    private var bottomInsetPx: Float = 0f
    private var topInsetPx: Float = 0f
    private var marginPx: Float = 48f

    private var spawnTimerSec: Float = 0.45f
    private var rainbowTimerSec: Float = 12f
    private var nonMatchingStreak: Int = 0
    private var lastNormalSpawnX: Float = -1f

    // Reusable scratch array for upcoming-color sorting (zero allocations per frame)
    private val upcomingScratch = ArrayList<SnowflakeEntity>(SNOWFLAKE_POOL_SIZE)
    private val corridorScratch = FloatArray(SNOWFLAKE_POOL_SIZE)

    fun configureBounds(
        width: Float,
        height: Float,
        density: Float,
        topInset: Float,
        bottomInset: Float
    ) {
        if (width <= 0f || height <= 0f) return
        val wasUninitialized = widthPx <= 0f || heightPx <= 0f
        this.widthPx = width
        this.heightPx = height
        this.density = density.coerceAtLeast(1f)
        this.topInsetPx = topInset
        this.bottomInsetPx = bottomInset

        this.flameRadiusPx = 22f * this.density
        this.marginPx = (34f * this.density).coerceAtMost(width * 0.22f)

        val preferredY = height - bottomInset - 140f * this.density
        val minY = height * 0.56f
        val maxY = (height - bottomInset - 56f * this.density).coerceAtLeast(minY)
        this.flameY = preferredY.coerceIn(minY, maxY)

        if (wasUninitialized) {
            flameX = width * 0.5f
            targetFlameX = flameX
        } else {
            val maxX = (width - marginPx).coerceAtLeast(marginPx)
            flameX = flameX.coerceIn(marginPx, maxX)
            targetFlameX = targetFlameX.coerceIn(marginPx, maxX)
        }
    }

    fun startNewGame() {
        clearPools()
        score = 0
        lives = DEFAULT_LIVES
        elapsedPlaySec = 0f
        slowMoRemainingSec = 0f
        nonMatchingStreak = 0
        lastNormalSpawnX = -1f
        missFlashAlpha = 0f
        flameShakeSec = 0f
        gameOverReason = GameOverReason.NONE
        flameColor = GameColor.entries[random.nextInt(GameColor.entries.size)]
        if (widthPx > 0f) {
            flameX = widthPx * 0.5f
            targetFlameX = flameX
        }
        flameVelocityX = 0f
        spawnTimerSec = 0.28f
        rainbowTimerSec = 10f + random.nextFloat() * 5f
        phase = GamePhase.PLAYING
    }

    fun startFromReady() {
        if (phase == GamePhase.READY) {
            startNewGame()
        }
    }

    fun pause() {
        if (phase == GamePhase.PLAYING) {
            phase = GamePhase.PAUSED
        }
    }

    fun resume() {
        if (phase == GamePhase.PAUSED) {
            phase = GamePhase.PLAYING
        }
    }

    fun resetToReady() {
        clearPools()
        score = 0
        lives = DEFAULT_LIVES
        elapsedPlaySec = 0f
        slowMoRemainingSec = 0f
        nonMatchingStreak = 0
        missFlashAlpha = 0f
        flameShakeSec = 0f
        gameOverReason = GameOverReason.NONE
        flameColor = GameColor.entries[random.nextInt(GameColor.entries.size)]
        if (widthPx > 0f) {
            flameX = widthPx * 0.5f
            targetFlameX = flameX
        }
        flameVelocityX = 0f
        phase = GamePhase.READY
    }

    /**
     * Maps normalized horizontal finger input `[0f..1f]` cleanly across the playable width
     * so one-handed thumb drags reach both edges comfortably.
     */
    fun setNormalizedFlameTarget(normalizedX: Float) {
        if (widthPx <= 0f) return
        val minX = marginPx
        val maxX = (widthPx - marginPx).coerceAtLeast(minX)
        targetFlameX = minX + normalizedX.coerceIn(0f, 1f) * (maxX - minX)
    }

    /**
     * Shifts the flame target horizontally by [deltaPx] relative to its current target,
     * keeping finger repositioning smooth without teleporting across the screen.
     */
    fun shiftFlameTargetByPx(deltaPx: Float) {
        if (widthPx <= 0f) return
        val minX = marginPx
        val maxX = (widthPx - marginPx).coerceAtLeast(minX)
        targetFlameX = (targetFlameX + deltaPx).coerceIn(minX, maxX)
    }

    /**
     * Returns true while transient sparks, pulse rings, shake, or miss flashes are still animating.
     */
    fun hasActiveVisualEffects(): Boolean {
        if (missFlashAlpha > 0f || flameShakeSec > 0f) return true
        for (i in particles.indices) {
            if (particles[i].active) return true
        }
        for (i in pulseRings.indices) {
            if (pulseRings[i].active) return true
        }
        return false
    }

    /**
     * Advances simulation by [rawDtSec] seconds. Returns bitmask [GameStepEvents].
     */
    fun step(rawDtSec: Float): GameStepEvents {
        val dt = rawDtSec.coerceIn(0f, 0.05f)
        if (dt <= 0f || widthPx <= 0f || heightPx <= 0f) {
            return GameStepEvents(GameStepEvents.NONE)
        }

        if (phase != GamePhase.PAUSED) {
            animTimeSec += dt
        }

        updateParticles(dt)
        updatePulseRings(dt)
        if (missFlashAlpha > 0f) {
            missFlashAlpha = (missFlashAlpha - dt * 2.2f).coerceAtLeast(0f)
        }
        if (flameShakeSec > 0f) {
            flameShakeSec = (flameShakeSec - dt).coerceAtLeast(0f)
        }

        if (phase != GamePhase.PLAYING) {
            return GameStepEvents(GameStepEvents.NONE)
        }

        var eventMask = GameStepEvents.NONE

        // Smooth flame follow & velocity tracking for tilt physics
        val prevFlameX = flameX
        val followAlpha = min(1f, dt * 28f)
        flameX += (targetFlameX - flameX) * followAlpha
        val instantVx = (flameX - prevFlameX) / dt
        flameVelocityX += (instantVx - flameVelocityX) * min(1f, dt * 16f)

        elapsedPlaySec += dt
        if (slowMoRemainingSec > 0f) {
            slowMoRemainingSec = (slowMoRemainingSec - dt).coerceAtLeast(0f)
        }

        val speedScale = currentSlowMoScale()
        val swayRamp = if (elapsedPlaySec > SWAY_START_SEC) {
            ((elapsedPlaySec - SWAY_START_SEC) / SWAY_RAMP_SEC).coerceIn(0f, 1f)
        } else {
            0f
        }
        val regularMaxSwayPx = 18f * density * swayRamp

        // Spawning timers (rainbow shares the main cadence slot so vertical spacing stays equal)
        rainbowTimerSec -= dt
        spawnTimerSec -= dt * speedScale
        if (spawnTimerSec <= 0f) {
            if (rainbowTimerSec <= 0f && !hasActiveRainbow()) {
                spawnRainbowSnowflake()
                rainbowTimerSec = if (lives < DEFAULT_LIVES) {
                    11f + random.nextFloat() * 6f
                } else {
                    15f + random.nextFloat() * 8f
                }
            } else {
                spawnNormalSnowflake()
            }
            spawnTimerSec = nextSpawnIntervalSec()
        }

        // Update active snowflakes & check collisions
        val minX = marginPx
        val maxX = (widthPx - marginPx).coerceAtLeast(minX)

        for (i in snowflakes.indices) {
            val flake = snowflakes[i]
            if (!flake.active) continue

            flake.ageSec += dt
            flake.y += flake.speedPx * speedScale * dt
            flake.rotationRad = (flake.rotationRad + flake.rotationSpeedRad * speedScale * dt) % TWO_PI

            val effectiveAmp = if (flake.isRainbow) flake.swayAmpPx else regularMaxSwayPx
            if (effectiveAmp > 0.1f) {
                val offsetX = sin(flake.swayPhase + flake.ageSec * flake.swayFreq) * effectiveAmp
                flake.x = (flake.baseX + offsetX).coerceIn(minX, maxX)
            } else {
                flake.x = flake.baseX
            }

            val dx = flake.x - flameX
            val dy = flake.y - flameY
            val distSq = dx * dx + dy * dy

            val isMatchOrRainbow = flake.isRainbow || flake.color == flameColor
            val hitRadius = if (isMatchOrRainbow) {
                flameRadiusPx + flake.radiusPx * 0.96f
            } else {
                flameRadiusPx * 0.72f + flake.radiusPx * 0.72f
            }

            if (distSq <= hitRadius * hitRadius) {
                flake.active = false
                if (flake.isRainbow) {
                    lives = (lives + 1).coerceAtMost(MAX_LIVES)
                    score += 1
                    slowMoRemainingSec = SLOW_MO_DURATION_SEC
                    spawnRainbowBurst(flake.x, flake.y)
                    spawnPulseRing(flameX, flameY, Color.White, isRainbow = true)
                    eventMask = eventMask or GameStepEvents.FLAG_CAUGHT_RAINBOW
                } else if (flake.color == flameColor) {
                    score += 1
                    nonMatchingStreak = 0
                    val caughtColor = flake.color.color
                    val nextColor = pickNextFlameColor(flameColor, flameY)
                    flameColor = nextColor
                    // Any snowflake already at or past the flame was safe when it passed;
                    // switching to its color must not penalize the player as a missed catch.
                    val forgiveThresholdY = flameY - flameRadiusPx
                    for (j in snowflakes.indices) {
                        val other = snowflakes[j]
                        if (other.active && !other.isRainbow && other.y >= forgiveThresholdY) {
                            other.missForgiven = true
                        }
                    }
                    spawnBurst(flake.x, flake.y, caughtColor, count = 12)
                    spawnPulseRing(flameX, flameY, nextColor.color, isRainbow = false)
                    eventMask = eventMask or GameStepEvents.FLAG_CAUGHT_MATCH
                } else {
                    // Wrong-color collision -> immediate Game Over
                    spawnBurst(flameX, flameY, flameColor.color, count = 18)
                    spawnBurst(flake.x, flake.y, flake.color.color, count = 10)
                    phase = GamePhase.GAME_OVER
                    gameOverReason = GameOverReason.WRONG_COLOR
                    eventMask = eventMask or GameStepEvents.FLAG_GAME_OVER
                    return GameStepEvents(eventMask)
                }
                continue
            }

            // Bottom exit check
            if (flake.y > heightPx + flake.radiusPx) {
                val missedMatching = !flake.isRainbow && !flake.missForgiven && flake.color == flameColor
                flake.active = false
                if (missedMatching) {
                    lives = (lives - 1).coerceAtLeast(0)
                    missFlashAlpha = 1f
                    missFlashX = flake.x
                    missFlashColor = flake.color.color
                    flameShakeSec = 0.28f
                    eventMask = eventMask or GameStepEvents.FLAG_MISSED_MATCH
                    if (lives <= 0) {
                        spawnBurst(flameX, flameY, flameColor.color, count = 16)
                        phase = GamePhase.GAME_OVER
                        gameOverReason = GameOverReason.OUT_OF_LIVES
                        eventMask = eventMask or GameStepEvents.FLAG_GAME_OVER
                        return GameStepEvents(eventMask)
                    }
                }
            }
        }

        return GameStepEvents(eventMask)
    }

    /**
     * Chooses the next flame color when a matching snowflake is caught:
     * must differ from [currentColor] and from the next two upcoming normal snowflakes above [refFlameY].
     */
    internal fun pickNextFlameColor(
        currentColor: GameColor,
        refFlameY: Float
    ): GameColor {
        upcomingScratch.clear()
        for (i in snowflakes.indices) {
            val f = snowflakes[i]
            if (f.active && !f.isRainbow && f.y < refFlameY) {
                upcomingScratch.add(f)
            }
        }
        upcomingScratch.sortByDescending { it.y }

        val forbidden1 = upcomingScratch.getOrNull(0)?.color
        val forbidden2 = upcomingScratch.getOrNull(1)?.color

        var validCount = 0
        val colors = GameColor.entries
        for (i in colors.indices) {
            val c = colors[i]
            if (c != currentColor && c != forbidden1 && c != forbidden2) {
                validCount++
            }
        }

        if (validCount <= 0) {
            // Mathematically unreachable since 5 colors - at most 3 forbidden >= 2
            return colors.first { it != currentColor }
        }

        var pickIdx = random.nextInt(validCount)
        for (i in colors.indices) {
            val c = colors[i]
            if (c != currentColor && c != forbidden1 && c != forbidden2) {
                if (pickIdx == 0) return c
                pickIdx--
            }
        }
        return currentColor
    }

    private fun currentSlowMoScale(): Float {
        if (slowMoRemainingSec <= 0f) return 1f
        return if (slowMoRemainingSec < SLOW_MO_EASE_SEC) {
            val t = 1f - (slowMoRemainingSec / SLOW_MO_EASE_SEC)
            SLOW_MO_SPEED_MULT + (1f - SLOW_MO_SPEED_MULT) * t
        } else {
            SLOW_MO_SPEED_MULT
        }
    }

    private fun currentBaseFallSpeedPx(): Float {
        val progress = (elapsedPlaySec / 120f).coerceIn(0f, 1f)
        val dpPerSec = 170f + (340f - 170f) * progress
        return dpPerSec * density
    }

    private fun nextSpawnIntervalSec(): Float {
        val progress = (elapsedPlaySec / 110f).coerceIn(0f, 1f)
        val base = 1.05f - (1.05f - 0.48f) * progress
        return base.coerceIn(0.46f, 1.05f)
    }

    private fun hasActiveRainbow(): Boolean {
        for (i in snowflakes.indices) {
            if (snowflakes[i].active && snowflakes[i].isRainbow) return true
        }
        return false
    }

    private fun hasMatchingSnowflakeInUpperFraction(fraction: Float): Boolean {
        val thresholdY = heightPx * fraction
        for (i in snowflakes.indices) {
            val f = snowflakes[i]
            if (f.active && !f.isRainbow && f.color == flameColor && f.y < thresholdY) {
                return true
            }
        }
        return false
    }

    private fun spawnNormalSnowflake() {
        val entity = acquireSnowflake() ?: return
        val radius = (15f + random.nextFloat() * 3f) * density

        val color = chooseSpawnColor()
        if (color == flameColor) {
            nonMatchingStreak = 0
        } else {
            nonMatchingStreak++
        }

        val spawnX = pickSafeSpawnX(radius)

        entity.active = true
        entity.isRainbow = false
        entity.missForgiven = false
        entity.color = color
        entity.baseX = spawnX
        entity.x = spawnX
        entity.y = -radius * 1.4f
        entity.radiusPx = radius
        entity.speedPx = currentBaseFallSpeedPx()
        entity.rotationRad = random.nextFloat() * TWO_PI
        entity.rotationSpeedRad = (random.nextFloat() - 0.5f) * 1.6f
        entity.swayPhase = random.nextFloat() * TWO_PI
        entity.swayFreq = 1.6f + random.nextFloat() * 0.6f
        entity.swayAmpPx = 0f
        entity.ageSec = 0f

        lastNormalSpawnX = spawnX
    }

    private fun spawnRainbowSnowflake() {
        val entity = acquireSnowflake() ?: return
        val radius = 17f * density
        val spawnX = pickSafeSpawnX(radius)

        entity.active = true
        entity.isRainbow = true
        entity.missForgiven = false
        entity.color = flameColor
        entity.baseX = spawnX
        entity.x = spawnX
        entity.y = -radius * 1.4f
        entity.radiusPx = radius
        entity.speedPx = currentBaseFallSpeedPx()
        entity.rotationRad = 0f
        entity.rotationSpeedRad = 1.1f
        entity.swayPhase = random.nextFloat() * TWO_PI
        entity.swayFreq = 2.1f + random.nextFloat() * 0.5f
        entity.swayAmpPx = (48f + random.nextFloat() * 16f) * density
        entity.ageSec = 0f

        lastNormalSpawnX = spawnX
    }

    private fun chooseSpawnColor(): GameColor {
        if (nonMatchingStreak >= 3 && !hasMatchingSnowflakeInUpperFraction(0.75f)) {
            return flameColor
        }
        val forbidMatch = hasMatchingSnowflakeInUpperFraction(0.36f)
        val colors = GameColor.entries
        return if (forbidMatch) {
            val nonMatchingCount = colors.size - 1
            var pick = random.nextInt(nonMatchingCount)
            for (i in colors.indices) {
                val c = colors[i]
                if (c != flameColor) {
                    if (pick == 0) return c
                    pick--
                }
            }
            colors.first { it != flameColor }
        } else {
            colors[random.nextInt(colors.size)]
        }
    }

    private fun pickSafeSpawnX(radiusPx: Float): Float {
        val minX = marginPx
        val maxX = (widthPx - marginPx).coerceAtLeast(minX)
        val span = maxX - minX
        if (span <= 1f) return minX

        val topBandY = 115f * density
        val minSpacingFromLast = 42f * density
        val minCorridorWidth = 2.6f * (flameRadiusPx + radiusPx)

        var bestX = minX + random.nextFloat() * span
        for (attempt in 0 until 8) {
            val candidate = minX + random.nextFloat() * span
            if (lastNormalSpawnX >= 0f && abs(candidate - lastNormalSpawnX) < minSpacingFromLast && attempt < 5) {
                continue
            }
            if (!overlapsTopBand(candidate, radiusPx, topBandY) &&
                keepsCorridorOpen(candidate, minX, maxX, topBandY, minCorridorWidth)
            ) {
                return candidate
            }
            bestX = candidate
        }
        return bestX
    }

    private fun overlapsTopBand(x: Float, radius: Float, topBandY: Float): Boolean {
        val minDist = radius * 2.4f
        for (i in snowflakes.indices) {
            val f = snowflakes[i]
            if (f.active && f.y < topBandY && abs(f.x - x) < minDist) {
                return true
            }
        }
        return false
    }

    private fun keepsCorridorOpen(
        candidateX: Float,
        minX: Float,
        maxX: Float,
        topBandY: Float,
        minCorridorWidth: Float
    ): Boolean {
        var count = 0
        corridorScratch[count++] = candidateX
        for (i in snowflakes.indices) {
            val f = snowflakes[i]
            if (f.active && f.y < topBandY && count < corridorScratch.size) {
                corridorScratch[count++] = f.x
            }
        }
        // Insertion sort small count
        for (i in 1 until count) {
            val key = corridorScratch[i]
            var j = i - 1
            while (j >= 0 && corridorScratch[j] > key) {
                corridorScratch[j + 1] = corridorScratch[j]
                j--
            }
            corridorScratch[j + 1] = key
        }

        if (corridorScratch[0] - minX >= minCorridorWidth * 0.55f) return true
        if (maxX - corridorScratch[count - 1] >= minCorridorWidth * 0.55f) return true
        for (i in 0 until count - 1) {
            if (corridorScratch[i + 1] - corridorScratch[i] >= minCorridorWidth) {
                return true
            }
        }
        return false
    }

    private fun acquireSnowflake(): SnowflakeEntity? {
        for (i in snowflakes.indices) {
            if (!snowflakes[i].active) return snowflakes[i]
        }
        return null
    }

    private fun spawnBurst(x: Float, y: Float, color: Color, count: Int) {
        var spawned = 0
        for (i in particles.indices) {
            if (spawned >= count) break
            val p = particles[i]
            if (p.active) continue
            val angle = (spawned.toFloat() / count) * TWO_PI + random.nextFloat() * 0.4f
            val speed = (80f + random.nextFloat() * 140f) * density
            p.active = true
            p.x = x
            p.y = y
            p.vx = cos(angle) * speed
            p.vy = sin(angle) * speed - 35f * density
            p.maxLife = 0.34f + random.nextFloat() * 0.2f
            p.life = p.maxLife
            p.radiusPx = (2.5f + random.nextFloat() * 2.5f) * density
            p.color = color
            spawned++
        }
    }

    private fun spawnRainbowBurst(x: Float, y: Float) {
        val colors = GameColor.entries
        var spawned = 0
        val target = 20
        for (i in particles.indices) {
            if (spawned >= target) break
            val p = particles[i]
            if (p.active) continue
            val angle = (spawned.toFloat() / target) * TWO_PI + random.nextFloat() * 0.25f
            val speed = (100f + random.nextFloat() * 160f) * density
            p.active = true
            p.x = x
            p.y = y
            p.vx = cos(angle) * speed
            p.vy = sin(angle) * speed - 40f * density
            p.maxLife = 0.45f + random.nextFloat() * 0.22f
            p.life = p.maxLife
            p.radiusPx = (3f + random.nextFloat() * 2.5f) * density
            p.color = colors[spawned % colors.size].color
            spawned++
        }
    }

    private fun spawnPulseRing(x: Float, y: Float, color: Color, isRainbow: Boolean) {
        for (i in pulseRings.indices) {
            val ring = pulseRings[i]
            if (!ring.active) {
                ring.active = true
                ring.x = x
                ring.y = y
                ring.progress = 0f
                ring.maxRadiusPx = (if (isRainbow) 135f else 95f) * density
                ring.color = color
                ring.isRainbow = isRainbow
                return
            }
        }
    }

    private fun updateParticles(dt: Float) {
        val gravity = 240f * density
        for (i in particles.indices) {
            val p = particles[i]
            if (!p.active) continue
            p.life -= dt
            if (p.life <= 0f) {
                p.active = false
                continue
            }
            p.vy += gravity * dt
            p.x += p.vx * dt
            p.y += p.vy * dt
        }
    }

    private fun updatePulseRings(dt: Float) {
        for (i in pulseRings.indices) {
            val r = pulseRings[i]
            if (!r.active) continue
            r.progress += dt * 2.3f
            if (r.progress >= 1f) {
                r.active = false
            }
        }
    }

    private fun clearPools() {
        for (i in snowflakes.indices) snowflakes[i].active = false
        for (i in particles.indices) particles[i].active = false
        for (i in pulseRings.indices) pulseRings[i].active = false
    }

    /**
     * Test helper to seed an active non-rainbow snowflake directly for deterministic assertions.
     */
    internal fun seedSnowflakeForTest(
        x: Float,
        y: Float,
        color: GameColor,
        isRainbow: Boolean = false
    ) {
        val entity = acquireSnowflake() ?: return
        entity.active = true
        entity.isRainbow = isRainbow
        entity.missForgiven = false
        entity.color = color
        entity.baseX = x
        entity.x = x
        entity.y = y
        entity.radiusPx = 16f * density
        entity.speedPx = 200f * density
        entity.rotationRad = 0f
        entity.rotationSpeedRad = 0f
        entity.swayPhase = 0f
        entity.swayFreq = 2f
        entity.swayAmpPx = if (isRainbow) 50f * density else 0f
        entity.ageSec = 0f
    }

    internal fun setFlameColorForTest(color: GameColor) {
        flameColor = color
    }

    internal fun setElapsedPlaySecForTest(sec: Float) {
        elapsedPlaySec = sec
    }
}
