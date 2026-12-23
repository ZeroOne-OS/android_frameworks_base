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

package com.android.wm.shell.common

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager.NameNotFoundException
import android.content.pm.UserInfo
import android.os.UserHandle
import android.os.UserManager
import android.util.Slog
import android.util.SparseArray
import androidx.core.util.size
import com.android.wm.shell.sysui.ShellController
import com.android.wm.shell.sysui.ShellInit
import com.android.wm.shell.sysui.UserChangeListener

/** Manages contexts for the current user's profiles that have the Shell package. */
class UserProfileContexts(
    private val baseContext: Context,
    private val shellController: ShellController,
    shellInit: ShellInit,
) {
    private val currentProfilesContext = SparseArray<Context>()

    private val shellUserId = baseContext.userId

    lateinit var userContext: Context
        private set

    init {
        shellInit.addInitCallback(this::onInit, this)
    }

    private fun onInit() {
        shellController.addUserChangeListener(
            object : UserChangeListener {
                override fun onUserChanged(newUserId: Int, userContext: Context) {
                    currentProfilesContext.clear()
                    this@UserProfileContexts.userContext = userContext
                    currentProfilesContext.put(newUserId, userContext)
                    if (newUserId != shellUserId) {
                        currentProfilesContext.put(shellUserId, baseContext)
                    }
                }

                override fun onUserProfilesChanged(profiles: List<UserInfo>) {
                    updateProfilesContexts(profiles)
                }
            }
        )
        val defaultUserId = ActivityManager.getCurrentUser()
        val userManager = baseContext.getSystemService(UserManager::class.java)
        userContext = baseContext.createContextAsUser(UserHandle.of(defaultUserId), /* flags= */ 0)
        updateProfilesContexts(userManager.getProfiles(defaultUserId))
    }

    private fun updateProfilesContexts(profiles: List<UserInfo>) {
        profiles.forEach { getOrCreate(it.id) }
        val profilesToRemove =
            buildList<Int> {
                for (i in 0..<currentProfilesContext.size) {
                    val userId = currentProfilesContext.keyAt(i)
                    if (userId != shellUserId && profiles.none { it.id == userId }) {
                        add(userId)
                    }
                }
            }
        profilesToRemove.forEach { currentProfilesContext.remove(it) }
    }

    operator fun get(userId: Int): Context? = currentProfilesContext.get(userId)

    /** Returns null when the Shell package is unavailable to this user, such as a clone profile. */
    fun getOrCreate(userId: Int): Context? {
        val context = currentProfilesContext[userId]
        if (context != null) return context
        val profileContext =
            try {
                baseContext.createPackageContextAsUser(
                    baseContext.packageName,
                    /* flags= */ 0,
                    UserHandle.of(userId),
                )
            } catch (_: NameNotFoundException) {
                return null
            }
        currentProfilesContext[userId] = profileContext
        return profileContext
    }

    companion object {
        private val TAG = "UserProfileCtxs"
    }
}
