/*
 * SPDX-FileCopyrightText: 2026 Fakhri Adi Saputra
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.zeroone.lockstudio

import android.graphics.Color as AndroidColor
import android.graphics.LinearGradient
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
            float2 uv = fragCoord / max(uSize, float2(1.0, 1.0));
            float2 p = uv * 2.0 - 1.0;

            // Directional specular reflection driven by device tilt
            float2 lightDir = normalize(float2(-0.55 + uTilt.x * 0.9, -0.75 + uTilt.y * 0.9));
            float sweep = dot(p, lightDir);
            float caustic = 0.5 + 0.5 * sin((uv.x * 5.2 + uv.y * 3.8 + uTilt.x * 1.4) * 3.14159);
            float rim = smoothstep(0.15, 0.95, abs(sweep));
            float spec = pow(clamp(1.0 - abs(sweep - 0.18), 0.0, 1.0), 5.0);

            // Subtle chromatic glass dispersion along the specular crest
            float3 baseCol = mix(uTint.rgb, float3(1.0), 0.32);
            float3 chroma = float3(
                mix(baseCol.r, 1.0, spec * 0.85),
                mix(baseCol.g, uAccent.g, caustic * 0.25 + spec * 0.55),
                mix(baseCol.b, uAccent.b, rim * 0.35 + spec * 0.75)
            );
            float glassAlpha = clamp((0.46 + 0.24 * rim + 0.28 * spec) * uOpacity, 0.18, 0.96);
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
            float2 uv = fragCoord / max(uSize, float2(1.0, 1.0));
            // Fine brushed grain along diagonal angle
            float grain = 0.92 + 0.08 * sin(fragCoord.y * 1.85 + fragCoord.x * 0.25);
            // Primary metallic specular band moving smoothly with phone tilt
            float diag = (uv.x * 0.82 + uv.y * 0.57) - (0.48 + uTilt.x * 0.55 + uTilt.y * 0.25);
            float band1 = exp(-diag * diag * 26.0);
            float band2 = exp(-(diag - 0.22) * (diag - 0.22) * 90.0) * 0.65;
            float darkTrough = smoothstep(0.0, 0.45, abs(diag + 0.14));

            float3 shadowTone = uTint.rgb * 0.46;
            float3 midTone = mix(uTint.rgb * 0.88, uAccent.rgb * 0.72, 0.25);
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
            float2 uv = fragCoord / max(uSize, float2(1.0, 1.0));
            float phase = uv.x * 0.65 + uv.y * 0.55 + uTilt.x * 0.42 - uTilt.y * 0.32;
            float3 rainbow = spectral(phase);
            float shimmer = pow(0.5 + 0.5 * cos((uv.x - uv.y + uTilt.x) * 8.0), 3.0);
            float3 col = mix(mix(uTint.rgb, rainbow, 0.68), float3(1.0), shimmer * 0.32);
            return half4(half3(col * uOpacity), half(uOpacity));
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
            LockStudioKeys.MATERIAL_GRADIENT -> LinearGradient(
                0f, 0f, w * 0.85f, h,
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
        }
    }.getOrNull()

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
