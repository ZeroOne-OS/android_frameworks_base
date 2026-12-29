/*
 * SPDX-FileCopyrightText: 2026 Fakhri Adi Saputra
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.qs.tiles;

import static com.android.internal.logging.nano.MetricsProto.MetricsEvent.VIEW_UNKNOWN;

import android.content.Intent;
import android.database.ContentObserver;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.service.quicksettings.Tile;
import android.telephony.SubscriptionManager;
import android.telephony.TelephonyCallback;
import android.telephony.TelephonyManager;
import android.widget.Switch;
import android.widget.Toast;

import androidx.annotation.Nullable;

import com.android.internal.logging.MetricsLogger;
import com.android.systemui.animation.Expandable;
import com.android.systemui.dagger.qualifiers.Background;
import com.android.systemui.dagger.qualifiers.Main;
import com.android.systemui.plugins.ActivityStarter;
import com.android.systemui.plugins.FalsingManager;
import com.android.systemui.plugins.qs.QSTile.BooleanState;
import com.android.systemui.plugins.statusbar.StatusBarStateController;
import com.android.systemui.qs.QSHost;
import com.android.systemui.qs.QsEventLogger;
import com.android.systemui.qs.logging.QSLogger;
import com.android.systemui.qs.tileimpl.QSTileImpl;
import com.android.systemui.res.R;

import org.zeroone.support.nrsa.NrSa;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import javax.inject.Inject;

/**
 * Quick settings tile: whether the SIM for mobile data may use 5G standalone (SA) networks.
 *
 * All fields are only touched on {@link #mHandler}. Asking the modem can take seconds, so that has
 * a thread of its own.
 */
public class NrSaTile extends QSTileImpl<BooleanState> {

    public static final String TILE_SPEC = "nr_sa";

    /** Several callbacks come at once when the panel opens. One question is enough. */
    private static final long QUERY_DELAY_MS = 50;

    private final TelephonyManager mTelephonyManager;
    private final ExecutorService mModemExecutor = Executors.newSingleThreadExecutor();
    private final Runnable mQuery = this::queryModem;
    private final ContentObserver mObserver;

    private boolean mListening;
    private int mSubId = SubscriptionManager.INVALID_SUBSCRIPTION_ID;
    @Nullable
    private TelephonyManager mCallbackManager;
    @Nullable
    private NrCallback mCallback;

    /** What the modem has said, or null if it does not say or if it does not matter now. */
    @Nullable
    private Boolean mEnabled;
    private boolean mInCall;
    private boolean mSwitching;
    private boolean mWanted;

    @Inject
    public NrSaTile(
            QSHost host,
            QsEventLogger uiEventLogger,
            @Background Looper backgroundLooper,
            @Main Handler mainHandler,
            FalsingManager falsingManager,
            MetricsLogger metricsLogger,
            StatusBarStateController statusBarStateController,
            ActivityStarter activityStarter,
            QSLogger qsLogger
    ) {
        super(host, uiEventLogger, backgroundLooper, mainHandler, falsingManager, metricsLogger,
                statusBarStateController, activityStarter, qsLogger);
        mTelephonyManager = mContext.getSystemService(TelephonyManager.class);
        mObserver = new ContentObserver(mHandler) {
            @Override
            public void onChange(boolean selfChange) {
                scheduleQuery();
            }
        };
    }

    @Override
    public boolean isAvailable() {
        return NrSa.isSupported(mContext);
    }

    @Override
    public BooleanState newTileState() {
        return new BooleanState();
    }

    @Override
    protected void handleSetListening(boolean listening) {
        super.handleSetListening(listening);
        if (mListening == listening) return;
        mListening = listening;
        if (listening) {
            mContext.getContentResolver().registerContentObserver(
                    NrSa.CONTENT_URI, false, mObserver);
            registerCallback();
            scheduleQuery();
        } else {
            mContext.getContentResolver().unregisterContentObserver(mObserver);
            unregisterCallback();
            mHandler.removeCallbacks(mQuery);
        }
    }

    @Override
    protected void handleDestroy() {
        super.handleDestroy();
        if (mListening) handleSetListening(false);
        mModemExecutor.shutdown();
    }

    @Override
    protected void handleClick(@Nullable Expandable expandable) {
        if (mEnabled == null || mInCall || mSwitching || mModemExecutor.isShutdown()) return;
        final int subId = mSubId;
        final boolean wanted = !mEnabled;
        mWanted = wanted;
        mSwitching = true;
        refreshState();
        mModemExecutor.execute(() -> {
            final boolean success = NrSa.setEnabled(mContext, subId, wanted);
            mHandler.post(() -> {
                mSwitching = false;
                if (success) {
                    mEnabled = wanted;
                } else {
                    mUiHandler.post(() -> Toast.makeText(mContext,
                            R.string.zeroone_nr_sa_failed, Toast.LENGTH_SHORT).show());
                }
                refreshState();
            });
        });
    }

    @Override
    public Intent getLongClickIntent() {
        final Intent intent = new Intent(Settings.ACTION_NETWORK_OPERATOR_SETTINGS);
        final int subId = SubscriptionManager.getDefaultDataSubscriptionId();
        if (SubscriptionManager.isValidSubscriptionId(subId)) {
            intent.putExtra(Settings.EXTRA_SUB_ID, subId);
        }
        return intent;
    }

    @Override
    protected void handleUpdateState(BooleanState state, Object arg) {
        state.value = mSwitching ? mWanted : Boolean.TRUE.equals(mEnabled);
        if (mEnabled == null || mInCall) {
            state.state = Tile.STATE_UNAVAILABLE;
        } else {
            state.state = state.value ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE;
        }
        state.label = getTileLabel();
        state.icon = maybeLoadResourceIcon(R.drawable.ic_qs_nr_sa);
        state.contentDescription = state.label;
        state.expandedAccessibilityClassName = Switch.class.getName();
    }

    @Override
    public CharSequence getTileLabel() {
        return mContext.getString(R.string.quick_settings_nr_sa_label);
    }

    @Override
    public int getMetricsCategory() {
        return VIEW_UNKNOWN;
    }

    private void scheduleQuery() {
        if (!mListening) return;
        mHandler.removeCallbacks(mQuery);
        mHandler.postDelayed(mQuery, QUERY_DELAY_MS);
    }

    private void queryModem() {
        if (mModemExecutor.isShutdown()) return;
        final int subId = mSubId;
        mModemExecutor.execute(() -> {
            final Boolean enabled = isUsable(subId) ? NrSa.isEnabled(mContext, subId) : null;
            mHandler.post(() -> {
                // The SIM for mobile data may have changed since. Then the next answer counts.
                if (subId != mSubId) return;
                mEnabled = enabled;
                refreshState();
            });
        });
    }

    /** Without 5G in the preferred network type, SA means nothing. */
    private boolean isUsable(int subId) {
        if (!SubscriptionManager.isValidSubscriptionId(subId)) return false;
        if (Settings.Global.getInt(mContext.getContentResolver(),
                Settings.Global.AIRPLANE_MODE_ON, 0) != 0) {
            return false;
        }
        final long allowed = mTelephonyManager.createForSubscriptionId(subId)
                .getAllowedNetworkTypesForReason(
                        TelephonyManager.ALLOWED_NETWORK_TYPES_REASON_USER);
        return (allowed & TelephonyManager.NETWORK_TYPE_BITMASK_NR) != 0;
    }

    private void registerCallback() {
        final int subId = SubscriptionManager.getDefaultDataSubscriptionId();
        if (subId != mSubId) {
            mSubId = subId;
            mEnabled = null;
        }
        mInCall = false;
        mCallbackManager = SubscriptionManager.isValidSubscriptionId(subId)
                ? mTelephonyManager.createForSubscriptionId(subId) : mTelephonyManager;
        mCallback = new NrCallback();
        mCallbackManager.registerTelephonyCallback(mHandler::post, mCallback);
    }

    private void unregisterCallback() {
        if (mCallbackManager != null && mCallback != null) {
            mCallbackManager.unregisterTelephonyCallback(mCallback);
        }
        mCallbackManager = null;
        mCallback = null;
    }

    private class NrCallback extends TelephonyCallback implements
            TelephonyCallback.CallStateListener,
            TelephonyCallback.AllowedNetworkTypesListener,
            TelephonyCallback.ActiveDataSubscriptionIdListener {

        @Override
        public void onCallStateChanged(int state) {
            if (this != mCallback) return;
            mInCall = state != TelephonyManager.CALL_STATE_IDLE;
            refreshState();
        }

        @Override
        public void onAllowedNetworkTypesChanged(int reason, long allowedNetworkType) {
            if (this == mCallback) scheduleQuery();
        }

        @Override
        public void onActiveDataSubscriptionIdChanged(int subId) {
            if (this != mCallback) return;
            if (SubscriptionManager.getDefaultDataSubscriptionId() != mSubId) {
                unregisterCallback();
                registerCallback();
            }
            scheduleQuery();
        }
    }
}
