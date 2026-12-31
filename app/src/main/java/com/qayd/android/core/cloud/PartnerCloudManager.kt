package com.qayd.android.core.cloud

import android.os.Build
import com.qayd.android.core.model.AccountabilityMode
import com.qayd.android.core.model.AppRole
import com.qayd.android.core.security.KeystoreCrypto
import com.qayd.android.core.security.PartnerCrypto
import com.qayd.android.core.security.PartnerSigningKey
import com.qayd.android.core.security.SecureConfigStore
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONArray
import org.json.JSONObject
import kotlin.coroutines.resume

data class PartnerInviteItem(
    val linkId: String,
    val deviceName: String,
    val deviceCode: String,
    val platform: String,
    val ownerEmail: String,
    val expiresAt: String
)

data class LinkedDeviceItem(
    val linkId: String,
    val deviceName: String,
    val deviceCode: String,
    val platform: String,
    val ownerEmail: String,
    val appVersion: String,
    val lastSeenAt: String,
    val hasRecoveryCode: Boolean,
    val rawDeviceName: String = deviceName,
    val alias: String = ""
)

data class IncomingApprovalRequest(
    val id: String,
    val requestCode: String,
    val linkId: String,
    val deviceName: String,
    val deviceCode: String,
    val platform: String,
    val actionType: String,
    val actionLabel: String,
    val targetSha256: String,
    val createdAt: String,
    val expiresAt: String,
    val rawDeviceName: String = deviceName
)

data class PartnerAlertItem(
    val id: String,
    val deviceName: String,
    val platform: String,
    val severity: String,
    val category: String,
    val title: String,
    val body: String,
    val isRead: Boolean,
    val createdAt: String,
    val linkId: String = "",
    val rawDeviceName: String = deviceName
)

data class PartnerOverview(
    val ok: Boolean,
    val invites: List<PartnerInviteItem> = emptyList(),
    val linkedDevices: List<LinkedDeviceItem> = emptyList(),
    val pendingRequests: List<IncomingApprovalRequest> = emptyList(),
    val alerts: List<PartnerAlertItem> = emptyList(),
    val needsKeyRotation: Boolean = false,
    val error: String = ""
)

class PartnerCloudManager(private val store: SecureConfigStore) {

    private fun deviceLabel(): String =
        "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}".take(64)

    suspend fun fetchFcmTokenOrEmpty(): String = runCatching {
        suspendCancellableCoroutine { cont ->
            FirebaseMessaging.getInstance().token
                .addOnSuccessListener { token -> if (cont.isActive) cont.resume(token ?: "") }
                .addOnFailureListener { if (cont.isActive) cont.resume("") }
        }
    }.getOrDefault("")

    suspend fun ensureFreshAccessToken(): String? {
        val acc = store.get().accountability
        val access = KeystoreCrypto.decrypt(acc.authAccessTokenEnc)
        val refresh = KeystoreCrypto.decrypt(acc.authRefreshTokenEnc)
        if (refresh.isBlank()) return access.takeIf { it.isNotBlank() }

        val refreshed = SupabaseClient.refreshSession(refresh)
        if (refreshed.ok && refreshed.accessToken.isNotBlank()) {
            store.updateConfig { c ->
                c.copy(
                    accountability = c.accountability.copy(
                        ownerAccountEmail = refreshed.email.ifBlank { c.accountability.ownerAccountEmail },
                        authAccessTokenEnc = KeystoreCrypto.encrypt(refreshed.accessToken),
                        authRefreshTokenEnc = KeystoreCrypto.encrypt(refreshed.refreshToken)
                    )
                )
            }
            return refreshed.accessToken
        }
        return access.takeIf { it.isNotBlank() }
    }

    suspend fun saveSessionAndSyncPartnerKey(auth: AuthSessionResult): Pair<Boolean, String> {
        store.updateConfig { c ->
            c.copy(
                accountability = c.accountability.copy(
                    ownerAccountEmail = auth.email,
                    authAccessTokenEnc = KeystoreCrypto.encrypt(auth.accessToken),
                    authRefreshTokenEnc = KeystoreCrypto.encrypt(auth.refreshToken)
                )
            )
        }
        // Register partner signing key + FCM token for receiving requests/alerts
        val pubHex = runCatching { PartnerSigningKey.getPublicKeyXYHex() }.getOrDefault("")
        if (pubHex.length == 128) {
            val fcm = fetchFcmTokenOrEmpty()
            val roleHint = when (store.get().appRole) {
                AppRole.PARTNER_ONLY -> "partner_only"
                AppRole.BOTH -> "both"
                else -> "protected"
            }
            val resp = SupabaseClient.postJson(
                "/functions/v1/partner-link-manage",
                JSONObject()
                    .put("op", "register_partner_device")
                    .put("signPubKeyXYHex", pubHex)
                    .put("fcmToken", fcm)
                    .put("deviceLabel", deviceLabel())
                    .put("roleHint", roleHint),
                bearerJwt = auth.accessToken
            )
            if (resp.ok && resp.json.optBoolean("ok", false)) {
                val keyId = resp.json.optString("partnerKeyId")
                val needsRot = resp.json.optBoolean("needsKeyRotation", false)
                store.updateConfig { c ->
                    c.copy(
                        accountability = c.accountability.copy(
                            myPartnerKeyId = keyId,
                            needsKeyRotationPrompt = needsRot
                        )
                    )
                }
            }
        }
        return true to ""
    }

    suspend fun updateFcmTokenIfSignedIn(newToken: String) {
        val jwt = ensureFreshAccessToken() ?: return
        val pubHex = runCatching { PartnerSigningKey.getPublicKeyXYHex() }.getOrDefault("")
        if (pubHex.length != 128) return
        SupabaseClient.postJson(
            "/functions/v1/partner-link-manage",
            JSONObject()
                .put("op", "register_partner_device")
                .put("signPubKeyXYHex", pubHex)
                .put("fcmToken", newToken)
                .put("deviceLabel", deviceLabel()),
            bearerJwt = jwt
        )
    }

    /** Immediate key rotation when partner moves to a new phone (per user decision!). */
    suspend fun rotatePartnerKeyNow(): Pair<Boolean, String> {
        val jwt = ensureFreshAccessToken() ?: return false to "يرجى تسجيل الدخول أولاً."
        val pubHex = PartnerSigningKey.getPublicKeyXYHex()
        val fcm = fetchFcmTokenOrEmpty()
        val resp = SupabaseClient.postJson(
            "/functions/v1/partner-link-manage",
            JSONObject()
                .put("op", "rotate_partner_key")
                .put("signPubKeyXYHex", pubHex)
                .put("fcmToken", fcm)
                .put("deviceLabel", deviceLabel()),
            bearerJwt = jwt
        )
        if (!resp.ok || !resp.json.optBoolean("ok", false)) {
            return false to resp.error.ifBlank { resp.json.optString("error", "فشل نقل الصلاحية لهذا الهاتف.") }
        }
        val keyId = resp.json.optString("partnerKeyId")
        store.updateConfig { c ->
            c.copy(
                accountability = c.accountability.copy(
                    myPartnerKeyId = keyId,
                    needsKeyRotationPrompt = false
                )
            )
        }
        return true to "تم نقل صلاحية شريك الأمان إلى هذا الهاتف فوراً ✓"
    }

    suspend fun fetchPartnerOverview(): PartnerOverview {
        val jwt = ensureFreshAccessToken()
            ?: return PartnerOverview(false, error = "يرجى تسجيل الدخول بحسابك أولاً.")
        val resp = SupabaseClient.postJson(
            "/functions/v1/partner-link-manage",
            JSONObject().put("op", "list_partner_overview"),
            bearerJwt = jwt
        )
        if (!resp.ok || !resp.json.optBoolean("ok", false)) {
            return PartnerOverview(false, error = resp.error.ifBlank { resp.json.optString("error", "تعذّر تحديث القائمة.") })
        }

        return parsePartnerOverviewJson(
            json = resp.json,
            needsKeyRotation = store.get().accountability.needsKeyRotationPrompt
        )
    }

    suspend fun renameLinkedDevice(linkId: String, alias: String): Pair<Boolean, String> {
        val jwt = ensureFreshAccessToken() ?: return false to "يرجى تسجيل الدخول أولاً."
        val clean = alias.trim().take(60)
        val resp = SupabaseClient.postJson(
            "/functions/v1/partner-link-manage",
            JSONObject()
                .put("op", "rename_linked_device")
                .put("linkId", linkId)
                .put("alias", clean),
            bearerJwt = jwt
        )
        return if (resp.ok && resp.json.optBoolean("ok", false)) {
            true to if (clean.isEmpty()) "تمت استعادة اسم الجهاز الأصلي." else "تم حفظ اسم الجهاز: $clean ✓"
        } else {
            false to resp.error.ifBlank { resp.json.optString("error", "تعذّر تغيير اسم الجهاز.") }
        }
    }

    suspend fun respondToInvite(linkId: String, accept: Boolean): Pair<Boolean, String> {
        val jwt = ensureFreshAccessToken() ?: return false to "يرجى تسجيل الدخول أولاً."
        val body = JSONObject().put("op", if (accept) "accept_invite" else "reject_invite").put("linkId", linkId)
        if (accept) {
            body.put("signPubKeyXYHex", PartnerSigningKey.getPublicKeyXYHex())
            body.put("fcmToken", fetchFcmTokenOrEmpty())
            body.put("deviceLabel", deviceLabel())
        }
        val resp = SupabaseClient.postJson("/functions/v1/partner-link-manage", body, bearerJwt = jwt)
        if (!resp.ok || !resp.json.optBoolean("ok", false)) {
            return false to resp.error.ifBlank { resp.json.optString("error", "تعذّر معالجة الدعوة.") }
        }
        if (accept) {
            val keyId = resp.json.optString("partnerKeyId")
            store.updateConfig { c ->
                c.copy(accountability = c.accountability.copy(myPartnerKeyId = keyId))
            }
        }
        return true to if (accept) "تم قبول ربط الجهاز بنجاح ✓" else "تم رفض الدعوة."
    }

    /**
     * Signs canonical payload with Android Keystore ECDSA P-256 (IEEE P1363 64-byte)
     * and submits partner's Allow ("approved") or Deny ("denied") decision!
     */
    suspend fun decideRequest(req: IncomingApprovalRequest, allow: Boolean): Pair<Boolean, String> {
        val jwt = ensureFreshAccessToken() ?: return false to "يرجى تسجيل الدخول أولاً."
        val keyId = store.get().accountability.myPartnerKeyId
        if (keyId.isBlank()) {
            return false to "اضغط «نقل الصلاحية لهذا الهاتف» أولاً لتفعيل التوقيع الرقمي."
        }
        val decision = if (allow) "approved" else "denied"
        val decidedAt = System.currentTimeMillis() / 1000L
        val canonical = PartnerCrypto.buildCanonicalDecisionPayload(
            requestCode = req.requestCode,
            deviceCode = req.deviceCode,
            actionType = req.actionType,
            targetSha256 = req.targetSha256,
            decision = decision,
            decidedAtEpochSec = decidedAt
        )
        val sigB64 = PartnerSigningKey.signCanonicalDecisionP1363B64(canonical)
        val resp = SupabaseClient.postJson(
            "/functions/v1/request-decide",
            JSONObject()
                .put("requestId", req.id)
                .put("decision", decision)
                .put("signatureP1363B64", sigB64)
                .put("partnerKeyId", keyId)
                .put("decidedAt", decidedAt),
            bearerJwt = jwt
        )
        if (!resp.ok || !resp.json.optBoolean("ok", false)) {
            return false to resp.error.ifBlank { resp.json.optString("error", "تعذّر إرسال القرار.") }
        }
        return true to if (allow) "تمت الموافقة (سماح) وإرسال القرار فوراً ✓" else "تم رفض الطلب."
    }

    suspend fun fetchRecoveryCodeForDevice(linkId: String): Pair<Boolean, String> {
        val jwt = ensureFreshAccessToken() ?: return false to "يرجى تسجيل الدخول أولاً."
        val resp = SupabaseClient.postJson(
            "/functions/v1/partner-link-manage",
            JSONObject().put("op", "get_recovery_code").put("linkId", linkId),
            bearerJwt = jwt
        )
        if (!resp.ok || !resp.json.optBoolean("ok", false)) {
            return false to resp.error.ifBlank { resp.json.optString("error", "لا يوجد رمز طوارئ متاح.") }
        }
        return true to resp.json.optString("recoveryCode")
    }

    suspend fun unlinkDeviceAsPartner(linkId: String): Pair<Boolean, String> {
        val jwt = ensureFreshAccessToken() ?: return false to "يرجى تسجيل الدخول أولاً."
        val resp = SupabaseClient.postJson(
            "/functions/v1/partner-link-manage",
            JSONObject().put("op", "unlink_by_partner").put("linkId", linkId),
            bearerJwt = jwt
        )
        return if (resp.ok && resp.json.optBoolean("ok", false)) {
            true to "تم فك ارتباط الجهاز."
        } else {
            false to resp.error.ifBlank { "تعذّر فك الارتباط." }
        }
    }

    suspend fun markAlertRead(alertId: String): Boolean {
        val jwt = ensureFreshAccessToken() ?: return false
        if (alertId.isBlank()) return false
        val resp = SupabaseClient.postJson(
            "/functions/v1/partner-link-manage",
            JSONObject().put("op", "mark_alert_read").put("alertId", alertId),
            bearerJwt = jwt
        )
        return resp.ok && resp.json.optBoolean("ok", false)
    }

    suspend fun deleteAlert(alertId: String): Boolean {
        val jwt = ensureFreshAccessToken() ?: return false
        if (alertId.isBlank()) return false
        val resp = SupabaseClient.postJson(
            "/functions/v1/partner-link-manage",
            JSONObject().put("op", "delete_alert").put("alertId", alertId),
            bearerJwt = jwt
        )
        return resp.ok && resp.json.optBoolean("ok", false)
    }

    suspend fun deleteAllAlerts(): Boolean {
        val jwt = ensureFreshAccessToken() ?: return false
        val resp = SupabaseClient.postJson(
            "/functions/v1/partner-link-manage",
            JSONObject().put("op", "delete_all_alerts"),
            bearerJwt = jwt
        )
        return resp.ok && resp.json.optBoolean("ok", false)
    }

    // ---------- Protected Android Device Operations (Standalone Android-to-Android!) ----------

    suspend fun registerThisAndroidAsProtectedDevice(appVersion: String): Pair<Boolean, String> {
        val jwt = ensureFreshAccessToken() ?: return false to "سجّل الدخول أولاً."
        val cfg = store.get()
        val resp = SupabaseClient.postJson(
            "/functions/v1/device-register",
            JSONObject()
                .put("deviceCode", cfg.accountability.deviceId)
                .put("deviceName", deviceLabel())
                .put("platform", "android")
                .put("appVersion", appVersion),
            bearerJwt = jwt
        )
        if (!resp.ok || !resp.json.optBoolean("ok", false)) {
            return false to resp.error.ifBlank { resp.json.optString("error", "فشل تسجيل الهاتف.") }
        }
        val devToken = resp.json.optString("deviceToken")
        store.updateConfig { c ->
            c.copy(
                accountability = c.accountability.copy(
                    supabaseDeviceUuid = resp.json.optString("deviceUuid"),
                    deviceTokenEnc = KeystoreCrypto.encrypt(devToken),
                    ownerAccountEmail = resp.json.optString("ownerEmail", c.accountability.ownerAccountEmail)
                )
            )
        }
        return true to ""
    }

    suspend fun sendInviteFromThisAndroid(partnerEmail: String, partnerName: String): Pair<Boolean, String> {
        val devToken = KeystoreCrypto.decrypt(store.get().accountability.deviceTokenEnc)
        if (devToken.isBlank()) return false to "سجّل الدخول بحسابك أولاً."
        val resp = SupabaseClient.postJson(
            "/functions/v1/partner-link-manage",
            JSONObject()
                .put("op", "send_invite")
                .put("partnerEmail", partnerEmail.trim().lowercase())
                .put("partnerName", partnerName.trim()),
            deviceToken = devToken
        )
        if (!resp.ok || !resp.json.optBoolean("ok", false)) {
            return false to resp.error.ifBlank { resp.json.optString("error", "تعذّر إرسال الدعوة.") }
        }
        store.updateConfig { c ->
            c.copy(
                accountability = c.accountability.copy(
                    partnerLinkId = resp.json.optString("linkId"),
                    partnerLinkStatus = "pending",
                    partnerAccountEmail = resp.json.optString("partnerEmail", partnerEmail.trim().lowercase()),
                    partnerName = partnerName.trim()
                )
            )
        }
        val accountExists = resp.json.optBoolean("partnerAccountExists", true)
        val warning = resp.json.optString("warning").trim()
        return if (!accountExists) {
            true to warning.ifBlank { "تنبيه: لا يوجد حساب قَيد مسجّل بهذا البريد الإلكتروني حتى الآن — تأكد من صحة الإملاء أو أن الشريك أنشأ حسابه." }
        } else {
            true to "تم إرسال دعوة الربط — اطلب من الشريك قبولها من تطبيقه."
        }
    }

    suspend fun cancelPendingInviteFromThisAndroid(): Pair<Boolean, String> {
        val devToken = KeystoreCrypto.decrypt(store.get().accountability.deviceTokenEnc)
        if (devToken.isNotBlank()) {
            SupabaseClient.postJson(
                "/functions/v1/partner-link-manage",
                JSONObject().put("op", "cancel_invite"),
                deviceToken = devToken
            )
        }
        store.updateConfig { c ->
            c.copy(
                accountability = c.accountability.copy(
                    partnerLinkId = "",
                    partnerLinkStatus = "none",
                    partnerAccountEmail = ""
                )
            )
        }
        return true to "تم إلغاء دعوة الربط."
    }

    suspend fun submitRequestFromThisAndroid(
        requestCode: String,
        actionType: String,
        actionLabel: String,
        targetSha256: String
    ): Pair<Boolean, String> {
        val devToken = KeystoreCrypto.decrypt(store.get().accountability.deviceTokenEnc)
        if (devToken.isBlank()) return false to "هذا الهاتف غير مسجّل بحساب قَيد."
        val resp = SupabaseClient.postJson(
            "/functions/v1/request-create",
            JSONObject()
                .put("requestCode", requestCode)
                .put("actionType", actionType)
                .put("actionLabel", actionLabel)
                .put("targetSha256", targetSha256),
            deviceToken = devToken
        )
        return if (resp.ok && resp.json.optBoolean("ok", false)) {
            true to resp.json.optString("remoteRequestUuid")
        } else {
            false to resp.error.ifBlank { resp.json.optString("error", "تعذّر إرسال الطلب إلى الشريك.") }
        }
    }

    suspend fun cancelRequestFromThisAndroid(requestCode: String) {
        val devToken = KeystoreCrypto.decrypt(store.get().accountability.deviceTokenEnc)
        if (devToken.isBlank()) return
        SupabaseClient.postJson(
            "/functions/v1/device-sync",
            JSONObject().put("op", "cancel_request").put("requestCode", requestCode),
            deviceToken = devToken
        )
    }

    suspend fun markDecisionConsumed(requestCode: String) {
        val devToken = KeystoreCrypto.decrypt(store.get().accountability.deviceTokenEnc)
        if (devToken.isBlank()) return
        SupabaseClient.postJson(
            "/functions/v1/device-sync",
            JSONObject().put("op", "mark_consumed").put("requestCode", requestCode),
            deviceToken = devToken
        )
    }

    suspend fun uploadRecoveryCode(plainCode: String): Pair<Boolean, String> {
        val devToken = KeystoreCrypto.decrypt(store.get().accountability.deviceTokenEnc)
        if (devToken.isBlank()) return false to "الهاتف غير مسجّل بحساب قَيد."
        val resp = SupabaseClient.postJson(
            "/functions/v1/device-sync",
            JSONObject().put("op", "store_recovery_code").put("recoveryCode", plainCode),
            deviceToken = devToken
        )
        return if (resp.ok) true to "" else false to resp.error.ifBlank { "فشل رفع رمز الطوارئ." }
    }

    suspend fun notifyRecoveryConsumed() {
        val devToken = KeystoreCrypto.decrypt(store.get().accountability.deviceTokenEnc)
        if (devToken.isBlank()) return
        SupabaseClient.postJson(
            "/functions/v1/device-sync",
            JSONObject().put("op", "recovery_consumed_alert"),
            deviceToken = devToken
        )
    }

    suspend fun unlinkProtectedDevice() {
        val devToken = KeystoreCrypto.decrypt(store.get().accountability.deviceTokenEnc)
        if (devToken.isBlank()) return
        SupabaseClient.postJson(
            "/functions/v1/device-sync",
            JSONObject().put("op", "unlink"),
            deviceToken = devToken
        )
    }

    suspend fun sendAlertFromThisAndroid(severity: String, category: String, title: String, body: String) {
        val devToken = KeystoreCrypto.decrypt(store.get().accountability.deviceTokenEnc)
        if (devToken.isBlank()) return
        SupabaseClient.postJson(
            "/functions/v1/alert-send",
            JSONObject()
                .put("severity", severity)
                .put("category", category)
                .put("title", title)
                .put("body", body),
            deviceToken = devToken
        )
    }

    suspend fun syncProtectedDevice(): CloudHttpResponse {
        val devToken = KeystoreCrypto.decrypt(store.get().accountability.deviceTokenEnc)
        if (devToken.isBlank()) return CloudHttpResponse(false, 0, "", error = "Not registered")
        return SupabaseClient.postJson(
            "/functions/v1/device-sync",
            JSONObject()
                .put("op", "sync")
                .put("appVersion", com.qayd.android.BuildConfig.VERSION_NAME),
            deviceToken = devToken
        )
    }

    /**
     * Applies server link state atomically.
     * Whenever the server reports an active partner link with a valid 128-hex ECDSA P-256 key,
     * ALWAYS enforce mode = MOBILE_APP, isArmed = true, protectionEnabled = true, and
     * strictTamperLock = true so nothing can silently stay unlocked after linking!
     *
     * Returns: "activated" | "revoked" | "unchanged"
     */
    fun applyLinkUpdateFromSync(link: JSONObject): String {
        val st = link.optString("status", "none")
        val linkId = link.optString("id")
        val pEmail = link.optString("partnerEmail")
        val pName = link.optString("partnerName")
        val pPub = link.optString("partnerSignPubKeyXYHex")
        val pKeyId = link.optString("partnerKeyId")
        val prevCfg = store.get()
        val oldStatus = prevCfg.accountability.partnerLinkStatus

        if (st == "active" && linkId.isNotBlank() && pPub.length == 128) {
            val wasNotFullyLocked = oldStatus != "active" ||
                !prevCfg.accountability.isArmed ||
                prevCfg.accountability.mode != AccountabilityMode.MOBILE_APP ||
                !prevCfg.protectionEnabled ||
                !prevCfg.strictTamperLock ||
                prevCfg.accountability.partnerSignPubKeyHex != pPub
            store.updateConfig { c ->
                c.copy(
                    protectionEnabled = true,
                    strictTamperLock = true,
                    accountability = c.accountability.copy(
                        mode = AccountabilityMode.MOBILE_APP,
                        isArmed = true,
                        partnerLinkStatus = "active",
                        partnerLinkId = linkId,
                        partnerAccountEmail = pEmail,
                        partnerName = pName.ifBlank { c.accountability.partnerName },
                        partnerSignPubKeyHex = pPub,
                        partnerKeyId = pKeyId
                    )
                )
            }
            return if (wasNotFullyLocked) "activated" else "unchanged"
        }

        if (st in listOf("revoked", "rejected", "expired") && oldStatus in listOf("active", "pending")) {
            store.updateConfig { c ->
                c.copy(
                    accountability = c.accountability.copy(
                        partnerLinkStatus = st,
                        isArmed = if (st == "revoked") false else c.accountability.isArmed,
                        partnerSignPubKeyHex = if (st == "revoked") "" else c.accountability.partnerSignPubKeyHex,
                        partnerKeyId = if (st == "revoked") "" else c.accountability.partnerKeyId
                    )
                )
            }
            return if (st == "revoked") "revoked" else "unchanged"
        }
        return "unchanged"
    }

    companion object {
        private fun <T> parseJsonArray(arr: JSONArray?, mapper: (JSONObject) -> T): List<T> {
            if (arr == null) return emptyList()
            return buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(mapper(o))
                }
            }
        }

        internal fun parsePartnerOverviewJson(json: JSONObject, needsKeyRotation: Boolean = false): PartnerOverview {
            val invites = parseJsonArray(json.optJSONArray("invites")) { o ->
                val d = o.optJSONObject("devices")
                PartnerInviteItem(
                    linkId = o.optString("id"),
                    deviceName = d?.optString("device_name").orEmpty().ifBlank { "جهاز قيد" },
                    deviceCode = d?.optString("device_code").orEmpty(),
                    platform = d?.optString("platform").orEmpty().ifBlank { "windows" },
                    ownerEmail = o.optString("owner_email_lower"),
                    expiresAt = o.optString("invite_expires_at")
                )
            }
            val devices = parseJsonArray(json.optJSONArray("linkedDevices")) { o ->
                val d = o.optJSONObject("devices")
                val rawName = d?.optString("device_name").orEmpty().ifBlank { "جهاز قيد" }
                val alias = o.optString("partner_device_alias").trim()
                LinkedDeviceItem(
                    linkId = o.optString("id"),
                    deviceName = alias.ifBlank { rawName },
                    deviceCode = d?.optString("device_code").orEmpty(),
                    platform = d?.optString("platform").orEmpty().ifBlank { "windows" },
                    ownerEmail = o.optString("owner_email_lower"),
                    appVersion = d?.optString("app_version").orEmpty(),
                    lastSeenAt = d?.optString("last_seen_at").orEmpty(),
                    hasRecoveryCode = o.optBoolean("hasRecoveryCode", false),
                    rawDeviceName = rawName,
                    alias = alias
                )
            }
            val requests = parseJsonArray(json.optJSONArray("pendingRequests")) { o ->
                val d = o.optJSONObject("devices")
                val pl = o.optJSONObject("partner_links")
                val rawName = d?.optString("device_name").orEmpty().ifBlank { "جهاز قيد" }
                val alias = pl?.optString("partner_device_alias").orEmpty().trim()
                IncomingApprovalRequest(
                    id = o.optString("id"),
                    requestCode = o.optString("request_code"),
                    linkId = o.optString("link_id"),
                    deviceName = alias.ifBlank { rawName },
                    deviceCode = d?.optString("device_code").orEmpty(),
                    platform = d?.optString("platform").orEmpty().ifBlank { "windows" },
                    actionType = o.optString("action_type"),
                    actionLabel = o.optString("action_label"),
                    targetSha256 = o.optString("target_sha256"),
                    createdAt = o.optString("created_at"),
                    expiresAt = o.optString("expires_at"),
                    rawDeviceName = rawName
                )
            }
            val alerts = parseJsonArray(json.optJSONArray("alerts")) { o ->
                val d = o.optJSONObject("devices")
                val pl = o.optJSONObject("partner_links")
                val rawName = d?.optString("device_name").orEmpty().ifBlank { "جهاز قيد" }
                val alias = pl?.optString("partner_device_alias").orEmpty().trim()
                PartnerAlertItem(
                    id = o.optString("id"),
                    deviceName = alias.ifBlank { rawName },
                    platform = d?.optString("platform").orEmpty(),
                    severity = o.optString("severity", "warning"),
                    category = o.optString("category"),
                    title = o.optString("title"),
                    body = o.optString("body"),
                    isRead = !o.isNull("read_at") && o.optString("read_at").isNotBlank(),
                    createdAt = o.optString("created_at"),
                    linkId = o.optString("link_id"),
                    rawDeviceName = rawName
                )
            }
            return PartnerOverview(
                ok = true,
                invites = invites,
                linkedDevices = devices,
                pendingRequests = requests,
                alerts = alerts,
                needsKeyRotation = needsKeyRotation
            )
        }
    }
}
