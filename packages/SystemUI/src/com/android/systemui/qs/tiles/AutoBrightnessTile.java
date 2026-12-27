/*
 * SPDX-FileCopyrightText: 2026 Fakhri Adi Saputra
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.qs.tiles;

import static android.provider.Settings.System.SCREEN_BRIGHTNESS_MODE;
import static android.provider.Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC;
import static android.provider.Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL;

import static com.android.internal.logging.MetricsLogger.VIEW_UNKNOWN;

import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.os.UserManager;
import android.service.quicksettings.Tile;
import android.widget.Switch;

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
import com.android.systemui.qs.UserSettingObserver;
import com.android.systemui.qs.logging.QSLogger;
import com.android.systemui.qs.tileimpl.QSTileImpl;
import com.android.systemui.res.R;
import com.android.systemui.settings.UserTracker;
import com.android.systemui.util.settings.SystemSettings;

import javax.inject.Inject;

/** Quick settings tile: the screen brightness follows the light around the phone. */
public class AutoBrightnessTile extends QSTileImpl<BooleanState> {

    public static final String TILE_SPEC = "auto_brightness";

    private static final Intent AUTO_BRIGHTNESS_SETTINGS =
            new Intent("android.settings.ADAPTIVE_BRIGHTNESS_SETTINGS");

    private final UserSettingObserver mSetting;

    @Inject
    public AutoBrightnessTile(
            QSHost host,
            QsEventLogger uiEventLogger,
            @Background Looper backgroundLooper,
            @Main Handler mainHandler,
            FalsingManager falsingManager,
            MetricsLogger metricsLogger,
            StatusBarStateController statusBarStateController,
            ActivityStarter activityStarter,
            QSLogger qsLogger,
            UserTracker userTracker,
            SystemSettings systemSettings
    ) {
        super(host, uiEventLogger, backgroundLooper, mainHandler, falsingManager, metricsLogger,
                statusBarStateController, activityStarter, qsLogger);
        mSetting = new UserSettingObserver(systemSettings, mHandler, SCREEN_BRIGHTNESS_MODE,
                userTracker.getUserId(), SCREEN_BRIGHTNESS_MODE_MANUAL) {
            @Override
            protected void handleValueChanged(int value, boolean observedChange) {
                // mHandler is the background handler so calling this is OK
                handleRefreshState(value);
            }
        };
    }

    @Override
    public boolean isAvailable() {
        return mContext.getResources().getBoolean(
                com.android.internal.R.bool.config_automatic_brightness_available);
    }

    @Override
    public BooleanState newTileState() {
        return new BooleanState();
    }

    @Override
    protected void handleClick(@Nullable Expandable expandable) {
        mSetting.setValue(mState.value
                ? SCREEN_BRIGHTNESS_MODE_MANUAL : SCREEN_BRIGHTNESS_MODE_AUTOMATIC);
    }

    @Override
    public Intent getLongClickIntent() {
        return AUTO_BRIGHTNESS_SETTINGS;
    }

    @Override
    protected void handleUpdateState(BooleanState state, Object arg) {
        final int mode = arg instanceof Integer ? (Integer) arg : mSetting.getValue();
        state.value = mode == SCREEN_BRIGHTNESS_MODE_AUTOMATIC;
        state.state = state.value ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE;
        state.label = getTileLabel();
        state.icon = maybeLoadResourceIcon(state.value
                ? R.drawable.ic_qs_brightness_auto_on : R.drawable.ic_qs_brightness_auto_off);
        state.contentDescription = state.label;
        state.expandedAccessibilityClassName = Switch.class.getName();
        checkIfRestrictionEnforcedByAdminOnly(state, UserManager.DISALLOW_CONFIG_BRIGHTNESS);
    }

    @Override
    public CharSequence getTileLabel() {
        return mContext.getString(R.string.accessibility_adaptive_brightness);
    }

    @Override
    public int getMetricsCategory() {
        return VIEW_UNKNOWN;
    }

    @Override
    public void handleSetListening(boolean listening) {
        super.handleSetListening(listening);
        mSetting.setListening(listening);
    }

    @Override
    protected void handleUserSwitch(int newUserId) {
        mSetting.setUserId(newUserId);
        handleRefreshState(mSetting.getValue());
    }

    @Override
    protected void handleDestroy() {
        super.handleDestroy();
        mSetting.setListening(false);
    }
}
