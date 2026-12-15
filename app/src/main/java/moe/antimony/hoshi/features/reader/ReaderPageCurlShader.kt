package moe.antimony.hoshi.features.reader

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import androidx.annotation.RequiresApi
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.layer.GraphicsLayer

/**
 * One sheet, one sampler. Going forward we bend the snapshot. Going back we
 * sample the full destination layer directly, so there's no second readback.
 */
@RequiresApi(33)
internal class ReaderPageCurlShader(
    private val geometry: ReaderCurlGeometry,
    private val incoming: GraphicsLayer?,
    snapshot: Bitmap,
    paper: Int,
) {
    private val shader = RuntimeShader(PAGE_CURL)
    private val paint = Paint()
    private val radius get() = geometry.radius.coerceAtLeast(.5f)

    init {
        shader.setFloatUniform("size", geometry.width, geometry.height)
        shader.setColorUniform("paper", paper)
        if (incoming == null) {
            val texture = BitmapShader(snapshot, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            texture.setLocalMatrix(Matrix().apply {
                setScale(geometry.width / snapshot.width, geometry.height / snapshot.height)
            })
            texture.setFilterMode(BitmapShader.FILTER_MODE_LINEAR)
            shader.setInputShader("page", texture)
            paint.shader = shader
        }
    }

    fun update() {
        shader.setFloatUniform("fold", geometry.nx, geometry.ny, geometry.axis, radius)
        incoming?.renderEffect = RenderEffect.createRuntimeShaderEffect(shader, "page").asComposeRenderEffect()
    }

    fun drawSnapshot(canvas: Canvas) {
        // Skip the fully transparent columns beyond the roll and its shadow.
        // Use the widest end of the tilted fold, with one pixel for rounding.
        val nx = geometry.nx
        val limit = geometry.axis + shadowExtent * radius - minOf(0f, geometry.ny * geometry.height)
        val left = if (nx < 0f) maxOf(0f, limit / nx - 1f) else 0f
        val right = if (nx > 0f) minOf(geometry.width, limit / nx + 1f) else geometry.width
        if (right > left) canvas.drawRect(left, 0f, right, geometry.height, paint)
    }

    fun release() {
        incoming?.renderEffect = null
    }
}

private const val shadowExtent = 1.45f

// Cylindrical paper model inspired by the Fushi reader. Resolve the visible
// surface in paper coordinates before sampling, including the mirrored ink.
// The output is premultiplied so the exposed region can shadow the page below.
private const val PAGE_CURL = """
uniform shader page;
layout(color) uniform half4 paper;
uniform float2 size;
uniform float4 fold;

float beyond(float2 uv) {
    float2 delta = max(-uv, uv - size);
    return max(delta.x, delta.y);
}

half3 ink(float2 uv) {
    half4 pixel = page.eval(clamp(uv, float2(0.5), size - 0.5));
    return pixel.rgb + (1.0 - pixel.a) * paper.rgb;
}

// Project the last point of paper along this strip. Near either end the
// sheet runs out before the cylinder reaches its crest at pi/2.
half4 castShadow(float2 p, float2 normal, float dist, float radius) {
    float2 toEdge = mix(p, size - p, step(float2(0.0), normal));
    float2 run = toEdge / max(abs(normal), float2(0.00001));
    float angle = min(1.57079633, (dist + min(run.x, run.y)) / radius);
    float gap = max(0.0, dist / radius - sin(angle));
    // The cast shadow is broader on an upright roll than on a steep corner.
    float reach = mix(0.45, 0.27, normal.x * normal.x);
    float shade = max(0.0, 1.0 - gap / reach);
    return half4(0.0, 0.0, 0.0, 0.16 * shade * shade * smoothstep(0.0, 0.8, angle));
}

half4 main(float2 p) {
    float2 normal = fold.xy;
    float dist = dot(p, normal) - fold.z;
    float radius = fold.w;
    if (dist >= $shadowExtent * radius) return half4(0.0);
    if (dist > radius) return castShadow(p, normal, dist, radius);

    float ratio = clamp(dist / radius, 0.0, 1.0);
    float arc = dist <= 0.0 ? dist : radius * asin(ratio);
    float2 back = p + normal * (3.14159265 * radius - arc - dist);
    float margin = beyond(back);
    if (margin <= 0.0) {
        float falloff = ratio * ratio * ratio;
        float light = 0.996 - 0.035 * falloff * falloff;
        return half4(mix(ink(back), paper.rgb, 0.78) * light, 1.0);
    }

    float2 front = p + normal * (arc - dist);
    if (beyond(front) > 0.0) return castShadow(p, normal, dist, radius);

    // The flap casts a narrower, lighter shadow on its own face as it
    // tilts. Taper its width with the cylinder tangent at the two ends.
    float projection = normal.x * normal.x;
    float width = 0.40 * radius * projection * sqrt(1.0 - ratio * ratio);
    float shade = max(0.0, 1.0 - margin / max(0.5, width));
    float light = 1.0 - 0.018 * ratio * ratio * projection;
    return half4(ink(front) * light * (1.0 - 0.15 * projection * shade * shade), 1.0);
}
"""
