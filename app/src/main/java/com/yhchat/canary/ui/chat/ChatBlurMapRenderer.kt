package com.yhchat.canary.ui.chat

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeProgressive
import kotlin.math.hypot
import kotlin.math.max

private const val Vertical = "float blurMap(float2 uv, float time) { return uv.y; }"
private const val Horizontal = "float blurMap(float2 uv, float time) { return uv.x; }"
private const val Linear = """
float blurMap(float2 uv, float time) {
    float span = max(dot(abs(mapDirection), mapSize), 0.00001);
    return 0.5 + dot((uv - 0.5) * mapSize, mapDirection) / span;
}
"""
private const val Radial = """
float blurMap(float2 uv, float time) {
    float2 farthest = max(mapCenter, 1.0 - mapCenter) * mapSize;
    return length((uv - mapCenter) * mapSize) / length(farthest);
}
"""

private const val MapUniforms = """
uniform float2 mapSize;
uniform float2 mapCenter;
uniform float2 mapDirection;
uniform float2 mapRange;
uniform float mapReverse;
uniform float mapTime;
"""

// Start and end locate the clear and fully blurred stops in normalized coordinates.
private const val MapIntensity = """
float mapIntensity(float2 p) {
    float t = clamp(blurMap(clamp(p / mapSize, 0.0, 1.0), mapTime), 0.0, 1.0);
    float width = mapRange.y - mapRange.x;
    float amount = abs(width) < 0.00001 ? step(mapRange.x, t) : clamp((t - mapRange.x) / width, 0.0, 1.0);
    return mapReverse > 0.5 ? 1.0 - amount : amount;
}
"""

private const val MaskMain = "half4 main(float2 p) { return half4(half(mapIntensity(p))); }"

// Two separable passes. Each pixel samples the wallpaper at offsets scaled by its own blur radius.
private const val WallpaperMain = """
uniform shader wallpaper;
uniform float2 blurStep;
half4 main(float2 p) {
    float2 delta = blurStep * mapIntensity(p);
    half4 sum = wallpaper.eval(p) * 0.199676;
    if (dot(delta, delta) < 0.00001) return wallpaper.eval(p);
    for (int i = 1; i <= 6; ++i) {
        float2 offset = float(i) * delta;
        float weight = 0.199676 * exp(-0.125 * float(i * i));
        float2 lo = float2(0.5);
        float2 hi = mapSize - lo;
        sum += half(weight) * (wallpaper.eval(clamp(p + offset, lo, hi)) +
                               wallpaper.eval(clamp(p - offset, lo, hi)));
    }
    return sum;
}
"""

private fun program(source: String, main: String) = "$MapUniforms\n$source\n$MapIntensity\n$main"

/** Returns the platform compiler diagnostic, or null if both rendering contexts accept the source. */
fun validateBlurMapSource(source: String): String? {
    if (Build.VERSION.SDK_INT < 33) return "AGSL requires Android 13 or newer."
    return try {
        RuntimeShader(program(source, MaskMain))
        RuntimeShader(program(source, WallpaperMain))
        null
    } catch (error: IllegalArgumentException) {
        error.message ?: "Invalid blurMap shader."
    }
}

private fun ChatBlurMap.functionSource() = when (mode) {
    "shader" -> source
    "linear" -> Linear
    "horizontal" -> Horizontal
    "radial" -> Radial
    else -> Vertical
}

@Composable
private fun rememberMapTime(animated: Boolean): FloatState {
    val time = remember(animated) { mutableFloatStateOf(0f) }
    if (animated) LaunchedEffect(time) {
        val start = withFrameNanos { it }
        while (true) withFrameNanos { now -> time.floatValue = (now - start) / 1_000_000_000f }
    }
    return time
}

private fun ChatBlurMap.direction(): Offset {
    val radians = Math.toRadians(angle.toDouble())
    return Offset(kotlin.math.cos(radians).toFloat(), kotlin.math.sin(radians).toFloat())
}

@RequiresApi(33)
private fun RuntimeShader.configure(map: ChatBlurMap, size: Size, time: Float, reverse: Boolean) {
    setFloatUniform("mapSize", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
    val direction = map.direction()
    setFloatUniform("mapDirection", direction.x, direction.y)
    setFloatUniform("mapCenter", map.centerX.chatEffectFraction(.5f), map.centerY.chatEffectFraction(.5f))
    val start = if (map.mode == "shader") 0f else map.start.chatEffectFraction(0f)
    val end = if (map.mode == "shader") 1f else map.end.chatEffectFraction(1f)
    setFloatUniform("mapRange", start, end)
    setFloatUniform("mapTime", time)
    setFloatUniform("mapReverse", if (reverse) 1f else 0f)
}

private fun gradientMask(map: ChatBlurMap, reverse: Boolean): ShaderBrush = object : ShaderBrush() {
    override fun createShader(size: Size): Shader {
        val start = map.start.chatEffectFraction(0f)
        val end = map.end.chatEffectFraction(1f)
        val low = minOf(start, end).coerceAtMost(0.99999f)
        val high = maxOf(start, end).coerceAtLeast(low + 0.00001f).coerceAtMost(1f)
        val inverted = (end < start) != reverse
        val stops = arrayOf(low to if (inverted) Color.Black else Color.Transparent,
            high to if (inverted) Color.Transparent else Color.Black)
        val brush = when (map.mode) {
            "radial" -> {
                val x = size.width * map.centerX.chatEffectFraction(.5f)
                val y = size.height * map.centerY.chatEffectFraction(.5f)
                val radius = hypot(max(x, size.width - x), max(y, size.height - y)).coerceAtLeast(1f)
                Brush.radialGradient(*stops, center = Offset(x, y), radius = radius)
            }
            "linear" -> {
                val direction = map.direction()
                val span = kotlin.math.abs(direction.x) * size.width + kotlin.math.abs(direction.y) * size.height
                val halfAxis = direction * (span.coerceAtLeast(0.00001f) / 2f)
                val center = Offset(size.width / 2f, size.height / 2f)
                Brush.linearGradient(*stops, start = center - halfAxis, end = center + halfAxis)
            }
            "horizontal" -> Brush.horizontalGradient(*stops)
            else -> Brush.verticalGradient(*stops)
        }
        return (brush as ShaderBrush).createShader(size)
    }
}

@Composable
fun rememberMappedHaze(map: ChatBlurMap, enabled: Boolean, reverse: Boolean = false): State<HazeProgressive?> {
    if (!enabled || map.mode == "legacy") return rememberUpdatedState(null)
    val shader = if (map.mode == "shader" && Build.VERSION.SDK_INT >= 33) remember(map.source) {
        try { RuntimeShader(program(map.source, MaskMain)) } catch (_: IllegalArgumentException) { null }
    } else null
    if (shader == null || Build.VERSION.SDK_INT < 33) {
        val mask = remember(map, reverse) { HazeProgressive.Brush(gradientMask(map, reverse)) }
        return rememberUpdatedState(mask)
    }
    val clock = rememberMapTime(true)
    // The Haze node observes this state in its effect block, so animation invalidates only that node.
    return remember(map, reverse, shader, clock) {
        derivedStateOf {
            val time = clock.floatValue
            HazeProgressive.Brush(object : ShaderBrush() {
                override fun createShader(size: Size): Shader {
                    shader.configure(map, size, time, reverse)
                    return shader
                }
            })
        }
    }
}

@Composable
fun Modifier.mappedWallpaperBlur(map: ChatBlurMap, radius: Float, reverse: Boolean): Modifier {
    if (Build.VERSION.SDK_INT < 33 || map.mode == "legacy" || !radius.isFinite() || radius <= 0f) return this
    val source = map.functionSource()
    val (shader, valid) = remember(source) {
        try {
            RuntimeShader(program(source, WallpaperMain)) to true
        } catch (_: IllegalArgumentException) {
            RuntimeShader(program(Vertical, WallpaperMain)) to false
        }
    }
    val time = rememberMapTime(valid && map.mode == "shader")
    return graphicsLayer {
        if (size.isEmpty()) {
            renderEffect = null
        } else {
            val step = radius.coerceAtMost(60f).dp.toPx() / 6f
            shader.configure(map, size, time.floatValue, reverse)
            // Each effect captures the current uniforms when created, including the pass direction.
            shader.setFloatUniform("blurStep", step, 0f)
            val x = RenderEffect.createRuntimeShaderEffect(shader, "wallpaper")
            shader.setFloatUniform("blurStep", 0f, step)
            val y = RenderEffect.createRuntimeShaderEffect(shader, "wallpaper")
            renderEffect = RenderEffect.createChainEffect(y, x).asComposeRenderEffect()
        }
    }
}
