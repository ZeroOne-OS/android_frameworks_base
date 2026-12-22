/*
 * SPDX-FileCopyrightText: 2026 ZeroOne OS
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.zeroone

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.graphics.Canvas
import android.graphics.Paint
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.provider.Settings
import android.util.AttributeSet
import android.view.View

/**
 * The battery level as a bar along the top of the status bar.
 *
 * It is the first child of the status bar window, so the clock and the icons stay on top of it
 * however thick it is, and it goes away with the status bar in full-screen apps. Its thickness is
 * a real length on the panel, not dp. While it is off, the view is gone and doesn't listen to the
 * battery.
 */
class StatusBarBatteryBarView(context: Context, attrs: AttributeSet?) : View(context, attrs) {

    private val paint = Paint()
    private var tenthsMm = DEFAULT_TENTHS_MM
    private var level = 100
    private var charging = false
    private var listening = false

    private val settingsObserver =
        object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) = readSettings()
        }

    private val batteryReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = readBattery(intent)
        }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        visibility = GONE
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        for (key in KEYS) {
            context.contentResolver.registerContentObserver(
                Settings.System.getUriFor(key),
                false,
                settingsObserver,
                UserHandle.USER_ALL,
            )
        }
        readSettings()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        context.contentResolver.unregisterContentObserver(settingsObserver)
        listen(false)
    }

    private fun readSettings() {
        val cr = context.contentResolver
        tenthsMm =
            Settings.System.getIntForUser(
                    cr,
                    Settings.System.ZEROONE_BATTERY_BAR_TENTHS_MM,
                    DEFAULT_TENTHS_MM,
                    UserHandle.USER_CURRENT,
                )
                .coerceIn(MIN_TENTHS_MM, MAX_TENTHS_MM)
        val on =
            Settings.System.getIntForUser(
                cr,
                Settings.System.ZEROONE_BATTERY_BAR_MODE,
                0,
                UserHandle.USER_CURRENT,
            ) == MODE_TOP
        listen(on)
        visibility = if (on) VISIBLE else GONE
        invalidate()
    }

    private fun listen(on: Boolean) {
        if (listening == on) return
        listening = on
        if (on) {
            // Sticky: this returns the current state at once
            context
                .registerReceiver(
                    batteryReceiver,
                    IntentFilter(Intent.ACTION_BATTERY_CHANGED),
                    Context.RECEIVER_NOT_EXPORTED,
                )
                ?.let(::readBattery)
        } else {
            context.unregisterReceiver(batteryReceiver)
        }
    }

    private fun readBattery(intent: Intent) {
        val raw = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, level)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        val newLevel = if (scale > 0) (raw * 100 / scale).coerceIn(0, 100) else level
        val newCharging = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
        if (newLevel == level && newCharging == charging) return
        level = newLevel
        charging = newCharging
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val thickness =
            (tenthsMm / 10f / MM_PER_INCH * resources.displayMetrics.ydpi)
                .coerceAtLeast(2f)
                .coerceAtMost(height.toFloat())
        val filled = width * (level / 100f)
        val rtl = layoutDirection == LAYOUT_DIRECTION_RTL
        val split = if (rtl) width - filled else filled

        paint.color = if (rtl) fillColor() else TRACK
        canvas.drawRect(split, 0f, width.toFloat(), thickness, paint)
        paint.color = if (rtl) TRACK else fillColor()
        canvas.drawRect(0f, 0f, split, thickness, paint)
    }

    /** Mid tones: each stands out on a white app and on a black one, and under icons of both. */
    private fun fillColor(): Int =
        when {
            charging -> 0xFF0E8C84.toInt()
            level <= 20 -> 0xFFD93A4A.toInt()
            level <= 45 -> 0xFFB86E00.toInt()
            else -> 0xFF1E9E55.toInt()
        }

    private companion object {
        const val MODE_TOP = 1
        const val MIN_TENTHS_MM = 5
        const val MAX_TENTHS_MM = 50
        const val DEFAULT_TENTHS_MM = 5
        const val MM_PER_INCH = 25.4f
        const val TRACK = 0x99505458.toInt()

        val KEYS =
            arrayOf(
                Settings.System.ZEROONE_BATTERY_BAR_MODE,
                Settings.System.ZEROONE_BATTERY_BAR_TENTHS_MM,
            )
    }
}
