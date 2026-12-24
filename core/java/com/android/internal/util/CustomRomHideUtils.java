/*
 * Copyright (C) 2026 ZeroOne OS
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

package com.android.internal.util;

import android.annotation.Hide;
import android.annotation.Nullable;

/**
 * Helper predicates for hiding custom ROM packages, system features, and shared
 * libraries from non-system third-party applications.
 */
@Hide
public final class CustomRomHideUtils {

    private CustomRomHideUtils() {}

    public static boolean isHiddenPackageName(@Nullable String packageName) {
        try {
            if (packageName == null || packageName.isEmpty()) {
                return false;
            }
            if (packageName.startsWith("org.lineageos.")
                    || packageName.equals("lineageos.platform")
                    || packageName.startsWith("lineageos.platform.")
                    || packageName.equals("android.overlay.lineage")
                    || packageName.startsWith("android.overlay.lineage.")
                    || packageName.startsWith("com.android.settings.lineage.")
                    || packageName.equals("co.aospa.sense")
                    || packageName.startsWith("co.aospa.")
                    || packageName.startsWith("org.protonaosp.")) {
                return true;
            }
            return false;
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean isHiddenSystemFeature(@Nullable String featureName) {
        try {
            if (featureName == null || featureName.isEmpty()) {
                return false;
            }
            return featureName.startsWith("org.lineageos.")
                    || featureName.startsWith("lineageos.");
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean isHiddenSharedLibrary(@Nullable String libName) {
        try {
            if (libName == null || libName.isEmpty()) {
                return false;
            }
            return libName.startsWith("org.lineageos.")
                    || libName.startsWith("lineageos.");
        } catch (Throwable t) {
            return false;
        }
    }
}
