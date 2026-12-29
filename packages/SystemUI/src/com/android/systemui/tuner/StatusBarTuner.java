/*
 * Copyright (C) 2017 The LineageOS Project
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
package com.android.systemui.tuner;

import android.content.Context;
import android.content.om.OverlayInfo;
import android.content.om.OverlayManager;
import android.content.pm.PackageManager;
import android.content.res.TypedArray;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.UserHandle;
import android.provider.Settings;
import android.telephony.TelephonyManager;

import androidx.annotation.Nullable;
import androidx.core.graphics.drawable.DrawableCompat;
import androidx.preference.ListPreference;
import androidx.preference.Preference;
import androidx.preference.PreferenceScreen;

import com.android.internal.logging.MetricsLogger;
import com.android.internal.logging.nano.MetricsProto.MetricsEvent;
import com.android.settingslib.widget.SettingsBasePreferenceFragment;
import com.android.systemui.res.R;
import com.android.systemui.statusbar.pipeline.ims.data.model.ImsIconDesign;
import com.android.systemui.statusbar.pipeline.ims.data.repository.DedicatedImsStyleRepositoryImpl;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.LinkedHashMap;
import java.util.Map;

import lineageos.providers.LineageSettings;

public class StatusBarTuner extends SettingsBasePreferenceFragment {

    // Same value as Settings.System.STATUS_BAR_IMS_INDICATOR_STYLE in frameworks/base Settings.java.
    private static final String KEY_STATUS_BAR_IMS_INDICATOR_STYLE = "status_bar_ims_indicator_style";

    private static final int IMS_STYLE_INTEGRATED = 0;
    private static final int IMS_STYLE_DEDICATED = 1;

    private static final String ICON_PACK_CATEGORY =
            "android.theme.customization.icon_pack.systemui";

    private MetricsLogger mMetricsLogger;

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        setPreferencesFromResource(R.xml.status_bar_prefs, rootKey);
        if (!isVoiceCapable(requireContext())) {
            removeMobilePreferences();
        } else {
            setupImsIndicatorCategory();
        }
    }

    private void setupIconStyle() {
        ListPreference style = findPreference("zeroone_status_bar_icon_style");
        if (style == null) return;
        Context context = requireContext();
        OverlayManager manager = context.getSystemService(OverlayManager.class);
        if (manager == null) {
            style.setVisible(false);
            return;
        }

        Map<String, CharSequence> options = new LinkedHashMap<>();
        options.put("", getString(R.string.zeroone_status_bar_default_style));
        PackageManager packages = context.getPackageManager();
        for (OverlayInfo overlay : manager.getOverlayInfosForTarget(
                context.getPackageName(), context.getUser())) {
            if (!ICON_PACK_CATEGORY.equals(overlay.category) || !overlay.isMutable) continue;
            try {
                options.put(overlay.packageName,
                        packages.getApplicationInfo(overlay.packageName, 0).loadLabel(packages));
            } catch (PackageManager.NameNotFoundException ignored) {
                // An uninstalled overlay can still be present during a package update.
            }
        }
        style.setVisible(options.size() > 1);
        style.setEntries(options.values().toArray(new CharSequence[0]));
        style.setEntryValues(options.keySet().toArray(new CharSequence[0]));
        style.setSummaryProvider(ListPreference.SimpleSummaryProvider.getInstance());
        String current = readThemeSetting(context).optString(ICON_PACK_CATEGORY);
        style.setValue(options.containsKey(current) ? current : "");
        style.setOnPreferenceChangeListener((preference, value) -> {
            String selected = (String) value;
            if (!options.containsKey(selected)) return false;
            JSONObject theme = readThemeSetting(context);
            try {
                if (selected.isEmpty()) {
                    theme.remove(ICON_PACK_CATEGORY);
                } else {
                    theme.put(ICON_PACK_CATEGORY, selected);
                }
            } catch (JSONException ignored) {
                return false;
            }
            return Settings.Secure.putStringForUser(context.getContentResolver(),
                    Settings.Secure.THEME_CUSTOMIZATION_OVERLAY_PACKAGES, theme.toString(),
                    context.getUserId());
        });
    }

    private JSONObject readThemeSetting(Context context) {
        String raw = Settings.Secure.getStringForUser(context.getContentResolver(),
                Settings.Secure.THEME_CUSTOMIZATION_OVERLAY_PACKAGES, context.getUserId());
        try {
            return raw == null ? new JSONObject() : new JSONObject(raw);
        } catch (JSONException ignored) {
            return new JSONObject();
        }
    }

    private void setupBatteryStyle() {
        ListPreference style = findPreference("zeroone_status_bar_battery_style");
        if (style == null) return;
        Context context = requireContext();
        String key = LineageSettings.System.STATUS_BAR_BATTERY_STYLE;
        style.setEntryValues(new CharSequence[] {
                "0", "1", "2", "3", "4", "5", "6", "7", "8", "9", "10", "11", "12", "13"
        });
        style.setSummaryProvider(ListPreference.SimpleSummaryProvider.getInstance());
        style.setValue(Integer.toString(LineageSettings.System.getInt(
                context.getContentResolver(), key, 0)));
        style.setOnPreferenceChangeListener((preference, value) ->
                LineageSettings.System.putInt(context.getContentResolver(), key,
                        Integer.parseInt((String) value)));
    }

    private void setupImsIndicatorCategory() {
        ListPreference stylePref = findPreference("status_bar_ims_indicator_style");
        if (stylePref == null) {
            return;
        }
        int current =
                Settings.System.getIntForUser(
                        requireContext().getContentResolver(),
                        KEY_STATUS_BAR_IMS_INDICATOR_STYLE,
                        IMS_STYLE_INTEGRATED,
                        UserHandle.USER_CURRENT);
        stylePref.setValue(String.valueOf(current));
        stylePref.setOnPreferenceChangeListener(
                (preference, newValue) -> {
                    int v = Integer.parseInt((String) newValue);
                    Settings.System.putIntForUser(
                            requireContext().getContentResolver(),
                            KEY_STATUS_BAR_IMS_INDICATOR_STYLE,
                            v,
                            UserHandle.USER_CURRENT);
                    updateImsToggleVisibility();
                    return true;
                });
        ListPreference designPref =
                findPreference(DedicatedImsStyleRepositoryImpl.KEY_STATUS_BAR_IMS_ICON_DESIGN);
        if (designPref != null) {
            designPref.setValue(String.valueOf(getImsIconDesign()));
            designPref.setOnPreferenceChangeListener(
                    (preference, newValue) ->
                            Settings.System.putIntForUser(
                                    requireContext().getContentResolver(),
                                    DedicatedImsStyleRepositoryImpl.KEY_STATUS_BAR_IMS_ICON_DESIGN,
                                    Integer.parseInt((String) newValue),
                                    UserHandle.USER_CURRENT));
        }
        updateImsToggleVisibility();
    }

    private int getImsIconDesign() {
        int value =
                Settings.System.getIntForUser(
                        requireContext().getContentResolver(),
                        DedicatedImsStyleRepositoryImpl.KEY_STATUS_BAR_IMS_ICON_DESIGN,
                        ImsIconDesign.DEFAULT.getValue(),
                        UserHandle.USER_CURRENT);
        return ImsIconDesign.Companion.fromSetting(value).getValue();
    }

    private void updateImsToggleVisibility() {
        boolean dedicated =
                Settings.System.getIntForUser(
                                requireContext().getContentResolver(),
                                KEY_STATUS_BAR_IMS_INDICATOR_STYLE,
                                IMS_STYLE_INTEGRATED,
                                UserHandle.USER_CURRENT)
                        == IMS_STYLE_DEDICATED;
        Preference design =
                findPreference(DedicatedImsStyleRepositoryImpl.KEY_STATUS_BAR_IMS_ICON_DESIGN);
        if (design != null) {
            design.setVisible(dedicated);
        }
        Preference hdCalling = findPreference("hd_calling");
        if (hdCalling != null) {
            hdCalling.setVisible(!dedicated);
        }
        Preference volte = findPreference("volte");
        if (volte != null) {
            volte.setVisible(dedicated);
        }
        Preference vonr = findPreference("vonr");
        if (vonr != null) {
            vonr.setVisible(dedicated);
            if (getResources().getBoolean(R.bool.config_useVo5gIcon)) {
                vonr.setTitle(R.string.status_bar_vo5g);
                applyThemedPreferenceIcon(vonr, R.drawable.ic_statusbar_vo5g_tuner);
            }
        }
        Preference vowifi = findPreference("vowifi");
        if (vowifi != null) {
            vowifi.setVisible(true);
            // Same slot ("vowifi"); match HD vs VoLTE/VoNR tuner visuals: vector with hd_calling when
            // integrated, stat-bar tuner bitmap with volte/vonr when dedicated.
            vowifi.setTitle(
                    getString(
                            dedicated
                                    ? R.string.status_bar_vowifi_icon_title
                                    : R.string.status_bar_vowifi));
            applyThemedPreferenceIcon(
                    vowifi,
                    dedicated
                            ? R.drawable.ic_statusbar_vowifi_tuner
                            : R.drawable.ic_statusbar_vowifi);
        }
    }

    /** Same tint as {@link StatusBarSwitch#setupTheme()} so icons stay visible after style changes. */
    private void applyThemedPreferenceIcon(Preference preference, int drawableResId) {
        Drawable icon = requireContext().getDrawable(drawableResId);
        if (icon == null) {
            return;
        }
        TypedArray a =
                requireContext()
                        .obtainStyledAttributes(new int[] {android.R.attr.textColorPrimary});
        int color = a.getColor(0, 0);
        a.recycle();
        Drawable wrapped = DrawableCompat.wrap(icon.mutate());
        DrawableCompat.setTint(wrapped, color);
        preference.setIcon(wrapped);
    }

    public static boolean isVoiceCapable(Context context) {
        TelephonyManager telephony =
                (TelephonyManager) context.getSystemService(Context.TELEPHONY_SERVICE);
        return telephony != null && telephony.isVoiceCapable();
    }

    private void removeMobilePreferences() {
        String[] mobileKeys = new String[] {
                "mobile",
                "system:data_disabled_icon",
                "call_strength",
                "roaming",
                "system:show_fourg_icon",
                "ims_status_bar_category",
        };

        PreferenceScreen screen = getPreferenceScreen();
        for (String key : mobileKeys) {
            Preference pref = findPreference(key);
            if (pref != null) {
                screen.removePreference(pref);
            }
        }
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mMetricsLogger = new MetricsLogger();
    }

    @Override
    public void onResume() {
        super.onResume();
        mMetricsLogger.visibility(MetricsEvent.TUNER, true);
        setupIconStyle();
        setupBatteryStyle();
        String activeIconPackPkg = readThemeSetting(requireContext()).optString(ICON_PACK_CATEGORY);
        CharSequence activeIconPackLabel = null;
        if (activeIconPackPkg != null && !activeIconPackPkg.isEmpty()) {
            try {
                PackageManager pm = requireContext().getPackageManager();
                activeIconPackLabel = pm.getApplicationInfo(activeIconPackPkg, 0).loadLabel(pm);
            } catch (PackageManager.NameNotFoundException ignored) {
                activeIconPackLabel = null;
            }
        }
        for (String key : new String[] {"system_icon_packs", "custom_system_theme"}) {
            Preference store = findPreference(key);
            if (store != null && store.getIntent() != null) {
                store.setVisible(store.getIntent().resolveActivity(
                        requireContext().getPackageManager()) != null);
                if ("system_icon_packs".equals(key)) {
                    if (activeIconPackLabel != null && activeIconPackLabel.length() > 0) {
                        store.setSummary(activeIconPackLabel + " · "
                                + getString(R.string.status_bar_icon_packs_summary));
                    } else {
                        store.setSummary(R.string.status_bar_icon_packs_summary);
                    }
                }
            }
        }
        if (isVoiceCapable(requireContext())) {
            ListPreference stylePref = findPreference("status_bar_ims_indicator_style");
            if (stylePref != null) {
                int current =
                        Settings.System.getIntForUser(
                                requireContext().getContentResolver(),
                                KEY_STATUS_BAR_IMS_INDICATOR_STYLE,
                                IMS_STYLE_INTEGRATED,
                                UserHandle.USER_CURRENT);
                stylePref.setValue(String.valueOf(current));
            }
            updateImsToggleVisibility();
        }
    }

    @Override
    public void onPause() {
        super.onPause();
        mMetricsLogger.visibility(MetricsEvent.TUNER, false);
    }
}
