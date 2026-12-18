/*
 * SPDX-FileCopyrightText: 2026 Fakhri Adi Saputra
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.zeroone.lockstudio

import android.graphics.Color as AndroidColor
import android.graphics.LinearGradient
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.graphics.Typeface
import kotlin.math.abs

/**
 * AGSL (Android Graphics Shading Language) procedural material shaders for ZeroOne Lock Studio.
 * All shaders execute on GPU at 120fps with zero per-frame bitmap allocations.
 */
object ZeroOneLockStudioShaders {

    // 1. Liquid Glass: frosted crystalline luminance + diagonal caustic wave + live gyro specular rim
    private const val LIQUID_GLASS_AGSL = """
        uniform float2 uSize;
        uniform float2 uTilt;
        uniform float4 uTint;
        uniform float4 uAccent;
        uniform float uOpacity;

        half4 main(float2 fragCoord) {
            float2 uv = fragCoord / max(uSize, float2(1.0, 1.0)) + 0.5;
            float2 p = uv * 2.0 - 1.0;

            // Directional specular reflection driven by device tilt
            float2 lightDir = normalize(float2(-0.55 + uTilt.x * 0.9, -0.75 + uTilt.y * 0.9));
            float sweep = dot(p, lightDir);
            float caustic = 0.5 + 0.5 * sin((uv.x * 5.2 + uv.y * 3.8 + uTilt.x * 1.4) * 3.14159);
            float rim = smoothstep(0.15, 0.95, abs(sweep));
            float spec = pow(clamp(1.0 - abs(sweep - 0.18), 0.0, 1.0), 4.2);

            // Subtle chromatic glass dispersion along the specular crest
            float3 baseCol = mix(uTint.rgb, float3(1.0), 0.44);
            float3 chroma = float3(
                mix(baseCol.r, 1.0, spec * 0.88),
                mix(baseCol.g, mix(1.0, uAccent.g, 0.55), caustic * 0.25 + spec * 0.55),
                mix(baseCol.b, mix(1.0, uAccent.b, 0.65), rim * 0.35 + spec * 0.75)
            );
            float glassAlpha = clamp((0.64 + 0.18 * rim + 0.22 * spec) * uOpacity, 0.42, 0.98);
            return half4(half3(chroma * glassAlpha), half(glassAlpha));
        }
    """

    // 2. Gyro Metallic Foil: brushed anisotropic titanium/chrome/gold with live gyro light sweep
    private const val GYRO_METALLIC_AGSL = """
        uniform float2 uSize;
        uniform float2 uTilt;
        uniform float4 uTint;
        uniform float4 uAccent;
        uniform float uOpacity;

        half4 main(float2 fragCoord) {
            float2 uv = fragCoord / max(uSize, float2(1.0, 1.0)) + 0.5;
            // Fine brushed grain along diagonal angle
            float grain = 0.92 + 0.08 * sin(fragCoord.y * 1.85 + fragCoord.x * 0.25);
            // Primary metallic specular band moving smoothly with phone tilt
            float diag = (uv.x * 0.82 + uv.y * 0.57) - (0.68 + uTilt.x * 0.55 + uTilt.y * 0.25);
            float band1 = exp(-diag * diag * 26.0);
            float band2 = exp(-(diag - 0.22) * (diag - 0.22) * 90.0) * 0.65;
            float darkTrough = smoothstep(0.0, 0.45, abs(diag + 0.14));

            float3 shadowTone = uTint.rgb * 0.52;
            float3 midTone = mix(uTint.rgb * 0.90, uAccent.rgb * 0.76, 0.25);
            float3 col = mix(shadowTone, midTone, darkTrough) * grain;
            col = mix(col, float3(1.0), clamp(band1 * 0.92 + band2, 0.0, 1.0));
            return half4(half3(col * uOpacity), half(uOpacity));
        }
    """

    // 3. Iridescent Prism: thin-film optical interference rainbow driven by tilt
    private const val IRIDESCENT_AGSL = """
        uniform float2 uSize;
        uniform float2 uTilt;
        uniform float4 uTint;
        uniform float4 uAccent;
        uniform float uOpacity;

        float3 spectral(float t) {
            return 0.55 + 0.45 * cos(6.28318 * (t + float3(0.0, 0.33, 0.67)));
        }

        half4 main(float2 fragCoord) {
            float2 uv = fragCoord / max(uSize, float2(1.0, 1.0)) + 0.5;
            float phase = uv.x * 0.65 + uv.y * 0.55 + uTilt.x * 0.42 - uTilt.y * 0.32;
            float3 rainbow = spectral(phase);
            float shimmer = pow(0.5 + 0.5 * cos((uv.x - uv.y + uTilt.x) * 8.0), 3.0);
            float3 col = mix(mix(uTint.rgb, rainbow, 0.68), float3(1.0), shimmer * 0.32);
            return half4(half3(col * uOpacity), half(uOpacity));
        }
    """

    // 4. Liquid Mercury Chrome: mirror-polished undulating chrome horizon reacting to gyro tilt
    private const val LIQUID_CHROME_AGSL = """
        uniform float2 uSize;
        uniform float2 uTilt;
        uniform float4 uTint;
        uniform float4 uAccent;
        uniform float uOpacity;

        half4 main(float2 fragCoord) {
            float2 uv = fragCoord / max(uSize, float2(1.0, 1.0)) + 0.5;
            float ripple = 0.055 * sin(uv.x * 9.0 + uTilt.x * 3.2) + 0.035 * cos(uv.y * 7.0 - uTilt.y * 2.5);
            float horizon = uv.y + ripple - (0.50 + uTilt.y * 0.28);
            float skyMask = smoothstep(-0.04, 0.04, -horizon);
            float3 sky = mix(float3(0.96, 0.98, 1.0), uAccent.rgb, clamp(uv.y * 1.1, 0.0, 0.55));
            float3 ground = mix(uTint.rgb * 0.26, uTint.rgb * 0.72, smoothstep(0.0, 0.42, horizon));
            float3 col = mix(ground, sky, skyMask);
            float ridge = exp(-horizon * horizon * 260.0);
            float glint = pow(clamp(1.0 - abs(uv.x - (0.5 + uTilt.x * 0.45)), 0.0, 1.0), 6.0);
            col = mix(col, float3(1.0), clamp(ridge * 0.95 + glint * 0.45, 0.0, 1.0));
            return half4(half3(col * uOpacity), half(uOpacity));
        }
    """

    // 5. Aurora Plasma Silk: live flowing northern-lights ribbons inside numerals
    private const val AURORA_SILK_AGSL = """
        uniform float2 uSize;
        uniform float2 uTilt;
        uniform float4 uTint;
        uniform float4 uAccent;
        uniform float uOpacity;
        uniform float uTime;

        half4 main(float2 fragCoord) {
            float2 uv = fragCoord / max(uSize, float2(1.0, 1.0)) + 0.5;
            float t = uTime * 1.15;
            float w1 = 0.5 + 0.5 * sin(uv.x * 4.2 + uv.y * 2.1 + t + uTilt.x * 2.0);
            float w2 = 0.5 + 0.5 * cos(uv.x * 2.8 - uv.y * 4.6 - t * 0.8 + uTilt.y * 1.8);
            float ribbon = smoothstep(0.25, 0.95, w1 * 0.6 + w2 * 0.4);
            float3 thirdCol = float3(uAccent.b, uTint.r, max(uAccent.g, 0.72));
            float3 col = mix(uTint.rgb, uAccent.rgb, w1);
            col = mix(col, thirdCol, w2 * 0.45);
            col = mix(col, float3(1.0), pow(ribbon, 3.0) * 0.35);
            return half4(half3(col * uOpacity), half(uOpacity));
        }
    """

    // 6. Frosted Acrylic Glass: VisionOS/HyperOS milky frosted bevel with soft key light
    private const val FROSTED_GLASS_AGSL = """
        uniform float2 uSize;
        uniform float2 uTilt;
        uniform float4 uTint;
        uniform float4 uAccent;
        uniform float uOpacity;

        half4 main(float2 fragCoord) {
            float2 uv = fragCoord / max(uSize, float2(1.0, 1.0)) + 0.5;
            float keyLight = clamp(1.0 - (uv.x * 0.65 + uv.y * 0.85) + uTilt.x * 0.25 + uTilt.y * 0.25, 0.0, 1.0);
            float noise = 0.96 + 0.04 * sin(fragCoord.x * 1.7 + fragCoord.y * 2.3);
            float3 milk = mix(uTint.rgb, float3(0.98, 0.99, 1.0), 0.60);
            float3 col = mix(milk * 0.84, float3(1.0), pow(keyLight, 2.2) * 0.65) * noise;
            col = mix(col, uAccent.rgb, (1.0 - keyLight) * 0.14);
            float a = clamp((0.72 + keyLight * 0.22) * uOpacity, 0.46, 0.98);
            return half4(half3(col * a), half(a));
        }
    """

    fun buildMaterialShader(
        material: Int,
        width: Float,
        height: Float,
        tiltX: Float,
        tiltY: Float,
        primaryArgb: Int,
        secondaryArgb: Int,
        opacity: Float,
        timeSec: Float = 0f,
    ): Shader? {
        val w = width.coerceAtLeast(1f)
        val h = height.coerceAtLeast(1f)
        return when (material) {
            LockStudioKeys.MATERIAL_LIQUID_GLASS -> createAgslShader(
                LIQUID_GLASS_AGSL, w, h, tiltX, tiltY, primaryArgb, secondaryArgb, opacity,
            )
            LockStudioKeys.MATERIAL_GYRO_METALLIC -> createAgslShader(
                GYRO_METALLIC_AGSL, w, h, tiltX, tiltY, primaryArgb, secondaryArgb, opacity,
            )
            LockStudioKeys.MATERIAL_IRIDESCENT -> createAgslShader(
                IRIDESCENT_AGSL, w, h, tiltX, tiltY, primaryArgb, secondaryArgb, opacity,
            )
            LockStudioKeys.MATERIAL_LIQUID_CHROME -> createAgslShader(
                LIQUID_CHROME_AGSL, w, h, tiltX, tiltY, primaryArgb, secondaryArgb, opacity,
            )
            LockStudioKeys.MATERIAL_AURORA_SILK -> createAgslShader(
                AURORA_SILK_AGSL, w, h, tiltX, tiltY, primaryArgb, secondaryArgb, opacity, timeSec,
            )
            LockStudioKeys.MATERIAL_FROSTED_GLASS -> createAgslShader(
                FROSTED_GLASS_AGSL, w, h, tiltX, tiltY, primaryArgb, secondaryArgb, opacity,
            )
            LockStudioKeys.MATERIAL_GRADIENT -> LinearGradient(
                -w * 0.45f, -h * 0.45f, w * 0.45f, h * 0.45f,
                applyAlpha(primaryArgb, opacity),
                applyAlpha(secondaryArgb, opacity),
                Shader.TileMode.CLAMP,
            )
            else -> null
        }
    }

    private fun createAgslShader(
        src: String,
        w: Float,
        h: Float,
        tiltX: Float,
        tiltY: Float,
        primaryArgb: Int,
        secondaryArgb: Int,
        opacity: Float,
        timeSec: Float? = null,
    ): Shader? = runCatching {
        RuntimeShader(src).apply {
            setFloatUniform("uSize", w, h)
            setFloatUniform("uTilt", tiltX, tiltY)
            setFloatUniform(
                "uTint",
                AndroidColor.red(primaryArgb) / 255f,
                AndroidColor.green(primaryArgb) / 255f,
                AndroidColor.blue(primaryArgb) / 255f,
                1f,
            )
            setFloatUniform(
                "uAccent",
                AndroidColor.red(secondaryArgb) / 255f,
                AndroidColor.green(secondaryArgb) / 255f,
                AndroidColor.blue(secondaryArgb) / 255f,
                1f,
            )
            setFloatUniform("uOpacity", opacity.coerceIn(0.15f, 1f))
            if (timeSec != null) {
                setFloatUniform("uTime", timeSec)
            }
        }
    }.getOrNull()

    private const val ALPHA_EDGE_FEATHER_AGSL = """
        uniform shader inputShader;
        uniform float uRadius;

        half4 main(float2 fragCoord) {
            half4 center = inputShader.eval(fragCoord);
            float cA = float(center.a);
            if (cA <= 0.004 || uRadius <= 0.4) {
                return center;
            }
            float r = uRadius;
            float d = r * 0.7071;
            float a = cA * 2.0;
            a += float(inputShader.eval(fragCoord + float2( r,  0.0)).a);
            a += float(inputShader.eval(fragCoord + float2(-r,  0.0)).a);
            a += float(inputShader.eval(fragCoord + float2(0.0,  r )).a);
            a += float(inputShader.eval(fragCoord + float2(0.0, -r )).a);
            a += float(inputShader.eval(fragCoord + float2( d,   d )).a);
            a += float(inputShader.eval(fragCoord + float2(-d,   d )).a);
            a += float(inputShader.eval(fragCoord + float2( d,  -d )).a);
            a += float(inputShader.eval(fragCoord + float2(-d,  -d )).a);
            float avgA = a * 0.1;
            float newA = min(cA, avgA);
            float scale = newA / max(cA, 0.004);
            return half4(half3(float3(center.rgb) * scale), half(newA));
        }
    """

    /**
     * Softens only the alpha cutout edge while keeping 100% of interior subject RGB pixels
     * razor-sharp (unlike RenderEffect.createBlurEffect, which blurs the entire subject).
     */
    fun createAlphaEdgeFeatherEffect(featherPx: Float): RenderEffect? {
        if (featherPx < 0.5f) return null
        return runCatching {
            val shader = RuntimeShader(ALPHA_EDGE_FEATHER_AGSL).apply {
                setFloatUniform("uRadius", (featherPx * 0.65f).coerceIn(0.5f, 10f))
            }
            RenderEffect.createRuntimeShaderEffect(shader, "inputShader")
        }.getOrNull()
    }

    fun applyAlpha(argb: Int, alphaFraction: Float): Int {
        val a = (AndroidColor.alpha(argb) * alphaFraction.coerceIn(0f, 1f)).toInt().coerceIn(0, 255)
        return AndroidColor.argb(a, AndroidColor.red(argb), AndroidColor.green(argb), AndroidColor.blue(argb))
    }

    fun resolveTypeface(fontFamily: Int, weight: Int, slantDeg: Float): Typeface {
        val base = when (fontFamily) {
            LockStudioKeys.FONT_SERIF -> Typeface.SERIF
            LockStudioKeys.FONT_CONDENSED -> Typeface.create("sans-serif-condensed", Typeface.NORMAL)
            LockStudioKeys.FONT_MONO -> Typeface.MONOSPACE
            LockStudioKeys.FONT_GEOMETRIC -> Typeface.create("sans-serif-medium", Typeface.NORMAL)
            LockStudioKeys.FONT_SLAB -> Typeface.create("serif", Typeface.BOLD)
            LockStudioKeys.FONT_CURSIVE -> Typeface.create("cursive", Typeface.NORMAL)
            else -> Typeface.SANS_SERIF
        }
        val italic = abs(slantDeg) >= 6f && slantDeg > 0f
        return Typeface.create(base, weight.coerceIn(100, 900), italic)
    }
}
