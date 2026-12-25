/*
 * SPDX-FileCopyrightText: 2026 Fakhri Adi Saputra
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.internal.util.zeroone;

import android.content.Context;
import android.net.Uri;
import android.os.UserHandle;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.Log;

import java.util.Set;

/**
 * Makes contacts, messages, the call log and the calendar look empty to the apps the user picked.
 * The app keeps its permission and gets an empty result, so it cannot tell that it is blocked.
 */
public final class EmptyPersonalData {
    private static final String TAG = "EmptyPersonalData";

    private static final Set<String> AUTHORITIES = Set.of(
            "com.android.contacts", "contacts", // ContactsContract and the old Contacts
            "call_log",
            "sms", "mms", "mms-sms",
            "com.android.calendar");

    // Not personal data: messaging APIs ask here for a conversation to send a message in, and
    // throw without an answer.
    private static final String PATH_THREAD_ID = "threadID";

    private EmptyPersonalData() {}

    /**
     * Whether a query of a provider has to be answered with nothing. Runs in the process of the
     * provider, during the call.
     *
     * @param context        The context of the provider.
     * @param uri            The queried uri, without a user id.
     * @param callingPackage The app that asks.
     */
    public static boolean appliesTo(Context context, Uri uri, String callingPackage) {
        if (context == null || uri == null || TextUtils.isEmpty(callingPackage)) return false;
        final String authority = uri.getAuthority();
        if (authority == null || !AUTHORITIES.contains(authority)) return false;
        if (uri.getPathSegments().contains(PATH_THREAD_ID)) return false;

        final String packages;
        try {
            packages = Settings.System.getStringForUser(context.getContentResolver(),
                    Settings.System.ZEROONE_FAKE_EMPTY_PACKAGES, UserHandle.getCallingUserId());
        } catch (RuntimeException e) {
            Log.w(TAG, "Failed to read the picked apps", e);
            return false;
        }
        if (TextUtils.isEmpty(packages)) return false;

        for (String packageName : packages.split(",")) {
            if (callingPackage.equals(packageName.trim())) return true;
        }
        return false;
    }
}
