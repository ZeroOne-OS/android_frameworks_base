/*
 * Copyright (C) 2023 The Android Open Source Project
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

package com.android.systemui.keyguard.ui.view

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.companion.virtualdevice.flags.Flags
import android.content.Context
import android.database.ContentObserver
import android.graphics.drawable.AnimatedStateListDrawable
import android.graphics.drawable.AnimatedVectorDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.provider.Settings
import android.util.AttributeSet
import android.util.StateSet
import android.view.Gravity
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.PathInterpolator
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import com.airbnb.lottie.LottieCompositionFactory
import com.airbnb.lottie.LottieDrawable
import com.android.systemui.biometrics.UdfpsFpIconDrawable
import com.android.systemui.biometrics.UdfpsIconDrawable
import com.android.systemui.common.ui.view.TouchHandlingView
import com.android.systemui.doze.DozeTriggers.SCREEN_OFF_FINGERPRINT_RING
import com.android.systemui.log.TouchHandlingViewLogger
import com.android.systemui.res.R

class DeviceEntryIconView
@JvmOverloads
constructor(
    context: Context,
    attrs: AttributeSet?,
    defStyleAttrs: Int = 0,
    logger: TouchHandlingViewLogger? = null,
) : FrameLayout(context, attrs, defStyleAttrs) {

    val touchHandlingView: TouchHandlingView =
        TouchHandlingView(
            context = context,
            attrs = attrs,
            longPressDuration = {
                if (Flags.viewconfigurationApis())
                    ViewConfiguration.get(context).longPressTimeoutMillis.toLong()
                else ViewConfiguration.getLongPressTimeout().toLong()
            },
            allowedTouchSlop = ViewConfiguration.get(context).getScaledTouchSlop(),
            logger = logger,
        )
    val iconView: ImageView = ImageView(context, attrs).apply { id = R.id.device_entry_icon_fg }
    val bgView: ImageView = ImageView(context, attrs).apply { id = R.id.device_entry_icon_bg }
    val aodFpDrawable: LottieDrawable = LottieDrawable()
    var accessibilityHintType: AccessibilityHintType = AccessibilityHintType.NONE

    private var animatedIconDrawable: AnimatedStateListDrawable = AnimatedStateListDrawable()
    private var ambientRingDrawable: Drawable? = null
    private var foregroundIconPadding = 0
    private var ambientRingPulsing = false
    private var ambientRingAnimating = false
    private var ambientRingEntranceAnimator: AnimatorSet? = null
    private var ambientRingPulseAnimator: ObjectAnimator? = null

    private val fingerprintDrawable: UdfpsIconDrawable = UdfpsFpIconDrawable(context)

    private val udfpsIconObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean, uri: Uri?) {
            rebuildIconDrawable()
        }
    }

    init {
        setupIconStates()
        setupIconTransitions()
        setupAccessibilityDelegate()

        // Ordering matters. From background to foreground we want:
        //     bgView, iconView, longpressHandlingView overlay
        addBgImageView()
        addIconImageView()
        addTouchHandlingView()

    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        context.contentResolver.registerContentObserver(
            Settings.Secure.getUriFor(SCREEN_OFF_FINGERPRINT_RING),
            false,
            udfpsIconObserver,
            UserHandle.USER_CURRENT,
        )
        for (key in listOf(
            Settings.System.UDFPS_ICON,
            Settings.System.UDFPS_ICON_PICTURE,
            Settings.System.UDFPS_ICON_AOD,
        )) {
            context.contentResolver.registerContentObserver(
                Settings.System.getUriFor(key),
                false,
                udfpsIconObserver,
                UserHandle.USER_CURRENT
            )
        }
        rebuildIconDrawable()
    }

    private fun rebuildIconDrawable() {
        animatedIconDrawable = AnimatedStateListDrawable()
        setupIconStates()
        setupIconTransitions()
        iconView.setImageDrawable(animatedIconDrawable)
        updateForegroundIconPadding()
    }

    fun setForegroundIconPadding(padding: Int) {
        foregroundIconPadding = padding
        updateForegroundIconPadding()
    }

    fun setAmbientRingPulsing(pulsing: Boolean) {
        if (ambientRingPulsing == pulsing) return
        ambientRingPulsing = pulsing
        updateAmbientRingMotion()
    }

    private fun updateForegroundIconPadding() {
        val icon = animatedIconDrawable.current
        // The ring outlines the full UDFPS sensor bounds instead of the inset fingerprint glyph.
        val fillsSensorBounds = icon is UdfpsIconDrawable ||
            (ambientRingDrawable != null && icon === ambientRingDrawable)
        val padding = if (fillsSensorBounds) 0 else foregroundIconPadding
        iconView.setPadding(padding, padding, padding, padding)
        updateAmbientRingMotion()
    }

    private fun updateAmbientRingMotion() {
        val showingRing = ambientRingDrawable != null &&
            animatedIconDrawable.current === ambientRingDrawable
        if (!ambientRingPulsing || !showingRing) {
            stopAmbientRingMotion()
            return
        }
        if (ambientRingEntranceAnimator?.isRunning == true ||
            ambientRingPulseAnimator?.isRunning == true
        ) {
            return
        }
        ambientRingAnimating = true
        iconView.scaleX = RING_ENTER_SCALE
        iconView.scaleY = RING_ENTER_SCALE
        iconView.alpha = 0f

        val enterAnim = ObjectAnimator.ofPropertyValuesHolder(
            iconView,
            PropertyValuesHolder.ofFloat(View.SCALE_X, RING_ENTER_SCALE, 1f),
            PropertyValuesHolder.ofFloat(View.SCALE_Y, RING_ENTER_SCALE, 1f),
            PropertyValuesHolder.ofFloat(View.ALPHA, 0f, 1f),
        ).apply {
            duration = RING_ENTER_DURATION_MS
            interpolator = RING_ENTER_INTERPOLATOR
        }

        val set = AnimatorSet().apply {
            play(enterAnim)
            addListener(object : AnimatorListenerAdapter() {
                private var cancelled = false
                override fun onAnimationCancel(animation: Animator) {
                    cancelled = true
                }
                override fun onAnimationEnd(animation: Animator) {
                    ambientRingEntranceAnimator = null
                    if (!cancelled && ambientRingPulsing &&
                        ambientRingDrawable != null &&
                        animatedIconDrawable.current === ambientRingDrawable
                    ) {
                        startAmbientRingBreathing()
                    }
                }
            })
        }
        ambientRingEntranceAnimator = set
        set.start()
    }

    private fun startAmbientRingBreathing() {
        ambientRingPulseAnimator?.cancel()
        ambientRingPulseAnimator = ObjectAnimator.ofPropertyValuesHolder(
            iconView,
            PropertyValuesHolder.ofFloat(View.ALPHA, 1f, RING_BREATHE_MIN_ALPHA),
            PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, RING_BREATHE_MIN_SCALE),
            PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, RING_BREATHE_MIN_SCALE),
        ).apply {
            duration = RING_BREATHE_HALF_CYCLE_MS
            interpolator = AccelerateDecelerateInterpolator()
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            start()
        }
    }

    private fun stopAmbientRingMotion() {
        val hadAnim = ambientRingAnimating ||
            ambientRingEntranceAnimator != null ||
            ambientRingPulseAnimator != null
        ambientRingEntranceAnimator?.cancel()
        ambientRingEntranceAnimator = null
        ambientRingPulseAnimator?.cancel()
        ambientRingPulseAnimator = null
        ambientRingAnimating = false
        if (hadAnim) {
            iconView.scaleX = 1f
            iconView.scaleY = 1f
            iconView.alpha = 1f
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        stopAmbientRingMotion()
        context.contentResolver.unregisterContentObserver(udfpsIconObserver)
    }

    private fun setupAccessibilityDelegate() {
        accessibilityDelegate =
            object : AccessibilityDelegate() {
                private val accessibilityBouncerHint =
                    AccessibilityNodeInfo.AccessibilityAction(
                        AccessibilityNodeInfoCompat.ACTION_CLICK,
                        resources.getString(R.string.accessibility_bouncer),
                    )
                private val accessibilityEnterHint =
                    AccessibilityNodeInfo.AccessibilityAction(
                        AccessibilityNodeInfoCompat.ACTION_CLICK,
                        resources.getString(R.string.accessibility_enter_hint),
                    )
                private val accessibilityEnterPinHint =
                    AccessibilityNodeInfo.AccessibilityAction(
                        AccessibilityNodeInfoCompat.ACTION_CLICK,
                        resources.getString(R.string.accessibility_keyguard_enter_pin),
                    )
                private val accessibilityEnterPasswordHint =
                    AccessibilityNodeInfo.AccessibilityAction(
                        AccessibilityNodeInfoCompat.ACTION_CLICK,
                        resources.getString(R.string.accessibility_keyguard_enter_password),
                    )
                private val accessibilityEnterPatternHint =
                    AccessibilityNodeInfo.AccessibilityAction(
                        AccessibilityNodeInfoCompat.ACTION_CLICK,
                        resources.getString(R.string.accessibility_keyguard_enter_pattern),
                    )

                override fun onInitializeAccessibilityNodeInfo(
                    v: View,
                    info: AccessibilityNodeInfo,
                ) {
                    super.onInitializeAccessibilityNodeInfo(v, info)
                    if (accessibilityHintType != AccessibilityHintType.NONE) {
                        info.className = Button::class.java.name
                    }
                    when (accessibilityHintType) {
                        AccessibilityHintType.ENTER_SCREEN_LOCK ->
                            info.addAction(accessibilityBouncerHint)
                        AccessibilityHintType.ENTER -> info.addAction(accessibilityEnterHint)
                        AccessibilityHintType.ENTER_PIN -> info.addAction(accessibilityEnterPinHint)
                        AccessibilityHintType.ENTER_PASSWORD ->
                            info.addAction(accessibilityEnterPasswordHint)
                        AccessibilityHintType.ENTER_PATTERN ->
                            info.addAction(accessibilityEnterPatternHint)
                        AccessibilityHintType.NONE -> return
                    }
                }
            }
    }

    /**
     * Setups different icon states.
     * - All lottie views will require a LottieOnCompositionLoadedListener to update
     *   LottieProperties (like color) of the view.
     * - Drawable properties can be updated using ImageView properties like imageTintList.
     */
    private fun setupIconStates() {
        val customUdfpsIcon = fingerprintDrawable.load()

        // Lockscreen States
        // LOCK
        animatedIconDrawable.addState(
            getIconState(IconType.LOCK, false),
            context.getDrawable(R.drawable.ic_lock)!!,
            R.id.locked,
        )
        // UNLOCK
        animatedIconDrawable.addState(
            getIconState(IconType.UNLOCK, false),
            context.getDrawable(R.drawable.ic_unlocked)!!,
            R.id.unlocked,
        )
        // FINGERPRINT
        if (customUdfpsIcon) {
            fingerprintDrawable.setBounds(0, 0, bgView.width, bgView.height)
            animatedIconDrawable.addState(
                getIconState(IconType.FINGERPRINT, false),
                fingerprintDrawable,
                R.id.locked_fp
            )
        } else {
            animatedIconDrawable.addState(
                getIconState(IconType.FINGERPRINT, false),
                context.getDrawable(R.drawable.ic_fingerprint)!!,
                R.id.locked_fp
            )
        }

        // AOD states
        // LOCK
        animatedIconDrawable.addState(
            getIconState(IconType.LOCK, true),
            context.getDrawable(R.drawable.ic_lock_aod)!!,
            R.id.locked_aod,
        )
        // UNLOCK
        animatedIconDrawable.addState(
            getIconState(IconType.UNLOCK, true),
            context.getDrawable(R.drawable.ic_unlocked_aod)!!,
            R.id.unlocked_aod,
        )
        // FINGERPRINT
        val showRing = Settings.Secure.getIntForUser(
            context.contentResolver, SCREEN_OFF_FINGERPRINT_RING, 0, UserHandle.USER_CURRENT,
        ) != 0
        ambientRingDrawable =
            if (showRing) context.getDrawable(R.drawable.ic_udfps_ambient_ring) else null
        val customAodIcon = customUdfpsIcon && Settings.System.getIntForUser(
            context.contentResolver, Settings.System.UDFPS_ICON_AOD, 0, UserHandle.USER_CURRENT,
        ) != 0
        val aodIcon = ambientRingDrawable ?: if (customAodIcon) fingerprintDrawable else run {
            LottieCompositionFactory.fromRawRes(mContext, R.raw.udfps_aod_fp).addListener { result ->
                aodFpDrawable.setComposition(result)
            }
            aodFpDrawable
        }
        animatedIconDrawable.addState(
            getIconState(IconType.FINGERPRINT, true),
            aodIcon,
            R.id.udfps_aod_fp,
        )

        // WILDCARD: should always be the last state added since any states will match with this
        // and therefore won't get matched with subsequent states.
        animatedIconDrawable.addState(
            StateSet.WILD_CARD,
            context.getDrawable(R.color.transparent)!!,
            R.id.no_icon,
        )
    }

    private fun setupIconTransitions() {
        // LockscreenFp <=> LockscreenUnlocked
        animatedIconDrawable.addTransition(
            R.id.locked_fp,
            R.id.unlocked,
            context.getDrawable(R.drawable.fp_to_unlock) as AnimatedVectorDrawable,
            /* reversible */ false,
        )
        animatedIconDrawable.addTransition(
            R.id.unlocked,
            R.id.locked_fp,
            context.getDrawable(R.drawable.unlock_to_fp) as AnimatedVectorDrawable,
            /* reversible */ false,
        )

        // LockscreenLocked <=> AodLocked
        animatedIconDrawable.addTransition(
            R.id.locked_aod,
            R.id.locked,
            context.getDrawable(R.drawable.lock_aod_to_ls) as AnimatedVectorDrawable,
            /* reversible */ false,
        )
        animatedIconDrawable.addTransition(
            R.id.locked,
            R.id.locked_aod,
            context.getDrawable(R.drawable.lock_ls_to_aod) as AnimatedVectorDrawable,
            /* reversible */ false,
        )

        // LockscreenUnlocked <=> AodUnlocked
        animatedIconDrawable.addTransition(
            R.id.unlocked_aod,
            R.id.unlocked,
            context.getDrawable(R.drawable.unlocked_aod_to_ls) as AnimatedVectorDrawable,
            /* reversible */ false,
        )
        animatedIconDrawable.addTransition(
            R.id.unlocked,
            R.id.unlocked_aod,
            context.getDrawable(R.drawable.unlocked_ls_to_aod) as AnimatedVectorDrawable,
            /* reversible */ false,
        )

        // LockscreenLocked <=> LockscreenUnlocked
        animatedIconDrawable.addTransition(
            R.id.locked,
            R.id.unlocked,
            context.getDrawable(R.drawable.lock_to_unlock) as AnimatedVectorDrawable,
            /* reversible */ false,
        )
        animatedIconDrawable.addTransition(
            R.id.unlocked,
            R.id.locked,
            context.getDrawable(R.drawable.unlocked_to_locked) as AnimatedVectorDrawable,
            /* reversible */ false,
        )

        // LockscreenFingerprint => LockscreenLocked
        animatedIconDrawable.addTransition(
            R.id.locked_fp,
            R.id.locked,
            context.getDrawable(R.drawable.fp_to_locked) as AnimatedVectorDrawable,
            /* reversible */ false,
        )

        // LockscreenUnlocked <=> AodLocked
        animatedIconDrawable.addTransition(
            R.id.unlocked,
            R.id.locked_aod,
            context.getDrawable(R.drawable.unlocked_to_aod_lock) as AnimatedVectorDrawable,
            /* reversible */ false,
        )
    }

    private fun addTouchHandlingView() {
        addView(touchHandlingView)
        val lp = touchHandlingView.layoutParams as LayoutParams
        lp.height = ViewGroup.LayoutParams.MATCH_PARENT
        lp.width = ViewGroup.LayoutParams.MATCH_PARENT
        touchHandlingView.layoutParams = lp
    }

    private fun addIconImageView() {
        iconView.scaleType = ImageView.ScaleType.CENTER_CROP
        iconView.setImageDrawable(animatedIconDrawable)
        addView(iconView)
        val lp = iconView.layoutParams as LayoutParams
        lp.height = ViewGroup.LayoutParams.MATCH_PARENT
        lp.width = ViewGroup.LayoutParams.MATCH_PARENT
        lp.gravity = Gravity.CENTER
        iconView.layoutParams = lp
    }

    private fun addBgImageView() {
        bgView.setImageDrawable(context.getDrawable(R.drawable.fingerprint_bg))
        addView(bgView)
        val lp = bgView.layoutParams as LayoutParams
        lp.height = ViewGroup.LayoutParams.MATCH_PARENT
        lp.width = ViewGroup.LayoutParams.MATCH_PARENT
        bgView.layoutParams = lp
        bgView.alpha = 0f
    }

    fun getIconState(icon: IconType, aod: Boolean): IntArray {
        val lockIconState = IntArray(2)
        when (icon) {
            IconType.LOCK -> lockIconState[0] = android.R.attr.state_first
            IconType.UNLOCK -> lockIconState[0] = android.R.attr.state_last
            IconType.FINGERPRINT -> lockIconState[0] = android.R.attr.state_middle
            IconType.NONE -> return StateSet.NOTHING
        }
        if (aod) {
            lockIconState[1] = android.R.attr.state_single
        } else {
            lockIconState[1] = -android.R.attr.state_single
        }
        return lockIconState
    }

    enum class IconType(val contentDescriptionResId: Int) {
        LOCK(R.string.accessibility_lock_icon),
        UNLOCK(R.string.accessibility_unlock_button),
        FINGERPRINT(R.string.accessibility_fingerprint_label),
        NONE(-1),
    }

    enum class AccessibilityHintType {
        NONE,
        ENTER,
        ENTER_SCREEN_LOCK,
        ENTER_PIN,
        ENTER_PASSWORD,
        ENTER_PATTERN,
    }

    companion object {
        private const val RING_ENTER_SCALE = 0.86f
        private const val RING_ENTER_DURATION_MS = 280L
        private const val RING_BREATHE_MIN_ALPHA = 0.72f
        private const val RING_BREATHE_MIN_SCALE = 0.97f
        private const val RING_BREATHE_HALF_CYCLE_MS = 1350L
        private val RING_ENTER_INTERPOLATOR = PathInterpolator(0.22f, 1f, 0.36f, 1f)
    }
}
