package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.SeasonalDrawerEffect
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

private const val SNOW_PARTICLE_COUNT = 22
private const val SAKURA_PETAL_COUNT = 14
private const val MAX_DELTA_SECONDS = 0.05f
private const val TWO_PI = (2.0 * PI).toFloat()

/**
 * Allocation-free particle state backed by primitive arrays so frame updates
 * never allocate objects on the animation loop.
 */
private class SeasonalParticlePool(
  val count: Int,
  val isSakura: Boolean,
  seed: Int,
) {
  val x = FloatArray(count)
  val y = FloatArray(count)
  val speedY = FloatArray(count) // normalized height fraction per second
  val sizeDp = FloatArray(count)
  val alpha = FloatArray(count)
  val swayAmp = FloatArray(count) // normalized width fraction
  val swayFreq = FloatArray(count) // radians per second
  val phase = FloatArray(count)
  val rotationDeg = FloatArray(count)
  val rotationSpeedDeg = FloatArray(count)
  val tintVariant = IntArray(count)
  val petalPath = Path()

  init {
    val rng = Random(seed)
    for (i in 0 until count) {
      x[i] = rng.nextFloat()
      y[i] = rng.nextFloat()
      if (isSakura) {
        speedY[i] = 0.022f + rng.nextFloat() * 0.022f
        sizeDp[i] = 5.4f + rng.nextFloat() * 3.8f
        alpha[i] = 0.30f + rng.nextFloat() * 0.24f
        swayAmp[i] = 0.036f + rng.nextFloat() * 0.040f
        swayFreq[i] = 1.15f + rng.nextFloat() * 0.90f
        phase[i] = rng.nextFloat() * TWO_PI
        rotationDeg[i] = rng.nextFloat() * 360f
        rotationSpeedDeg[i] = (if (rng.nextBoolean()) 1f else -1f) * (18f + rng.nextFloat() * 30f)
        tintVariant[i] = rng.nextInt(3)
      } else {
        speedY[i] = 0.020f + rng.nextFloat() * 0.026f
        sizeDp[i] = 1.45f + rng.nextFloat() * 2.0f
        alpha[i] = 0.34f + rng.nextFloat() * 0.30f
        swayAmp[i] = 0.014f + rng.nextFloat() * 0.022f
        swayFreq[i] = 0.65f + rng.nextFloat() * 0.65f
        phase[i] = rng.nextFloat() * TWO_PI
        tintVariant[i] = rng.nextInt(2)
      }
    }

    if (isSakura) {
      // Normalized delicate notched sakura petal silhouette centered near (0, 0).
      petalPath.apply {
        moveTo(0f, 0.95f)
        cubicTo(0.88f, 0.55f, 0.98f, -0.38f, 0.34f, -0.92f)
        lineTo(0f, -0.58f)
        lineTo(-0.34f, -0.92f)
        cubicTo(-0.98f, -0.38f, -0.88f, 0.55f, 0f, 0.95f)
        close()
      }
    }
  }

  fun step(dtSeconds: Float) {
    for (i in 0 until count) {
      y[i] += speedY[i] * dtSeconds
      phase[i] += swayFreq[i] * dtSeconds
      if (phase[i] >= TWO_PI) phase[i] -= TWO_PI
      if (isSakura) {
        rotationDeg[i] += rotationSpeedDeg[i] * dtSeconds
        if (rotationDeg[i] >= 360f) rotationDeg[i] -= 360f
        if (rotationDeg[i] < 0f) rotationDeg[i] += 360f
      }
      if (y[i] > 1.05f) {
        y[i] = -0.05f
        // Shift starting lane smoothly so repeats never feel rigidly cyclic.
        val nextX = x[i] + 0.37f
        x[i] = if (nextX >= 1f) nextX - 1f else nextX
      }
    }
  }
}

@Composable
fun SeasonalDrawerEffectOverlay(
  effect: SeasonalDrawerEffect,
  isActive: Boolean,
  modifier: Modifier = Modifier,
) {
  if (effect == SeasonalDrawerEffect.NONE) return

  val isLightSurface = MaterialTheme.colorScheme.surface.luminance() > 0.5f
  val pool =
    remember(effect) {
      when (effect) {
        SeasonalDrawerEffect.WINTER_SNOW ->
          SeasonalParticlePool(count = SNOW_PARTICLE_COUNT, isSakura = false, seed = 1225)
        SeasonalDrawerEffect.SPRING_SAKURA ->
          SeasonalParticlePool(count = SAKURA_PETAL_COUNT, isSakura = true, seed = 325)
        SeasonalDrawerEffect.NONE ->
          SeasonalParticlePool(count = 0, isSakura = false, seed = 0)
      }
    }

  val snowCoreColor = remember { Color.White }
  val snowHaloColor = remember(isLightSurface) {
    if (isLightSurface) Color(0xFF9EB5CC) else Color(0xFFEAF3FF)
  }
  val sakuraColors = remember(isLightSurface) {
    if (isLightSurface) {
      arrayOf(Color(0xFFF3B2C6), Color(0xFFF8CAD8), Color(0xFFEBA0B8))
    } else {
      arrayOf(Color(0xFFFFC7D8), Color(0xFFF9B1C7), Color(0xFFFFDCE6))
    }
  }

  var frameTick by remember(effect) { mutableLongStateOf(0L) }

  LaunchedEffect(effect, isActive) {
    if (!isActive) return@LaunchedEffect
    var lastFrameNanos = 0L
    while (true) {
      withFrameNanos { frameNanos ->
        if (lastFrameNanos != 0L) {
          val dt = ((frameNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0f, MAX_DELTA_SECONDS)
          pool.step(dt)
          frameTick = frameNanos
        }
        lastFrameNanos = frameNanos
      }
    }
  }

  Canvas(
    modifier =
      modifier
        .clipToBounds()
        .testTag(
          when (effect) {
            SeasonalDrawerEffect.WINTER_SNOW -> "seasonal_effect_snow"
            SeasonalDrawerEffect.SPRING_SAKURA -> "seasonal_effect_sakura"
            SeasonalDrawerEffect.NONE -> "seasonal_effect_none"
          },
        ),
  ) {
    // Read frameTick strictly inside DrawScope so only the Canvas redraws per frame.
    @Suppress("UNUSED_EXPRESSION")
    frameTick

    val w = size.width
    val h = size.height
    if (w <= 0f || h <= 0f) return@Canvas

    if (pool.isSakura) {
      for (i in 0 until pool.count) {
        val driftX = sin(pool.phase[i]) * pool.swayAmp[i] * w
        val drawX = pool.x[i] * w + driftX
        val drawY = pool.y[i] * h
        val scalePx = pool.sizeDp[i].dp.toPx() * 0.6f
        val petalColor = sakuraColors[pool.tintVariant[i]].copy(alpha = pool.alpha[i])
        val tiltX = 0.72f + 0.28f * sin(pool.phase[i] * 1.4f)
        val swayRotation = pool.rotationDeg[i] + sin(pool.phase[i]) * 18f

        withTransform({
          translate(left = drawX, top = drawY)
          rotate(degrees = swayRotation, pivot = Offset.Zero)
          scale(scaleX = scalePx * tiltX, scaleY = scalePx, pivot = Offset.Zero)
        }) {
          drawPath(path = pool.petalPath, color = petalColor)
        }
      }
    } else {
      for (i in 0 until pool.count) {
        val driftX = sin(pool.phase[i]) * pool.swayAmp[i] * w
        val drawX = pool.x[i] * w + driftX
        val drawY = pool.y[i] * h
        val radiusPx = pool.sizeDp[i].dp.toPx()
        val twinkle = 0.85f + 0.15f * sin(pool.phase[i] * 2f)
        val coreAlpha = (pool.alpha[i] * twinkle).coerceIn(0f, 1f)
        val center = Offset(drawX, drawY)

        if (isLightSurface) {
          drawCircle(
            color = snowHaloColor.copy(alpha = coreAlpha * 0.42f),
            radius = radiusPx * 1.25f,
            center = center,
          )
          drawCircle(
            color = snowCoreColor.copy(alpha = (coreAlpha * 1.1f).coerceAtMost(0.92f)),
            radius = radiusPx * 0.92f,
            center = center,
          )
        } else {
          drawCircle(
            color = snowHaloColor.copy(alpha = coreAlpha * 0.24f),
            radius = radiusPx * 1.45f,
            center = center,
          )
          drawCircle(
            color = snowCoreColor.copy(alpha = coreAlpha),
            radius = radiusPx,
            center = center,
          )
        }
      }
    }
  }
}
