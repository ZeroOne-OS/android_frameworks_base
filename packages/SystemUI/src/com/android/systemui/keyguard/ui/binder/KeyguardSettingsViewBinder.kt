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
 *
 */

package com.android.systemui.keyguard.ui.binder

import android.content.Intent
import android.graphics.Rect
import android.util.TypedValue
import android.view.View
import android.view.accessibility.AccessibilityEvent.TYPE_VIEW_FOCUSED
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import com.android.app.tracing.coroutines.launchTraced as launch
import com.android.systemui.Flags
import com.android.systemui.classifier.domain.interactor.FalsingInteractor
import com.android.systemui.common.ui.binder.IconViewBinder
import com.android.systemui.common.ui.binder.TextViewBinder
import com.android.systemui.keyguard.ui.viewmodel.KeyguardRootViewModel
import com.android.systemui.keyguard.ui.viewmodel.KeyguardSettingsMenuViewModel
import com.android.systemui.keyguard.ui.viewmodel.KeyguardTouchHandlingViewModel
import com.android.systemui.lifecycle.repeatWhenAttached
import com.android.systemui.plugins.ActivityStarter
import com.android.systemui.res.R
import com.android.systemui.statusbar.VibratorHelper
import com.android.systemui.utils.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.DisposableHandle
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull

object KeyguardSettingsViewBinder {
    fun bind(
        view: View,
        viewModel: KeyguardSettingsMenuViewModel,
        touchHandlingViewModelFactory: KeyguardTouchHandlingViewModel.Factory,
        rootViewModel: KeyguardRootViewModel?,
        vibratorHelper: VibratorHelper,
        activityStarter: ActivityStarter,
        falsingInteractor: FalsingInteractor,
    ): DisposableHandle {
        val disposableHandle =
            view.repeatWhenAttached {
                val touchHandlingViewModel: KeyguardTouchHandlingViewModel by lazy {
                    touchHandlingViewModelFactory.create()
                }

                repeatOnLifecycle(Lifecycle.State.STARTED) {
                    launch("$TAG#viewModel.isVisible") {
                        combine(
                                viewModel.isVisible.distinctUntilChanged(),
                                viewModel.shouldAddClickListenerForA11y,
                                ::Pair,
                            )
                            .collect { (isVisible, addA11yClickListener) ->
                                view.animateVisibility(visible = isVisible)
                                if (isVisible) {
                                    if (!Flags.msdlFeedback()) {
                                        vibratorHelper.vibrateActivated()
                                    }
                                    val textView = view.requireViewById(R.id.text) as TextView
                                    view.setOnTouchListener(
                                        KeyguardSettingsButtonOnTouchListener(
                                            viewModel = viewModel,
                                            falsingInteractor = falsingInteractor,
                                        )
                                    )
                                    if (addA11yClickListener) {
                                        textView.setOnClickListener {
                                            viewModel.clickKeyguardSettingsPopupMenu()
                                        }
                                    } else {
                                        textView.setOnClickListener(null)
                                        textView.isClickable = false
                                    }
                                    IconViewBinder.bind(
                                        icon = viewModel.icon,
                                        view = view.requireViewById(R.id.icon),
                                    )
                                    TextViewBinder.bind(view = textView, viewModel = viewModel.text)
                                    textView.sendAccessibilityEvent(TYPE_VIEW_FOCUSED)
                                }
                            }
                    }

                    // activityStarter will only be null when rendering the preview that
                    // shows up in the Wallpaper Picker app. If we do that, then the
                    // settings menu should never be visible.
                    if (activityStarter != null) {
                        launch("$TAG#viewModel.shouldOpenSettings") {
                            viewModel.shouldOpenSettings
                                .filter { it }
                                .collect {
                                    if (!Flags.msdlFeedback()) {
                                        vibratorHelper.vibrateActivated()
                                    }
                                    navigateToLockScreenSettings(
                                        activityStarter = activityStarter,
                                        view = view,
                                    )
                                    viewModel.onSettingsShown()
                                }
                        }
                    }

                    launch("$TAG#rootViewModel?.lastRootViewTapPosition") {
                        rootViewModel?.lastRootViewTapPosition?.filterNotNull()?.collect { point ->
                            if (view.isVisible) {
                                val hitRect = Rect()
                                view.getHitRect(hitRect)
                                if (!hitRect.contains(point.x, point.y)) {
                                    touchHandlingViewModel.onTouchedOutside()
                                }
                            }
                        }
                    }

                    launch("$TAG#viewModel.textSize") {
                        viewModel.textSize.collect { textSize ->
                            val textView: TextView = view.requireViewById(R.id.text)
                            textView.setTextSize(TypedValue.COMPLEX_UNIT_PX, textSize.toFloat())
                        }
                    }
                }
            }
        return disposableHandle
    }

    /**
     * Opens Lock Studio. A locked device asks for the PIN, pattern, password or biometrics first,
     * and nothing opens if that is cancelled.
     */
    private fun navigateToLockScreenSettings(activityStarter: ActivityStarter, view: View) {
        val intent =
            Intent(ACTION_OPEN_HUB)
                .setPackage(HUB_PACKAGE)
                .putExtra(EXTRA_HUB_PAGE, HUB_PAGE_LOCK_STUDIO)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        activityStarter.postStartActivityDismissingKeyguard(
            intent,
            /* delay= */ 0,
            /* animationController= */ null,
            /* customMessage= */ view.context.getString(R.string.keyguard_unlock_to_customize_ls),
        )
    }

    private fun VibratorHelper.vibrateActivated() {
        vibrate(
            if (KeyguardBottomAreaVibrations.areAllPrimitivesSupported) {
                KeyguardBottomAreaVibrations.Activated
            } else {
                KeyguardBottomAreaVibrations.ActivatedAlt
            }
        )
    }

    private fun View.animateVisibility(visible: Boolean) {
        animate()
            .withStartAction {
                if (visible) {
                    alpha = 0f
                    isVisible = true
                }
            }
            .alpha(if (visible) 1f else 0f)
            .withEndAction {
                if (!visible) {
                    isVisible = false
                }
            }
            .start()
    }

    private const val TAG = "KeyguardSettingsViewBinder"

    // ZeroOne Hub is part of the Settings app
    private const val HUB_PACKAGE = "com.android.settings"
    private const val ACTION_OPEN_HUB = "org.zeroone.hub.OPEN"
    private const val EXTRA_HUB_PAGE = "org.zeroone.hub.extra.PAGE"
    private const val HUB_PAGE_LOCK_STUDIO = "lock_studio"
}
