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
import android.text.TextUtils;
import android.util.Slog;

import com.android.internal.annotations.VisibleForTesting;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * The part of the user's theme that is not generated from seed colors: the overlay packages
 * picked for fonts, icons and shapes, and the adjustments of the generated palettes.
 *
 * @param tuning          Adjustments of the generated palettes.
 * @param overlayPackages Selected overlay package of each category. A category without an entry
 *                        uses the default look.
 */
@Hide
@VisibleForTesting(visibility = VisibleForTesting.Visibility.PACKAGE)
public record ThemeCustomizations(
        @NonNull ThemeTuning tuning,
        @NonNull Map<String, String> overlayPackages
) {
    private static final String TAG = "ThemeCustomizations";

    private static final String KEY_PREFIX = "android.theme.customization.";
    private static final String KEY_LUMINANCE_FACTOR = KEY_PREFIX + "luminance_factor";
    private static final String KEY_CHROMA_FACTOR = KEY_PREFIX + "chroma_factor";
    private static final String KEY_WHOLE_PALETTE = KEY_PREFIX + "whole_palette";
    private static final String KEY_TINT_BACKGROUND = KEY_PREFIX + "tint_background";
    private static final String KEY_BACKGROUND_COLOR = KEY_PREFIX + "bg_color";

    private static final String PACKAGE_ANDROID = "android";
    private static final String PACKAGE_SYSTEMUI = "com.android.systemui";
    private static final String PACKAGE_SETTINGS = "com.android.settings";
    static final String PACKAGE_LAUNCHER = "com.android.launcher3";
    static final String PACKAGE_THEME_PICKER = "com.android.wallpaper";

    /** Overlay categories the user can pick a package for, by the package they target. */
    static final Map<String, Set<String>> CATEGORIES_BY_TARGET = Map.of(
            PACKAGE_ANDROID, Set.of(KEY_PREFIX + "font", KEY_PREFIX + "adaptive_icon_shape",
                    KEY_PREFIX + "icon_pack.android"),
            PACKAGE_SYSTEMUI, Set.of(KEY_PREFIX + "icon_pack.systemui",
                    KEY_PREFIX + "battery_style"),
            PACKAGE_SETTINGS, Set.of(KEY_PREFIX + "icon_pack.settings"),
            PACKAGE_LAUNCHER, Set.of(KEY_PREFIX + "icon_pack.launcher"),
            PACKAGE_THEME_PICKER, Set.of(KEY_PREFIX + "icon_pack.themepicker"));

    static final ThemeCustomizations DEFAULT =
            new ThemeCustomizations(ThemeTuning.DEFAULT, Map.of());

    /** Parses the theme setting. Anything missing or malformed falls back to the default look. */
    @NonNull
    static ThemeCustomizations fromJson(@Nullable String jsonString) {
        if (TextUtils.isEmpty(jsonString)) return DEFAULT;

        final JSONObject json;
        try {
            json = new JSONObject(jsonString);
        } catch (JSONException e) {
            Slog.w(TAG, "Failed to parse theme customizations", e);
            return DEFAULT;
        }

        final Map<String, String> packages = new HashMap<>();
        for (Set<String> categories : CATEGORIES_BY_TARGET.values()) {
            for (String category : categories) {
                final String packageName = json.optString(category);
                if (!TextUtils.isEmpty(packageName)) {
                    packages.put(category, packageName);
                }
            }
        }

        final int backgroundColor = json.optInt(KEY_BACKGROUND_COLOR);
        final ThemeTuning tuning = new ThemeTuning(
                (float) json.optDouble(KEY_LUMINANCE_FACTOR, 1d),
                (float) json.optDouble(KEY_CHROMA_FACTOR, 1d),
                json.optInt(KEY_WHOLE_PALETTE) == 1,
                json.optInt(KEY_TINT_BACKGROUND) == 1,
                backgroundColor != 0 ? backgroundColor : null);

        return new ThemeCustomizations(tuning, Map.copyOf(packages));
    }
}
