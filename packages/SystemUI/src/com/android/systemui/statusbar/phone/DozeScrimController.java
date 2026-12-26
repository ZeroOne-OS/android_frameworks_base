/*
 * Copyright (C) 2014 The Android Open Source Project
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
 * limitations under the License
 */

package com.android.systemui.statusbar.phone;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ObjectAnimator;
import android.annotation.NonNull;
import android.annotation.Nullable;
import android.os.Handler;
import android.view.View;

import com.android.internal.annotations.VisibleForTesting;
import com.android.systemui.dagger.SysUISingleton;
import com.android.systemui.doze.DozeHost;
import com.android.systemui.doze.DozeLog;
import com.android.systemui.plugins.statusbar.StatusBarStateController;
import com.android.systemui.plugins.statusbar.StatusBarStateController.StateListener;
import com.android.systemui.scene.shared.flag.SceneContainerFlag;
import com.android.systemui.statusbar.NotificationShadeWindowController;

import dagger.Lazy;

import javax.inject.Inject;

/**
 * Controller which handles all the doze animations of the scrims.
 */
@SysUISingleton
public class DozeScrimController implements StateListener {
    private static final long AUTH_UI_PULSE_VISIBLE_DURATION_MS = 4500L;
    private static final long AUTH_UI_PULSE_EXTENDED_DURATION_MS = 9000L;

    private static final long PULSE_FADE_OUT_MS = 400L;
    /** The display is off by then, so the content can be made visible again. */
    private static final long PULSE_FADE_RESTORE_DELAY_MS = 1000L;

    private final DozeLog mDozeLog;
    private final DozeParameters mDozeParameters;
    private final Lazy<NotificationShadeWindowController> mWindowController;
    private final Handler mHandler = new Handler();

    private boolean mDozing;
    private DozeHost.PulseCallback mPulseCallback;
    private int mPulseReason;
    @Nullable private View mFadingView;
    @Nullable private Animator mFadeOut;

    private final ScrimController.Callback mScrimCallback = new ScrimController.Callback() {
        @Override
        public void onDisplayBlanked() {
            SceneContainerFlag.assertInLegacyMode();
            if (!mDozing) {
                mDozeLog.tracePulseDropped("onDisplayBlanked - not dozing");
                return;
            }

            if (mPulseCallback != null) {
                // Signal that the pulse is ready to turn the screen on and draw.
                mDozeLog.tracePulseStart(mPulseReason);
                mPulseCallback.onPulseStarted();
            }
        }

        @Override
        public void onFinished() {
            SceneContainerFlag.assertInLegacyMode();
            mDozeLog.tracePulseEvent("scrimCallback-onFinished", mDozing, mPulseReason);

            if (!mDozing) {
                return;
            }
            // Notifications should time out on their own.  Pulses due to notifications should
            // instead be managed externally based off the notification's lifetime.
            // Dock also controls the time out by self.
            if (mPulseReason != DozeLog.PULSE_REASON_NOTIFICATION
                    && mPulseReason != DozeLog.PULSE_REASON_DOCKING) {
                mHandler.postDelayed(mPulseOut, getPulseVisibleDurationForReason());
                mHandler.postDelayed(mPulseOutExtended,
                        getPulseVisibleDurationExtendedForReason());
            }
        }

        /**
         * Transition was aborted before it was over.
         */
        @Override
        public void onCancelled() {
            pulseFinished();
        }
    };

    @Inject
    public DozeScrimController(
            DozeParameters dozeParameters,
            DozeLog dozeLog,
            StatusBarStateController statusBarStateController,
            Lazy<NotificationShadeWindowController> windowController
    ) {
        mWindowController = windowController;
        mDozeParameters = dozeParameters;
        // Never expected to be destroyed
        statusBarStateController.addCallback(this);
        mDozeLog = dozeLog;
    }

    @VisibleForTesting
    public void setDozing(boolean dozing) {
        if (mDozing == dozing) return;
        mDozing = dozing;
        cancelFadeOut();
        if (!mDozing) {
            cancelPulsing();
        }
    }

    /** When dozing, fade screen contents in and out using the front scrim. */
    public void pulse(@NonNull DozeHost.PulseCallback callback, int reason) {
        if (callback == null) {
            throw new IllegalArgumentException("callback must not be null");
        }

        if (!mDozing || mPulseCallback != null) {
            // Pulse suppressed.
            callback.onPulseFinished();
            if (!mDozing) {
                mDozeLog.tracePulseDropped("pulse - device isn't dozing");
            } else {
                mDozeLog.tracePulseDropped("pulse - already has pulse callback mPulseCallback="
                        + mPulseCallback);
            }
            return;
        }

        cancelFadeOut();
        mPulseCallback = callback;
        mPulseReason = reason;

        // Begin pulse. Note that it's very important that the pulse finished callback
        // be invoked when we're done so that the caller can drop the pulse wakelock.
        if (SceneContainerFlag.isEnabled()) {
            // ScrimController.Callback#onDisplayBlanked is no longer triggered when flexiglass is
            // on, but we still need to signal that pulsing has started.
            mDozeLog.tracePulseStart(mPulseReason);
            callback.onPulseStarted();

            // ScrimController.Callback#onFinished is no longer triggered when flexiglass is
            // on, but we still need to schedule the pulse out
            mDozeLog.tracePulseEvent("schedule pulse-out", mDozing, mPulseReason);
            // Notifications should time out on their own.  Pulses due to notifications should
            // instead be managed externally based off the notification's lifetime.
            // Dock also controls the time out by itself.
            if (mPulseReason != DozeLog.PULSE_REASON_NOTIFICATION
                    && mPulseReason != DozeLog.PULSE_REASON_DOCKING) {
                mHandler.postDelayed(mPulseOut, getPulseVisibleDurationForReason());
                mHandler.postDelayed(mPulseOutExtended,
                        getPulseVisibleDurationExtendedForReason());
            }
        }
    }

    public void pulseOutNow() {
        mPulseOut.run();
    }

    public boolean isPulsing() {
        return mPulseCallback != null;
    }

    public boolean isDozing() {
        return mDozing;
    }

    public void extendPulse() {
        // The timeouts are gone once the pulse fades out, so it needs a new one
        final boolean wasFadingOut = mFadeOut != null;
        cancelFadeOut();
        mHandler.removeCallbacks(mPulseOut);
        if (mPulseCallback != null && (wasFadingOut
                || mPulseReason == DozeLog.PULSE_REASON_FINGERPRINT_PULSE_SHOW_AUTH_UI)) {
            mHandler.postDelayed(mPulseOut, AUTH_UI_PULSE_VISIBLE_DURATION_MS);
        }
    }

    private long getPulseVisibleDurationForReason() {
        if (mPulseReason == DozeLog.PULSE_REASON_FINGERPRINT_PULSE_SHOW_AUTH_UI) {
            return AUTH_UI_PULSE_VISIBLE_DURATION_MS;
        }
        return mDozeParameters.getPulseVisibleDuration();
    }

    private long getPulseVisibleDurationExtendedForReason() {
        if (mPulseReason == DozeLog.PULSE_REASON_FINGERPRINT_PULSE_SHOW_AUTH_UI) {
            return AUTH_UI_PULSE_EXTENDED_DURATION_MS;
        }
        return mDozeParameters.getPulseVisibleDurationExtended();
    }

    /**
     * When pulsing, cancel any timeouts that would take you out of the pulsing state.
     */
    public void cancelPendingPulseTimeout() {
        cancelFadeOut();
        mHandler.removeCallbacks(mPulseOut);
        mHandler.removeCallbacks(mPulseOutExtended);
    }

    private void cancelPulsing() {
        if (mPulseCallback != null) {
            mDozeLog.tracePulseEvent("cancel", mDozing, mPulseReason);
            mHandler.removeCallbacks(mPulseOut);
            mHandler.removeCallbacks(mPulseOutExtended);
            pulseFinished();
        }
    }

    private void pulseFinished() {
        if (mPulseCallback != null) {
            mDozeLog.tracePulseFinish();
            mPulseCallback.onPulseFinished();
            mPulseCallback = null;
        }
    }

    private final Runnable mPulseOutExtended = new Runnable() {
        @Override
        public void run() {
            mHandler.removeCallbacks(mPulseOut);
            mPulseOut.run();
        }
    };

    private final Runnable mPulseOut = new Runnable() {
        @Override
        public void run() {
            mHandler.removeCallbacks(mPulseOut);
            mHandler.removeCallbacks(mPulseOutExtended);
            // Already on its way out
            if (mFadeOut != null) return;
            mDozeLog.tracePulseEvent("out", mDozing, mPulseReason);
            if (!mDozing) return;
            if (!startFadeOut()) {
                pulseFinished();
            }
        }
    };

    /**
     * Fades the lock screen out before the display turns off, instead of cutting it off.
     *
     * @return false if the pulse should end right away
     */
    private boolean startFadeOut() {
        // With the always-on display the screen stays on after a pulse
        if (mPulseCallback == null || !SceneContainerFlag.isEnabled()
                || mDozeParameters.getAlwaysOn()) {
            return false;
        }
        final View view = mWindowController.get().getWindowRootView();
        if (view == null || !view.isAttachedToWindow()) return false;

        mHandler.removeCallbacks(mRestoreContent);
        mFadingView = view;
        final ObjectAnimator fadeOut = ObjectAnimator.ofFloat(view, View.ALPHA, 1f, 0f);
        mFadeOut = fadeOut;
        fadeOut.setDuration(PULSE_FADE_OUT_MS);
        fadeOut.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (mFadeOut != animation) return;
                mFadeOut = null;
                mHandler.postDelayed(mRestoreContent, PULSE_FADE_RESTORE_DELAY_MS);
                pulseFinished();
            }
        });
        fadeOut.start();
        return true;
    }

    /** Stops the fade and makes the content visible again. */
    private void cancelFadeOut() {
        final Animator fadeOut = mFadeOut;
        mFadeOut = null;
        if (fadeOut != null) {
            fadeOut.cancel();
        }
        mHandler.removeCallbacks(mRestoreContent);
        mRestoreContent.run();
    }

    private final Runnable mRestoreContent = new Runnable() {
        @Override
        public void run() {
            if (mFadingView != null) {
                mFadingView.setAlpha(1f);
                mFadingView = null;
            }
        }
    };

    public ScrimController.Callback getScrimCallback() {
        return mScrimCallback;
    }

    @Override
    public void onStateChanged(int newState) {
        // don't care
    }

    @Override
    public void onDozingChanged(boolean isDozing) {
        if (mDozing != isDozing) {
            mDozeLog.traceDozingChanged(isDozing);
        }

        setDozing(isDozing);
    }
}