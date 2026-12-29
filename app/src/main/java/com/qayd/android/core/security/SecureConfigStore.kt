package com.qayd.android.core.security

import android.content.Context
import com.qayd.android.core.model.BlockLogEntry
import com.qayd.android.core.model.PendingChallenge
import com.qayd.android.core.model.QaydConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Atomic, local-only JSON configuration store inside app-private filesDir (excluded from backups).
 * Sensitive secrets inside config and pending challenges are encrypted with Android Keystore AES-256-GCM.
 */
class SecureConfigStore(
    private val context: Context,
    private val secretEncryptor: (String) -> String = KeystoreCrypto::encrypt
) {
    private val configFile = File(context.filesDir, "qayd_config.json")
    private val pendingFile = File(context.filesDir, "qayd_pending.json")
    private val logsFile = File(context.filesDir, "qayd_logs.json")
    private val lock = Any()

    private val _config = MutableStateFlow(loadConfigInternal())
    val config: StateFlow<QaydConfig> = _config.asStateFlow()

    private val _pending = MutableStateFlow(loadPendingInternal())
    val pending: StateFlow<List<PendingChallenge>> = _pending.asStateFlow()

    private val _logs = MutableStateFlow(loadLogsInternal())
    val logs: StateFlow<List<BlockLogEntry>> = _logs.asStateFlow()

    init {
        ensureAccountabilitySecrets()
    }

    private fun ensureAccountabilitySecrets() {
        val current = _config.value
        var acc = current.accountability
        var changed = false
        if (acc.deviceId.isBlank()) {
            acc = acc.copy(deviceId = CryptoPrimitives.generateDeviceId())
            changed = true
        }
        if (acc.partnerSecretEnc.isBlank()) {
            val secretHex = CryptoPrimitives.toHex(CryptoPrimitives.randomBytes(32))
            acc = acc.copy(partnerSecretEnc = secretEncryptor(secretHex))
            changed = true
        }
        if (changed) {
            updateConfig { it.copy(accountability = acc) }
        }
    }

    fun get(): QaydConfig = _config.value

    fun updateConfig(transform: (QaydConfig) -> QaydConfig): QaydConfig {
        synchronized(lock) {
            val updated = transform(_config.value)
            writeAtomic(configFile, updated.toJson().toString(2))
            _config.value = updated
            return updated
        }
    }

    fun savePending(list: List<PendingChallenge>) {
        synchronized(lock) {
            val arr = JSONArray()
            list.forEach { ch ->
                arr.put(JSONObject().apply {
                    put("requestId", ch.requestId)
                    put("remoteRequestUuid", ch.remoteRequestUuid)
                    put("action", ch.action)
                    put("detail", ch.detail)
                    put("targetJson", ch.targetJson)
                    put("targetSha256", ch.targetSha256)
                    put("createdEpochSec", ch.createdEpochSec)
                    put("expiryEpochSec", ch.expiryEpochSec)
                    put("readyAtEpochSec", ch.readyAtEpochSec)
                    put("readyAfterElapsedMs", ch.readyAfterElapsedMs)
                    put("bootCountAtCreation", ch.bootCountAtCreation)
                    put("expectedCodeEnc", ch.expectedCodeEnc)
                })
            }
            writeAtomic(pendingFile, arr.toString(2))
            _pending.value = list
        }
    }

    fun appendLog(entry: BlockLogEntry) {
        synchronized(lock) {
            val updated = (listOf(entry) + _logs.value).take(200)
            val arr = JSONArray()
            updated.forEach { e ->
                arr.put(JSONObject().apply {
                    put("ts", e.timestampEpochSec)
                    put("pkg", e.packageName)
                    put("app", e.appName)
                    put("cat", e.category)
                    put("detail", e.detail)
                })
            }
            writeAtomic(logsFile, arr.toString())
            _logs.value = updated
        }
    }

    fun clearLogs() {
        synchronized(lock) {
            writeAtomic(logsFile, "[]")
            _logs.value = emptyList()
        }
    }

    private fun loadConfigInternal(): QaydConfig {
        return runCatching {
            if (!configFile.exists()) return QaydConfig()
            QaydConfig.fromJson(JSONObject(configFile.readText(Charsets.UTF_8)))
        }.getOrDefault(QaydConfig())
    }

    private fun loadPendingInternal(): List<PendingChallenge> {
        return runCatching {
            if (!pendingFile.exists()) return emptyList()
            val arr = JSONArray(pendingFile.readText(Charsets.UTF_8))
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                PendingChallenge(
                    requestId = o.optString("requestId"),
                    remoteRequestUuid = o.optString("remoteRequestUuid"),
                    action = o.optString("action"),
                    detail = o.optString("detail"),
                    targetJson = o.optString("targetJson"),
                    targetSha256 = o.optString("targetSha256"),
                    createdEpochSec = o.optLong("createdEpochSec"),
                    expiryEpochSec = o.optLong("expiryEpochSec"),
                    readyAtEpochSec = o.optLong("readyAtEpochSec"),
                    readyAfterElapsedMs = o.optLong("readyAfterElapsedMs"),
                    bootCountAtCreation = o.optInt("bootCountAtCreation"),
                    expectedCodeEnc = o.optString("expectedCodeEnc")
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun loadLogsInternal(): List<BlockLogEntry> {
        return runCatching {
            if (!logsFile.exists()) return emptyList()
            val arr = JSONArray(logsFile.readText(Charsets.UTF_8))
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                BlockLogEntry(
                    timestampEpochSec = o.optLong("ts"),
                    packageName = o.optString("pkg"),
                    appName = o.optString("app"),
                    category = o.optString("cat"),
                    detail = o.optString("detail")
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun writeAtomic(target: File, content: String) {
        val tmp = File(target.parentFile, "${target.name}.tmp")
        tmp.writeText(content, Charsets.UTF_8)
        if (!tmp.renameTo(target)) {
            target.writeText(content, Charsets.UTF_8)
            tmp.delete()
        }
    }
}
