package com.gurkhafury.app.ui.theme

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.luminance
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Soft living background, drawn on the GPU behind every screen. Layers, bottom to top:
 *  1. base colour  2. mesh gradient (drifting colour blobs)  3. aurora light waves (AGSL shader, Android 13+)
 *  4. bokeh dust   5. bottom glow  6. vignette.
 * All motion is read inside the draw phase, so nothing recomposes while it animates.
 */
@Composable
fun AmbientBackground(modifier: Modifier = Modifier) {
  val cs = MaterialTheme.colorScheme
  val dark = cs.surface.luminance() < 0.5f
  val time = remember { mutableFloatStateOf(0f) }
  LaunchedEffect(Unit) { while (true) withFrameNanos { time.floatValue = it / 1_000_000_000f } }
  val shader = remember { if (Build.VERSION.SDK_INT >= 33) runCatching { RuntimeShader(AURORA) }.getOrNull() else null }
  val aurora = remember(shader) { shader?.let { ShaderBrush(it) } }
  val c1 = cs.primary; val c2 = cs.tertiary; val c3 = cs.secondary; val c4 = cs.primaryContainer; val base = cs.surface

  Canvas(modifier.fillMaxSize()) {
    val t = time.floatValue
    val w = size.width; val h = size.height; val m = max(w, h)
    drawRect(base)

    // 2. mesh gradient: five wide, soft blobs on slow Lissajous paths
    val a = if (dark) 0.40f else 0.26f
    val blobs = listOf(
      Triple(c1, floatArrayOf(0.13f, 0.17f, 0.0f), floatArrayOf(0.35f, 0.25f)),
      Triple(c2, floatArrayOf(0.11f, 0.09f, 1.9f), floatArrayOf(0.40f, 0.30f)),
      Triple(c3, floatArrayOf(0.16f, 0.12f, 3.7f), floatArrayOf(0.30f, 0.35f)),
      Triple(c4, floatArrayOf(0.08f, 0.14f, 5.1f), floatArrayOf(0.45f, 0.28f)),
      Triple(c1, floatArrayOf(0.10f, 0.07f, 2.8f), floatArrayOf(0.25f, 0.40f)),
    )
    blobs.forEach { (color, f, amp) ->
      val cx = w * (0.5f + amp[0] * sin(t * f[0] + f[2]))
      val cy = h * (0.5f + amp[1] * cos(t * f[1] + f[2] * 1.3f))
      drawRect(Brush.radialGradient(listOf(color.copy(alpha = a), Color.Transparent), Offset(cx, cy), m * 0.62f))
    }

    // 3. aurora ribbons (GPU shader)
    if (shader != null && aurora != null) {
      shader.setFloatUniform("res", w, h)
      shader.setFloatUniform("time", t)
      shader.setFloatUniform("k", if (dark) 1f else 0.5f)
      shader.setFloatUniform("c1", c1.red, c1.green, c1.blue)
      shader.setFloatUniform("c2", c2.red, c2.green, c2.blue)
      shader.setFloatUniform("c3", c3.red, c3.green, c3.blue)
      drawRect(aurora)
    }

    // 4. bokeh dust: small translucent discs drifting upward at different speeds (parallax)
    for (i in 0 until 14) {
      val seed = i * 12.9898f
      val sp = 0.012f + (i % 5) * 0.006f
      val x = w * ((sin(seed) * 0.5f + 0.5f) + 0.03f * sin(t * 0.2f + i))
      val y = h * (1f - ((t * sp + (sin(seed * 3.1f) * 0.5f + 0.5f)) % 1f))
      val r = m * (0.006f + (i % 4) * 0.004f)
      drawCircle((if (i % 2 == 0) c1 else c2).copy(alpha = if (dark) 0.14f else 0.10f), r, Offset(x, y))
    }

    // 5. bottom glow, 6. vignette
    drawRect(Brush.verticalGradient(listOf(Color.Transparent, c1.copy(alpha = if (dark) 0.10f else 0.07f)), startY = h * 0.6f, endY = h))
    drawRect(Brush.radialGradient(listOf(Color.Transparent, Color.Black.copy(alpha = if (dark) 0.40f else 0.08f)), Offset(w / 2, h / 2), m * 0.85f))
  }
}

private const val AURORA = """
uniform float2 res;
uniform float time;
uniform float k;
uniform float3 c1;
uniform float3 c2;
uniform float3 c3;
half4 main(float2 fc) {
  float2 uv = fc / res;
  float asp = res.x / res.y;
  float t = time * 0.12;
  float w1 = sin(uv.x * 3.2 + t * 2.1) * 0.10 + sin(uv.x * 6.5 - t * 1.4) * 0.04;
  float w2 = sin(uv.x * 2.4 - t * 1.7 + 1.7) * 0.12 + sin(uv.x * 5.1 + t * 1.1) * 0.05;
  float b1 = 1.0 - smoothstep(0.0, 0.26, abs(uv.y - 0.28 - w1));
  float b2 = 1.0 - smoothstep(0.0, 0.30, abs(uv.y - 0.68 - w2));
  float3 col = c1 * b1 * 0.55 + c2 * b2 * 0.50;
  float2 g = (uv - float2(0.78 + 0.06 * sin(t * 1.3), 0.12 + 0.05 * cos(t * 1.1))) * float2(asp, 1.0);
  col += c3 * (1.0 - smoothstep(0.0, 0.75, length(g))) * 0.30;
  col = col * k;
  float n = fract(sin(dot(fc, float2(12.9898, 78.233))) * 43758.5453);
  float lit = max(col.r, max(col.g, col.b));
  col += (n - 0.5) * 0.02 * step(0.02, lit);
  float a = clamp(max(col.r, max(col.g, col.b)), 0.0, 1.0);
  return half4(half3(clamp(col, 0.0, 1.0)), half(a));
}
"""
