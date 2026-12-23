/*
 * Copyright (C) 2025 The Android Open Source Project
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

package com.android.systemui.keyguard.ui.composable.elements

import android.app.AlarmManager
import android.app.smartspace.SmartspaceConfig
import android.app.smartspace.SmartspaceManager
import android.app.smartspace.SmartspaceSession
import android.app.smartspace.SmartspaceTarget
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Icon
import android.icu.text.DateFormat
import android.icu.text.DisplayContext
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.TextUtils
import android.text.format.DateFormat as AndroidDateFormat
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material3.Icon as MaterialIcon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.viewinterop.NoOpUpdate
import androidx.core.view.isEmpty
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.android.compose.animation.scene.MovableElementContentScope
import com.android.compose.animation.scene.MovableElementKey
import com.android.keyguard.KeyguardSliceView
import com.android.keyguard.KeyguardSliceViewController
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Background
import com.android.systemui.dagger.qualifiers.Main
import com.android.systemui.dump.DumpManager
import com.android.systemui.keyguard.KeyguardUnlockAnimationController
import com.android.systemui.keyguard.domain.interactor.KeyguardInteractor
import com.android.systemui.keyguard.ui.binder.KeyguardSliceViewBinder
import com.android.systemui.keyguard.ui.viewmodel.AodBurnInViewModel
import com.android.systemui.keyguard.ui.viewmodel.KeyguardSmartspaceViewModel
import com.android.systemui.plugins.ActivityStarter
import com.android.systemui.plugins.BcSmartspaceDataPlugin
import com.android.systemui.plugins.BcSmartspaceDataPlugin.SmartspaceTargetListener
import com.android.systemui.plugins.keyguard.data.model.WeatherData
import com.android.systemui.plugins.keyguard.ui.composable.elements.BaseLockscreenElement.ElementSource
import com.android.systemui.plugins.keyguard.ui.composable.elements.LockscreenElementKeys.Smartspace
import com.android.systemui.plugins.keyguard.ui.composable.elements.LockscreenElementProvider
import com.android.systemui.plugins.keyguard.ui.composable.elements.LockscreenScope
import com.android.systemui.plugins.keyguard.ui.composable.elements.MovableLockscreenElement
import com.android.systemui.power.domain.interactor.PowerInteractor
import com.android.systemui.res.R
import com.android.systemui.settings.DisplayTracker
import com.android.systemui.shade.ShadeDisplayAware
import com.android.systemui.shared.R as sharedR
import com.android.systemui.statusbar.lockscreen.LockscreenSmartspaceController
import com.android.systemui.statusbar.policy.ConfigurationController
import java.util.Date
import java.util.Locale
import javax.inject.Inject

@SysUISingleton
class SmartspaceElementProvider
@Inject
constructor(
    @param:ShadeDisplayAware private val context: Context,
    private val smartspaceController: LockscreenSmartspaceController,
    private val keyguardUnlockAnimationController: KeyguardUnlockAnimationController,
    private val keyguardSmartspaceViewModel: KeyguardSmartspaceViewModel,
    @Main private val handler: Handler,
    @Background private val bgHandler: Handler,
    private val activityStarter: ActivityStarter,
    private val configurationController: ConfigurationController,
    private val dumpManager: DumpManager,
    private val displayTracker: DisplayTracker,
    private val keyguardInteractor: KeyguardInteractor,
    private val powerInteractor: PowerInteractor,
    private val aodBurnInViewModel: AodBurnInViewModel,
) : LockscreenElementProvider {
    private val fallbackDwaController: FallbackLockscreenDwaController by lazy {
        FallbackLockscreenDwaController(context)
    }

    override val elements: List<MovableLockscreenElement> by lazy {
        listOf(
            DWAColumnElement(Smartspace.DWA.SmallClock.Column, isLargeClock = false),
            DWARowElement(Smartspace.DWA.SmallClock.Row, isLargeClock = false),
            DWARowElement(Smartspace.DWA.LargeClock.Above, isLargeClock = true),
            DWARowElement(Smartspace.DWA.LargeClock.Below, isLargeClock = true),
            CardsElement(),
            SliceElement(),
        )
    }

    private inner class DWAColumnElement(
        override val key: MovableElementKey,
        private val isLargeClock: Boolean,
    ) : MovableLockscreenElement {
        override val context = this@SmartspaceElementProvider.context
        override val source = ElementSource.STANDARD

        private val view: View by lazy {
            setupDate(context, isLargeClock) { it.orientation = LinearLayout.VERTICAL }
        }

        @Composable
        override fun LockscreenScope<MovableElementContentScope>.LockscreenElement() {
            val isWeatherEnabled: Boolean by
                keyguardSmartspaceViewModel.isWeatherEnabled.collectAsStateWithLifecycle(true)

            if (!keyguardSmartspaceViewModel.isSmartspaceEnabled) {
                FallbackLockscreenDwa(
                    controller = fallbackDwaController,
                    isWeatherEnabled = isWeatherEnabled,
                    isDozing = keyguardSmartspaceViewModel.isDozing.collectAsStateWithLifecycle().value,
                    isLargeClock = isLargeClock,
                    isColumn = true,
                    applyHorizontalMargin = false,
                    modifier = Modifier.burnInAware(isClock = false).nonAuthUI(),
                )
                return
            }

            LookaheadAndroidView(
                factory = { view },
                modifier = Modifier.burnInAware(isClock = false).nonAuthUI(),
                update = { view -> updateDWA(view as LinearLayout, isWeatherEnabled, isLargeClock) },
            )
        }
    }

    private inner class DWARowElement(
        override val key: MovableElementKey,
        private val isLargeClock: Boolean,
    ) : MovableLockscreenElement {
        override val context = this@SmartspaceElementProvider.context
        override val source = ElementSource.STANDARD

        private val view: View by lazy {
            setupDate(context, isLargeClock) { it.orientation = LinearLayout.HORIZONTAL }
        }

        @Composable
        override fun LockscreenScope<MovableElementContentScope>.LockscreenElement() {
            val isWeatherEnabled: Boolean by
                keyguardSmartspaceViewModel.isWeatherEnabled.collectAsStateWithLifecycle(true)

            if (!keyguardSmartspaceViewModel.isSmartspaceEnabled) {
                FallbackLockscreenDwa(
                    controller = fallbackDwaController,
                    isWeatherEnabled = isWeatherEnabled,
                    isDozing = keyguardSmartspaceViewModel.isDozing.collectAsStateWithLifecycle().value,
                    isLargeClock = isLargeClock,
                    isColumn = false,
                    applyHorizontalMargin = key == Smartspace.DWA.LargeClock.Above,
                    modifier = Modifier.burnInAware(isClock = false).nonAuthUI(),
                )
                return
            }

            LookaheadAndroidView(
                factory = { view },
                modifier = Modifier.burnInAware(isClock = false).nonAuthUI(),
                update = { view -> updateDWA(view as LinearLayout, isWeatherEnabled, isLargeClock) },
            )
        }
    }

    private fun setupDate(
        ctx: Context,
        isLargeClock: Boolean,
        callback: (LinearLayout) -> Unit,
    ): View {
        val dateView =
            smartspaceController.buildAndConnectDateView(ctx, isLargeClock) as LinearLayout
        // This still lets child views to be accessible, it just removes the root View of
        // this hierarchy from the tree of accessibility nodes, reducing the number of nodes to
        // one so the accessibility number based navigation doesn't see two numbers, one next to
        // this View and one next to its IcuDateTextView child.
        dateView.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        callback(dateView)
        return dateView
    }

    private fun updateDWA(
        linearLayout: LinearLayout,
        isWeatherEnabled: Boolean,
        isLargeClock: Boolean,
    ) {
        val id =
            if (isLargeClock) {
                sharedR.id.weather_smartspace_view_large
            } else {
                sharedR.id.weather_smartspace_view
            }
        val weatherView: View? = linearLayout.findViewById(id)
        if (weatherView == null) {
            if (isWeatherEnabled) {
                smartspaceController
                    .buildAndConnectWeatherView(linearLayout.context, isLargeClock)
                    ?.let { view ->
                        // Place weather right after the date, before the extras (alarm and DND).
                        val index = if (linearLayout.isEmpty()) 0 else 1
                        linearLayout.addView(view, index)
                    }
            }
        } else if (!isWeatherEnabled) {
            linearLayout.removeView(weatherView)
        }
    }

    private inner class CardsElement : MovableLockscreenElement {
        override val key = Smartspace.Cards
        override val context = this@SmartspaceElementProvider.context
        override val source = ElementSource.STANDARD

        private val view: View by lazy { smartspaceController.buildAndConnectView(context)!! }

        @Composable
        override fun LockscreenScope<MovableElementContentScope>.LockscreenElement() {
            if (!keyguardSmartspaceViewModel.isSmartspaceEnabled) {
                return
            }

            // In wide-layouts limit the maximum width of the card to be half the screen width.
            val widthMod =
                if (keyguardSmartspaceViewModel.isFullWidthShade) {
                    Modifier.fillMaxWidth()
                } else {
                    val width = LocalConfiguration.current.screenWidthDp.dp
                    Modifier.widthIn(max = width / 2f)
                }

            var hasTargets by remember { mutableStateOf(false) }
            // Using DisposableEffect here ties the lifetime of the smartspace listener to the
            // lifecycle of the composable function. This listener will be removed and cleaned up
            // when the composable leaves scope. Listening directly in this way provides a signal
            // to smartspace to keep the session connected, even when the view is detached.
            DisposableEffect(Unit) {
                val listener = SmartspaceTargetListener { targets ->
                    hasTargets = targets.isNotEmpty()
                }
                smartspaceController.addListener(listener)
                onDispose { smartspaceController.removeListener(listener) }
            }

            val isDozing by keyguardSmartspaceViewModel.isDozing.collectAsStateWithLifecycle()
            val hasMediaTarget = smartspaceController.mediaTarget != null && isDozing

            AnimatedVisibility(
                visible = hasTargets || hasMediaTarget,
                enter = fadeIn() + expandVertically(expandFrom = Alignment.Top),
                exit = fadeOut() + shrinkVertically(shrinkTowards = Alignment.Top),
            ) {
                LookaheadAndroidView(
                    factory = { _ ->
                        keyguardUnlockAnimationController.lockscreenSmartspace = view
                        view
                    },
                    onRelease = { view ->
                        if (keyguardUnlockAnimationController.lockscreenSmartspace == view) {
                            keyguardUnlockAnimationController.lockscreenSmartspace = null
                        }
                    },
                    modifier =
                        Modifier.then(widthMod)
                            .padding(
                                bottom =
                                    dimensionResource(R.dimen.keyguard_status_view_bottom_margin)
                            )
                            .burnInAware(isClock = false)
                            .nonAuthUI(),
                )
            }
        }
    }

    private inner class SliceElement : MovableLockscreenElement {
        override val key = Smartspace.SliceView
        override val context = this@SmartspaceElementProvider.context
        override val source = ElementSource.STANDARD

        @Composable
        override fun LockscreenScope<MovableElementContentScope>.LockscreenElement() {
            val currentContext = LocalContext.current
            val sliceView =
                remember(currentContext) {
                    LayoutInflater.from(currentContext).inflate(R.layout.keyguard_slice_view, null)
                        as KeyguardSliceView
                }

            DisposableEffect(sliceView) {
                val controller =
                    KeyguardSliceViewController(
                        handler,
                        bgHandler,
                        sliceView,
                        activityStarter,
                        configurationController,
                        dumpManager,
                        displayTracker,
                        keyguardInteractor,
                        powerInteractor,
                    )
                controller.setupUri(null)
                controller.init()

                val disposableHandle =
                    KeyguardSliceViewBinder.bind(
                        sliceView,
                        keyguardInteractor,
                        controller,
                        aodBurnInViewModel,
                    )
                onDispose { disposableHandle.dispose() }
            }

            LookaheadAndroidView(
                factory = { sliceView },
                modifier =
                    Modifier.fillMaxWidth()
                        .padding(
                            bottom = dimensionResource(R.dimen.keyguard_status_view_bottom_margin)
                        )
                        .nonAuthUI(),
            )
        }
    }

    companion object {
        @Composable
        @Deprecated("This is a hack. Do not use generally.")
        private fun <T : View> LookaheadAndroidView(
            factory: (Context) -> T,
            modifier: Modifier = Modifier,
            onReset: ((T) -> Unit)? = null,
            onRelease: (T) -> Unit = NoOpUpdate,
            update: (T) -> Unit = NoOpUpdate,
        ) {
            // If the AndroidView resizes, the Lookahead pass might remain in an old state.
            // TODO(b/460044592) We track this to force Lookahead to update to the new size.
            var lookaheadInvalidationTrigger by remember { mutableStateOf(IntOffset(0, 0)) }
            val listener = remember {
                View.OnLayoutChangeListener { view, _, _, _, _, _, _, _, _ ->
                    lookaheadInvalidationTrigger = IntOffset(view.width, view.height)
                }
            }

            AndroidView(
                factory = { ctx ->
                    val view = factory(ctx)
                    view.addOnLayoutChangeListener(listener)
                    view
                },
                onRelease = { view ->
                    onRelease(view)
                    view.removeOnLayoutChangeListener(listener)
                },
                onReset = onReset,
                update = update,
                modifier =
                    Modifier.layout { measurable, constraints ->
                            if (isLookingAhead) {
                                // If the AndroidView resizes, this state changes, forcing Compose
                                // to re-run this Lookahead measure block with the correct size.
                                @Suppress("UNUSED_EXPRESSION") lookaheadInvalidationTrigger
                            }

                            measurable.measure(constraints).run {
                                layout(width, height) { place(IntOffset.Zero) }
                            }
                        }
                        .then(modifier),
            )
        }
    }
}

private class FallbackLockscreenDwaController(private val context: Context) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var activeClients = 0
    private var receiverRegistered = false
    private var smartspaceSession: SmartspaceSession? = null
    private var weatherEnabled = true
    private var lastWeatherRefreshUptimeMs = 0L

    var dateText by mutableStateOf(formatDateNow())
        private set
    var weatherText by mutableStateOf<String?>(null)
        private set
    var weatherIcon by mutableStateOf<ImageBitmap?>(null)
        private set
    var nextAlarmText by mutableStateOf<String?>(readNextAlarm())
        private set

    private val smartspaceListener =
        SmartspaceSession.OnTargetsAvailableListener { targets ->
            parseWeatherTargets(targets)
        }

    private val receiver =
        object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                when (intent?.action) {
                    Intent.ACTION_TIME_TICK,
                    Intent.ACTION_TIME_CHANGED,
                    Intent.ACTION_DATE_CHANGED,
                    Intent.ACTION_TIMEZONE_CHANGED,
                    Intent.ACTION_LOCALE_CHANGED -> {
                        dateText = formatDateNow()
                        nextAlarmText = readNextAlarm()
                    }
                    AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED -> {
                        nextAlarmText = readNextAlarm()
                    }
                    Intent.ACTION_USER_UNLOCKED -> {
                        if (weatherEnabled) {
                            disconnectSmartspace()
                            connectSmartspaceIfNeeded(forceUpdate = true)
                        }
                    }
                    Intent.ACTION_SCREEN_ON -> {
                        dateText = formatDateNow()
                        nextAlarmText = readNextAlarm()
                        if (weatherEnabled) {
                            val now = SystemClock.elapsedRealtime()
                            val stale =
                                weatherText.isNullOrEmpty() ||
                                    (now - lastWeatherRefreshUptimeMs) > WEATHER_REFRESH_MIN_MS
                            connectSmartspaceIfNeeded(forceUpdate = stale)
                        }
                    }
                }
            }
        }

    fun retain() {
        activeClients++
        if (activeClients == 1) {
            dateText = formatDateNow()
            nextAlarmText = readNextAlarm()
            registerReceiver()
            if (weatherEnabled) {
                connectSmartspaceIfNeeded(forceUpdate = true)
            }
        }
    }

    fun release() {
        activeClients = (activeClients - 1).coerceAtLeast(0)
        if (activeClients == 0) {
            unregisterReceiver()
            disconnectSmartspace()
        }
    }

    fun setWeatherEnabled(enabled: Boolean) {
        if (weatherEnabled == enabled) {
            if (enabled && activeClients > 0 && smartspaceSession == null) {
                connectSmartspaceIfNeeded(forceUpdate = true)
            }
            return
        }
        weatherEnabled = enabled
        if (!enabled) {
            weatherText = null
            weatherIcon = null
            disconnectSmartspace()
        } else if (activeClients > 0) {
            connectSmartspaceIfNeeded(forceUpdate = true)
        }
    }

    private fun registerReceiver() {
        if (receiverRegistered) return
        val filter =
            IntentFilter().apply {
                addAction(Intent.ACTION_TIME_TICK)
                addAction(Intent.ACTION_TIME_CHANGED)
                addAction(Intent.ACTION_DATE_CHANGED)
                addAction(Intent.ACTION_TIMEZONE_CHANGED)
                addAction(Intent.ACTION_LOCALE_CHANGED)
                addAction(Intent.ACTION_USER_UNLOCKED)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED)
            }
        runCatching {
            context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
            receiverRegistered = true
        }
    }

    private fun unregisterReceiver() {
        if (!receiverRegistered) return
        receiverRegistered = false
        runCatching { context.unregisterReceiver(receiver) }
    }

    private fun connectSmartspaceIfNeeded(forceUpdate: Boolean) {
        if (!weatherEnabled) return
        val existing = smartspaceSession
        if (existing != null) {
            if (forceUpdate) {
                lastWeatherRefreshUptimeMs = SystemClock.elapsedRealtime()
                runCatching { existing.requestSmartspaceUpdate() }
            }
            return
        }
        val manager = context.getSystemService(SmartspaceManager::class.java) ?: return
        runCatching {
            val session =
                manager.createSmartspaceSession(
                    SmartspaceConfig.Builder(
                            context,
                            BcSmartspaceDataPlugin.UI_SURFACE_LOCK_SCREEN_AOD,
                        )
                        .build()
                )
            session.addOnTargetsAvailableListener(mainHandler::post, smartspaceListener)
            smartspaceSession = session
            lastWeatherRefreshUptimeMs = SystemClock.elapsedRealtime()
            session.requestSmartspaceUpdate()
        }.onFailure { e ->
            Log.w(TAG, "Failed to connect fallback lockscreen weather smartspace session", e)
        }
    }

    private fun disconnectSmartspace() {
        val session = smartspaceSession ?: return
        smartspaceSession = null
        runCatching {
            session.removeOnTargetsAvailableListener(smartspaceListener)
            session.close()
        }
    }

    private fun parseWeatherTargets(targets: List<SmartspaceTarget>?) {
        if (!weatherEnabled || targets == null) return
        val now = System.currentTimeMillis()
        val weatherTarget =
            targets.firstOrNull { target ->
                target.featureType == SmartspaceTarget.FEATURE_WEATHER &&
                    (target.expiryTimeMillis <= 0L || now < target.expiryTimeMillis)
            }

        var text: String? = null
        var rawIcon: Icon? = null

        if (weatherTarget != null) {
            weatherTarget.templateData?.let { template ->
                val candidates =
                    listOf(
                        template.subtitleItem,
                        template.primaryItem,
                        template.subtitleSupplementalItem,
                    )
                for (item in candidates) {
                    if (item == null) continue
                    val candidateText = item.text?.text?.toString()?.trim()
                    if (text.isNullOrEmpty() && !candidateText.isNullOrEmpty()) {
                        text = candidateText
                    }
                    if (rawIcon == null && item.icon != null) {
                        rawIcon = item.icon?.icon
                    }
                }
            }
            weatherTarget.headerAction?.let { header ->
                if (text.isNullOrEmpty() && !TextUtils.isEmpty(header.title)) {
                    text = header.title.toString().trim()
                }
                if (text.isNullOrEmpty() && !TextUtils.isEmpty(header.subtitle)) {
                    text = header.subtitle.toString().trim()
                }
                if (rawIcon == null) {
                    rawIcon = header.icon
                }
            }
            weatherTarget.baseAction?.let { base ->
                if (rawIcon == null) {
                    rawIcon = base.icon
                }
                base.extras?.let { extras ->
                    WeatherData.fromBundle(extras)?.let { wd ->
                        if (text.isNullOrEmpty()) {
                            text = "${wd.temperature}${if (wd.useCelsius) "\u00B0C" else "\u00B0F"}"
                        }
                    }
                }
            }
        }

        weatherText = text
        weatherIcon = loadIconBitmap(rawIcon)
    }

    private fun loadIconBitmap(icon: Icon?): ImageBitmap? {
        if (icon == null) return null
        return runCatching {
            val drawable = icon.loadDrawable(context) ?: return null
            val w = drawable.intrinsicWidth.takeIf { it > 0 }?.coerceAtMost(64) ?: 48
            val h = drawable.intrinsicHeight.takeIf { it > 0 }?.coerceAtMost(64) ?: 48
            val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            drawable.setBounds(0, 0, w, h)
            drawable.draw(canvas)
            bitmap.asImageBitmap()
        }.getOrNull()
    }

    private fun formatDateNow(): String {
        return runCatching {
            val formatter = DateFormat.getInstanceForSkeleton("EEEMMMd", Locale.getDefault())
            formatter.setContext(DisplayContext.CAPITALIZATION_FOR_BEGINNING_OF_SENTENCE)
            formatter.format(Date())
        }.getOrDefault("")
    }

    private fun readNextAlarm(): String? {
        return runCatching {
            val am = context.getSystemService(AlarmManager::class.java) ?: return null
            val next = am.nextAlarmClock ?: return null
            AndroidDateFormat.getTimeFormat(context).format(Date(next.triggerTime))
        }.getOrNull()
    }

    companion object {
        private const val TAG = "FallbackLockscreenDwa"
        private const val WEATHER_REFRESH_MIN_MS = 10L * 60L * 1000L
    }
}

@Composable
private fun FallbackLockscreenDwa(
    controller: FallbackLockscreenDwaController,
    isWeatherEnabled: Boolean,
    isDozing: Boolean,
    isLargeClock: Boolean,
    isColumn: Boolean,
    applyHorizontalMargin: Boolean,
    modifier: Modifier = Modifier,
) {
    DisposableEffect(controller) {
        controller.retain()
        onDispose { controller.release() }
    }
    LaunchedEffect(controller, isWeatherEnabled) {
        controller.setWeatherEnabled(isWeatherEnabled)
    }

    val date = controller.dateText
    val weather = if (isWeatherEnabled) controller.weatherText else null
    val weatherIcon = if (isWeatherEnabled) controller.weatherIcon else null
    val alarm = controller.nextAlarmText

    if (date.isBlank() && weather.isNullOrBlank()) return

    val textColor = if (isDozing) Color.White.copy(alpha = 0.88f) else Color.White
    val textShadow =
        if (isDozing) null
        else Shadow(color = Color(0x66000000), offset = Offset(0f, 1.5f), blurRadius = 4f)
    val fontSize = if (isLargeClock) 19.sp else 15.5.sp
    val iconSize = if (isLargeClock) 20.dp else 17.dp
    val textStyle =
        TextStyle(
            color = textColor,
            fontSize = fontSize,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.15.sp,
            shadow = textShadow,
        )
    val marginMod =
        if (applyHorizontalMargin) {
            Modifier.padding(horizontal = dimensionResource(R.dimen.smartspace_padding_horizontal))
        } else {
            Modifier
        }

    if (isColumn) {
        Column(
            modifier = modifier.then(marginMod),
            verticalArrangement = Arrangement.spacedBy(3.dp),
            horizontalAlignment = Alignment.Start,
        ) {
            if (date.isNotBlank()) {
                BasicText(
                    text = date,
                    style = textStyle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (!weather.isNullOrBlank() || !alarm.isNullOrBlank()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (!weather.isNullOrBlank()) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            weatherIcon?.let { bmp ->
                                Image(
                                    bitmap = bmp,
                                    contentDescription = null,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.size(iconSize),
                                )
                            }
                            BasicText(
                                text = weather,
                                style = textStyle,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (!alarm.isNullOrBlank()) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            MaterialIcon(
                                imageVector = Icons.Rounded.Alarm,
                                contentDescription = null,
                                tint = textColor.copy(alpha = 0.9f),
                                modifier = Modifier.size(iconSize - 2.dp),
                            )
                            BasicText(
                                text = alarm,
                                style = textStyle.copy(color = textColor.copy(alpha = 0.9f)),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    } else {
        Row(
            modifier = modifier.then(marginMod),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (date.isNotBlank()) {
                BasicText(
                    text = date,
                    style = textStyle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (!weather.isNullOrBlank()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    weatherIcon?.let { bmp ->
                        Image(
                            bitmap = bmp,
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.size(iconSize),
                        )
                    }
                    BasicText(
                        text = weather,
                        style = textStyle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (!alarm.isNullOrBlank()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MaterialIcon(
                        imageVector = Icons.Rounded.Alarm,
                        contentDescription = null,
                        tint = textColor.copy(alpha = 0.9f),
                        modifier = Modifier.size(iconSize - 2.dp),
                    )
                    BasicText(
                        text = alarm,
                        style = textStyle.copy(color = textColor.copy(alpha = 0.9f)),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
