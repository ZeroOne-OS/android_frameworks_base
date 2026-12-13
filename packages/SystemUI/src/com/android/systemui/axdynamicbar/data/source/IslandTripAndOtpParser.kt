package com.android.systemui.axdynamicbar.data.source

import android.app.Notification
import android.graphics.drawable.Drawable
import android.service.notification.StatusBarNotification
import com.android.systemui.axdynamicbar.model.IslandEvent
import java.util.concurrent.ConcurrentHashMap

/**
 * On-device notification parsers for:
 *  1) Rides & Deliveries ([IslandEvent.Trip]) supporting Indonesian & global apps
 *     (Gojek, Grab, ShopeeFood, Maxim, inDrive, Uber, DiDi, DoorDash, Rappi, Amazon, etc.)
 *  2) Universal OTP / Verification Code extraction ([IslandEvent.Otp]) across EN & ID alerts.
 */
internal object IslandTripAndOtpParser {

    private val RIDE_APPS =
        setOf(
            "com.gojek.app",
            "com.grabtaxi.passenger",
            "com.taxsee.taxsee", // Maxim
            "sinet.startup.inDriver",
            "com.ubercab",
            "me.lyft.android",
            "com.xiaojukeji.didi.global.customer",
            "com.didiglobal.passenger",
            "com.cabify.rider",
            "ee.mtakso.client", // Bolt
            "com.bluebirdgroup.mobile",
        )

    private val FOOD_APPS =
        setOf(
            "com.ubercab.eats",
            "com.dd.doordash",
            "com.grability.rappi",
            "com.grubhub.android",
            "com.deliveroo.orderapp",
            "com.global.foodpanda.android",
            "com.pedidosya",
            "br.com.brainweb.ifood",
            "com.glovo",
            "com.shopee.id", // ShopeeFood ongoing order
        )

    private val PACKAGE_APPS =
        setOf(
            "com.amazon.mShop.android.shopping",
            "com.tokopedia.tkpd",
            "com.lazada.android",
            "com.jntexpress.android",
            "com.jne.myjne",
            "com.sicepat.android",
            "com.fedex.ida.android",
            "com.ups.mobile.android",
        )

    private val FOOD_HINTS =
        Regex(
            """\b(gofood|grabfood|shopeefood|food|makanan|pesanan|restoran|resto|kitchen|dapur|kurir makanan|order|preparing|disiapkan|dimasak|diantar)\b""",
            RegexOption.IGNORE_CASE,
        )

    private val RIDE_HINTS =
        Regex(
            """\b(goride|gocar|grabcar|grabbike|driver|pengemudi|supir|ojek|taksi|taxi|pickup|jemput|menjemput|perjalanan|trip|plat|nopol|arriving|menuju lokasi)\b""",
            RegexOption.IGNORE_CASE,
        )

    private val PACKAGE_HINTS =
        Regex(
            """\b(gosend|grabexpress|paket|kurir|pengiriman|dikirim|shipment|package|parcel|delivery|out for delivery|delivered)\b""",
            RegexOption.IGNORE_CASE,
        )

    private val ETA_MINUTES =
        Regex("""\b(\d{1,3})\s*(?:mnt|menit|min|mins|minute|minutes)\b""", RegexOption.IGNORE_CASE)
    private val ETA_CLOCK =
        Regex("""\b(\d{1,2}[:.]\d{2})\s*(?:WIB|WITA|WIT|AM|PM)?\b""", RegexOption.IGNORE_CASE)

    // Supports Indonesian license plates (e.g. "B 1234 XYZ", "D 4567 AB") and international plates.
    private val PLATE_ID =
        Regex("""\b([A-Z]{1,2}\s+\d{1,4}\s+[A-Z]{1,3})\b""")
    private val PLATE_GENERIC =
        Regex("""\b(?=[A-Z0-9-]{5,9}\b)(?=[A-Z0-9-]*\d)(?=[A-Z0-9-]*[A-Z])[A-Z0-9]{2,4}-?[A-Z0-9]{2,4}\b""")

    private val DRIVER_REGEX =
        Regex(
            """\b([A-Z][a-zA-Z]{2,}(?:\s+[A-Z][a-zA-Z]{2,})?)\s+(?:sedang|menuju|tiba|sampai|diantar|is|will|arrives|has|heading)\b"""
        )

    private data class StageMemory(val stage: Int, val timestampMs: Long)
    private val stageByKey = ConcurrentHashMap<String, StageMemory>()
    private const val STAGE_TTL_MS = 3L * 60L * 60L * 1000L

    fun forgetTrip(key: String) {
        stageByKey.remove(key)
    }

    fun clearAllTrips() {
        stageByKey.clear()
    }

    fun parseTrip(
        sbn: StatusBarNotification,
        title: String,
        text: String,
        appName: String,
        appIcon: Drawable?,
        actions: List<IslandEvent.NotificationAction>,
    ): IslandEvent.Trip? {
        val pkg = sbn.packageName ?: return null
        val combined = "$title $text".trim()
        if (combined.length < 4) return null

        val type =
            when {
                pkg in RIDE_APPS -> {
                    when {
                        FOOD_HINTS.containsMatchIn(combined) -> IslandEvent.TripType.FOOD
                        PACKAGE_HINTS.containsMatchIn(combined) -> IslandEvent.TripType.PACKAGE
                        else -> IslandEvent.TripType.RIDE
                    }
                }
                pkg in FOOD_APPS -> {
                    if (FOOD_HINTS.containsMatchIn(combined) || pkg != "com.shopee.id") {
                        IslandEvent.TripType.FOOD
                    } else if (PACKAGE_HINTS.containsMatchIn(combined)) {
                        IslandEvent.TripType.PACKAGE
                    } else {
                        return null
                    }
                }
                pkg in PACKAGE_APPS -> {
                    if (PACKAGE_HINTS.containsMatchIn(combined)) IslandEvent.TripType.PACKAGE
                    else return null
                }
                else -> return null
            }

        val rawStage = detectStage(type, combined.lowercase())
        val now = System.currentTimeMillis()
        val prev = stageByKey[sbn.key]
        val stage =
            if (prev != null && now - prev.timestampMs < STAGE_TTL_MS) {
                maxOf(prev.stage, rawStage)
            } else {
                rawStage
            }
        stageByKey[sbn.key] = StageMemory(stage, now)

        val eta =
            ETA_MINUTES.find(combined)?.let { "${it.groupValues[1]} min" }
                ?: ETA_CLOCK.find(combined)?.groupValues?.getOrNull(1)

        val plate =
            PLATE_ID.find(combined)?.groupValues?.getOrNull(1)
                ?: PLATE_GENERIC.find(combined)?.value?.takeIf { !it.matches(Regex("\\d+")) }

        val driver = DRIVER_REGEX.find(combined)?.groupValues?.getOrNull(1)?.take(28)

        return IslandEvent.Trip(
            type = type,
            appName = appName,
            title = title.ifBlank { appName },
            text = text,
            eta = eta,
            stage = stage.coerceIn(0, 3),
            driver = driver,
            plate = plate,
            appIcon = appIcon,
            sbn = sbn,
            actions = actions,
        )
    }

    private fun detectStage(type: IslandEvent.TripType, lower: String): Int {
        fun has(vararg words: String): Boolean = words.any { lower.contains(it) }
        return when (type) {
            IslandEvent.TripType.RIDE ->
                when {
                    has("arrived", "tiba", "sampai", "selesai", "completed", "has arrived", "sudah tiba") -> 3
                    has("on trip", "on the way", "dalam perjalanan", "menuju tujuan", "heading to", "dropping off") -> 2
                    has("arriving", "menjemput", "menuju lokasi", "on their way", "driver ditemukan", "coming", "mendekat") -> 1
                    else -> 0
                }
            IslandEvent.TripType.FOOD ->
                when {
                    has("delivered", "selesai", "pesanan tiba", "sudah sampai", "enjoy your", "terkirim") -> 3
                    has("on the way", "diantar", "dalam perjalanan", "picked up", "menuju kamu", "kurir menuju", "arriving", "hampir sampai") -> 2
                    has("preparing", "cooking", "disiapkan", "diproses", "dimasak", "making", "restoran", "kitchen") -> 1
                    else -> 0
                }
            IslandEvent.TripType.PACKAGE ->
                when {
                    has("delivered", "diterima", "terkirim", "sampai", "selesai") -> 3
                    has("out for delivery", "sedang diantar", "kurir menuju", "arriving today", "dalam pengantaran") -> 2
                    has("shipped", "dikirim", "in transit", "dalam perjalanan", "dispatched") -> 1
                    else -> 0
                }
        }
    }

    // --- Universal OTP / Verification Code parser ---

    private val OTP_CONTEXT =
        Regex(
            """\b(otp|kode|verifikasi|verification|verify|passcode|pin|token|code|one[\s-]?time|2fa|auth|login|masuk|rahasia|security code|confirmation code|kode keamanan|kode masuk)\b""",
            RegexOption.IGNORE_CASE,
        )

    private val OTP_EXPLICIT =
        Regex(
            """(?i)(?:otp|kode(?:\s+\w+){0,2}|code(?:\s+\w+){0,2}|pin|token|passcode)\s*(?:adalah|anda|kamu|is|:|=|-)?\s*([A-Z0-9]{4,8}|\d{3}[-\s]\d{3})\b"""
        )

    private val OTP_STANDALONE = Regex("""\b(\d{4,8}|\d{3}-\d{3})\b""")
    private val MONEY_OR_DATE = Regex("""(?i)(?:rp\.?|idr|\$|usd|eur|20[2-3]\d)\s*$""")

    fun parseOtp(
        sbn: StatusBarNotification,
        title: String?,
        text: String?,
        appName: String,
        appIcon: Drawable?,
    ): IslandEvent.Otp? {
        val notif = sbn.notification ?: return null
        if (notif.visibility == Notification.VISIBILITY_SECRET) return null
        val combined = listOfNotNull(title, text).joinToString(" ").trim()
        if (combined.length < 6 || combined.length > 600) return null
        if (!OTP_CONTEXT.containsMatchIn(combined)) return null

        val rawCode =
            OTP_EXPLICIT.find(combined)?.groupValues?.getOrNull(1)?.takeIf { it.any(Char::isDigit) }
                ?: OTP_STANDALONE.findAll(combined)
                    .mapNotNull { match ->
                        val candidate = match.groupValues[1]
                        val before = combined.substring(0, match.range.first).trimEnd()
                        if (MONEY_OR_DATE.containsMatchIn(before)) return@mapNotNull null
                        val digits = candidate.filter(Char::isDigit)
                        if (digits.length !in 4..8) return@mapNotNull null
                        if (digits.length == 4 && digits.toIntOrNull() in 1990..2035) return@mapNotNull null
                        candidate
                    }
                    .firstOrNull()
                ?: return null

        val cleanCode = rawCode.replace(" ", "").replace("-", "")
        if (cleanCode.length !in 4..8 || !cleanCode.any(Char::isDigit)) return null

        return IslandEvent.Otp(
            code = cleanCode,
            sender = title?.takeIf { it.isNotBlank() } ?: appName,
            appName = appName,
            appIcon = appIcon,
            key = sbn.key,
            sbn = sbn,
        )
    }
}
