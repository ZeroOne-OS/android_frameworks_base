/*
 * SPDX-FileCopyrightText: 2026 ATHENA
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.systemui.clocks

import android.content.Context
import android.os.UserHandle
import android.provider.Settings

/**
 * Whether a Lunaris custom clock style (LockStyles app) replaces the stock lock screen clock.
 * Lunaris reads this setting inline in KeyguardClockViewBinder and ClockSection; ATHENA also
 * needs it in the Compose (scene container) lock screen, so it lives here.
 */
fun isCustomClockEnabled(context: Context): Boolean =
    Settings.Secure.getIntForUser(
        context.contentResolver,
        Settings.Secure.LOCK_SCREEN_CUSTOM_CLOCK_STYLE,
        0,
        UserHandle.USER_CURRENT,
    ) != 0
