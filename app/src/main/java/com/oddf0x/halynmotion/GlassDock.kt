package com.oddf0x.halynmotion

import android.app.WallpaperManager
import android.graphics.Canvas
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.RuntimeShader
import kotlin.math.min

internal object GlassDock {
    const val ENABLED = "home_glass_dock"
    const val WIDTH = "home_glass_dock_width"
    const val GAP = "home_glass_dock_gap"
    const val LENS = "home_glass_dock_lens"
    const val DIAGNOSTICS = "halyn_dock_diagnostics"
    const val SCOPE = "wallpaper_scope"
    fun allowed(sdk: Int, flags: Int, locked: Boolean, awake: Boolean): Boolean =
        sdk >= 34 && flags == WallpaperManager.FLAG_SYSTEM && !locked && awake
}

/** The only shader input is HALYN's own already-composed wallpaper. */
internal class GlassDockRenderer {
    private val node by lazy { RenderNode("HALYN refractive dock") }
    private var shader: RuntimeShader? = null
    private var previous: Parameters? = null
    private var unavailable = false

    private data class Parameters(val w: Int, val h: Int, val x: Float, val y: Float,
                                  val a: Float, val r: Float, val strength: Float)

    fun draw(target: Canvas, viewport: RectF?, width: Int, gap: Int, strength: Int,
             compose: (Canvas) -> Unit) {
        if (viewport == null || !target.isHardwareAccelerated || unavailable ||
            target.width < 2 || target.height < 2) {
            if (previous != null) { node.discardDisplayList(); previous = null }
            compose(target)
            return
        }
        val radius = min(viewport.width() * .087f, viewport.height() * .052f)
        val p = Parameters(target.width, target.height, viewport.centerX(),
            viewport.bottom - viewport.height() * gap.coerceIn(2, 12) / 100f - radius,
            viewport.width() * width.coerceIn(60, 94) / 200f, radius,
            strength.coerceIn(10, 100) / 100f)
        try {
            if (p != previous) {
                val glass = shader ?: RuntimeShader(OPTICS).also { shader = it }
                glass.setFloatUniform("extent", p.w.toFloat(), p.h.toFloat())
                glass.setFloatUniform("dock", p.x, p.y, p.a, p.r)
                glass.setFloatUniform("power", p.strength)
                node.setPosition(0, 0, p.w, p.h)
                node.setRenderEffect(RenderEffect.createRuntimeShaderEffect(glass, "scene"))
                previous = p
            }
        } catch (_: RuntimeException) {
            // Unsupported hardware: preserve the original wallpaper rather than showing a fake dock.
            unavailable = true
            compose(target)
            return
        }
        val recorded = node.beginRecording(p.w, p.h)
        try { compose(recorded) } finally { node.endRecording() }
        target.drawRenderNode(node)
    }

    companion object {
        private const val OPTICS = """
uniform shader scene;
uniform float2 extent;
uniform float4 dock;
uniform float power;
float2 safeUV(float2 p) { return clamp(p, float2(0.5), extent - float2(0.5)); }
float capsule(float2 d, float span, float r) {
    return length(float2(max(abs(d.x)-span,0.0),d.y))-r;
}
half4 main(float2 p) {
    half4 bg = scene.eval(p);
    float2 d = p - dock.xy;
    float r = max(1.0, dock.w);
    float span = max(0.0, dock.z - r);
    float sd = capsule(d, span, r);
    if (sd > r * 0.28) return bg;
    float shadowD = capsule(d-float2(0.0,r*0.06),span,r);
    half3 outside = bg.rgb * half(1.0-0.20*(1.0-smoothstep(0.0,r*0.22,shadowD)));
    if (sd > 1.0) return half4(outside,bg.a);
    float2 radial = float2(d.x-clamp(d.x,-span,span),d.y);
    float2 normal = radial / max(0.001,length(radial));
    float bevel = 1.0-smoothstep(0.0,r*0.48,max(0.0,-sd));
    float2 refracted = p - normal*r*(0.05+0.30*power)*bevel*bevel - float2(0.0,d.y*0.055);
    float2 fringe = normal*r*0.022*bevel*power;
    half3 glass = half3(scene.eval(safeUV(refracted-fringe)).r,
                       scene.eval(safeUV(refracted)).g,
                       scene.eval(safeUV(refracted+fringe)).b);
    half luma = dot(glass,half3(0.21,0.72,0.07));
    glass = mix(glass * half(0.88),half3(0.44,0.48,0.55),half(0.11));
    float rim = 1.0-smoothstep(0.6,max(1.9,r*0.048),abs(sd+0.70));
    float light = 0.26+0.52*max(0.0,dot(normal,float2(-0.45,-0.89)));
    half shine = half((rim*light + bevel*max(0.0,-normal.y)*0.07)*(1.0-float(luma)*0.42));
    glass = mix(glass,half3(0.94,0.97,1.0),shine);
    return half4(mix(outside,glass,half(1.0-smoothstep(-0.75,0.85,sd))),bg.a);
}
"""
    }
}
