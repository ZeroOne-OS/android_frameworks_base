/*
 * Copyright (C) 2026 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.server.theming;

import android.annotation.Hide;
import android.annotation.NonNull;
import android.annotation.Nullable;
import android.content.theming.ThemeStyle;

import com.android.internal.annotations.VisibleForTesting;
import com.android.systemui.monet.ColorScheme;

import java.util.List;

/**
 * Adjustments the user makes on top of the generated palettes.
 *
 * @param luminanceFactor Multiplier of the palette luminance.
 * @param chromaFactor    Multiplier of the palette chroma.
 * @param wholePalette    Whether the factors also change the secondary palettes.
 * @param tintBackground  Whether the factors also change the neutral palettes.
 * @param backgroundSeed  Seed color of the neutral palettes, or {@code null} to use the theme's.
 */
@Hide
@VisibleForTesting(visibility = VisibleForTesting.Visibility.PACKAGE)
public record ThemeTuning(
        float luminanceFactor,
        float chromaFactor,
        boolean wholePalette,
        boolean tintBackground,
        @Nullable Integer backgroundSeed
) {
    static final ThemeTuning DEFAULT = new ThemeTuning(1f, 1f, false, false, null);

    // Limits of the sliders that write these values.
    private static final float MIN_FACTOR = 0.5f;
    private static final float MAX_LUMINANCE = 1.5f;
    private static final float MAX_CHROMA = 2f;

    public ThemeTuning {
        luminanceFactor = sanitize(luminanceFactor, MAX_LUMINANCE);
        chromaFactor = sanitize(chromaFactor, MAX_CHROMA);
    }

    private static float sanitize(float factor, float max) {
        if (!Float.isFinite(factor) || factor <= 0f) return 1f;
        return Math.max(MIN_FACTOR, Math.min(max, factor));
    }

    @NonNull
    ColorScheme createScheme(@NonNull List<Integer> seeds, boolean isDark,
            @ThemeStyle.Type int style, float contrast, @NonNull ThemeConfig config) {
        return new ColorScheme(seeds, isDark, style, contrast, config.specVersion(),
                config.platform(), luminanceFactor, chromaFactor, wholePalette, tintBackground,
                backgroundSeed);
    }
}
