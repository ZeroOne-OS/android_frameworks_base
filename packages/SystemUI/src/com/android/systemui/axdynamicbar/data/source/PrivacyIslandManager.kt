package com.android.systemui.axdynamicbar.data.source

import android.content.Context
import android.content.pm.PackageManager
import android.util.LruCache
import com.android.systemui.axdynamicbar.model.IslandEvent
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.privacy.PrivacyItem
import com.android.systemui.privacy.PrivacyItemController
import com.android.systemui.privacy.PrivacyType
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Tracks active camera and microphone usage natively via SystemUI's [PrivacyItemController]
 * and publishes an [IslandEvent.Privacy] pill/card showing which apps are using which sensor.
 */
@SysUISingleton
class PrivacyIslandManager
@Inject
constructor(
    @Application private val context: Context,
    private val privacyItemController: PrivacyItemController,
) {
    private val _privacyEvent = MutableStateFlow<IslandEvent.Privacy?>(null)
    val privacyEvent: StateFlow<IslandEvent.Privacy?> = _privacyEvent.asStateFlow()

    private val appLabelCache = LruCache<String, String>(48)
    @Volatile private var listening = false
    @Volatile private var dismissedSignature: String? = null

    private val callback =
        object : PrivacyItemController.Callback {
            override fun onPrivacyItemsChanged(privacyItems: List<PrivacyItem>) {
                updateFromItems(privacyItems)
            }
        }

    fun startListening() {
        if (listening) return
        listening = true
        privacyItemController.addCallback(callback)
    }

    fun stopListening() {
        if (!listening) return
        listening = false
        privacyItemController.removeCallback(callback)
        dismissedSignature = null
        _privacyEvent.value = null
    }

    fun clear() {
        val current = _privacyEvent.value
        if (current != null) {
            dismissedSignature = signatureFor(current)
        }
        _privacyEvent.value = null
    }

    private fun updateFromItems(items: List<PrivacyItem>) {
        val camPkgs = linkedSetOf<String>()
        val micPkgs = linkedSetOf<String>()
        for (item in items) {
            val pkg = item.application.packageName
            if (pkg.isBlank() || pkg == context.packageName) continue
            when (item.privacyType) {
                PrivacyType.TYPE_CAMERA -> camPkgs.add(pkg)
                PrivacyType.TYPE_MICROPHONE -> micPkgs.add(pkg)
                else -> Unit
            }
        }
        if (camPkgs.isEmpty() && micPkgs.isEmpty()) {
            dismissedSignature = null
            _privacyEvent.value = null
            return
        }
        val allPkgs = (camPkgs + micPkgs).distinct()
        val apps =
            allPkgs.map { pkg ->
                IslandEvent.PrivacyApp(
                    packageName = pkg,
                    label = resolveLabel(pkg),
                    usesCamera = pkg in camPkgs,
                    usesMic = pkg in micPkgs,
                )
            }
        val next =
            IslandEvent.Privacy(
                camera = camPkgs.isNotEmpty(),
                mic = micPkgs.isNotEmpty(),
                apps = apps,
            )
        val sig = signatureFor(next)
        if (sig == dismissedSignature) return
        dismissedSignature = null
        _privacyEvent.value = next
    }

    private fun signatureFor(event: IslandEvent.Privacy): String =
        "${event.camera}:${event.mic}:${event.apps.joinToString(",") { "${it.packageName}:${it.usesCamera}:${it.usesMic}" }}"

    private fun resolveLabel(packageName: String): String {
        appLabelCache.get(packageName)?.let { return it }
        val label =
            try {
                val info = context.packageManager.getApplicationInfo(packageName, 0)
                context.packageManager.getApplicationLabel(info).toString().ifBlank { packageName }
            } catch (_: PackageManager.NameNotFoundException) {
                packageName
            } catch (_: Exception) {
                packageName
            }
        appLabelCache.put(packageName, label)
        return label
    }
}
