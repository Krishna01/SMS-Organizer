package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.SmsCategory
import com.example.model.ThemeMode
import com.example.model.ThemePalette
import com.example.model.UserPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.smsPrefsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "sms_manager_preferences"
)

class UserPreferencesRepository(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true }

    private object Keys {
        val THEME_PALETTE = stringPreferencesKey("theme_palette")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val AUTO_DELETE_OTPS = booleanPreferencesKey("auto_delete_otps")
        val AUTO_MARK_READ_ON_OTP_COPY = booleanPreferencesKey("auto_mark_read_on_otp_copy")
        val SENSITIVE_OTP_CLIPBOARD = booleanPreferencesKey("sensitive_otp_clipboard")
        val SHOW_OTP_ON_LOCK_SCREEN = booleanPreferencesKey("show_otp_on_lock_screen")
        val LAST_OTP_SWEEP_TS = longPreferencesKey("last_otp_sweep_ts")
        val LAST_OTP_SWEEP_COUNT = intPreferencesKey("last_otp_sweep_count")
        val LAST_BACKUP_TS = longPreferencesKey("last_backup_ts")
        val LAST_BACKUP_SUMMARY = stringPreferencesKey("last_backup_summary")
        val SENDER_OVERRIDES_JSON = stringPreferencesKey("sender_overrides_json")
        val LOCAL_READ_TIMESTAMPS_JSON = stringPreferencesKey("local_read_timestamps_json")
        val LOCAL_UNREAD_THREAD_IDS_JSON = stringPreferencesKey("local_unread_thread_ids_json")
    }

    val preferencesFlow: Flow<UserPreferences> = context.smsPrefsDataStore.data.map { prefs ->
        val palette = prefs[Keys.THEME_PALETTE]
            ?.let { runCatching { ThemePalette.valueOf(it) }.getOrNull() }
            ?: ThemePalette.CRISP_EDITORIAL
        val mode = prefs[Keys.THEME_MODE]
            ?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
            ?: ThemeMode.SYSTEM
        val autoDelete = prefs[Keys.AUTO_DELETE_OTPS] ?: false
        val autoMarkRead = prefs[Keys.AUTO_MARK_READ_ON_OTP_COPY] ?: true
        val sensitiveClip = prefs[Keys.SENSITIVE_OTP_CLIPBOARD] ?: true
        val showOnLockScreen = prefs[Keys.SHOW_OTP_ON_LOCK_SCREEN] ?: false
        val lastSweepTs = prefs[Keys.LAST_OTP_SWEEP_TS] ?: 0L
        val lastSweepCount = prefs[Keys.LAST_OTP_SWEEP_COUNT] ?: 0
        val lastBackupTs = prefs[Keys.LAST_BACKUP_TS] ?: 0L
        val lastBackupSummary = prefs[Keys.LAST_BACKUP_SUMMARY].orEmpty()
        val overrides = decodeOverrides(prefs[Keys.SENDER_OVERRIDES_JSON])
        val localReadTimestamps = decodeLongMap(prefs[Keys.LOCAL_READ_TIMESTAMPS_JSON])
        val localUnreadThreadIds = decodeLongSet(prefs[Keys.LOCAL_UNREAD_THREAD_IDS_JSON])

        UserPreferences(
            themePalette = palette,
            themeMode = mode,
            autoDeleteOtpsEnabled = autoDelete,
            autoMarkReadOnOtpCopy = autoMarkRead,
            sensitiveOtpClipboard = sensitiveClip,
            showOtpOnLockScreen = showOnLockScreen,
            lastOtpSweepTimestamp = lastSweepTs,
            lastOtpSweepCount = lastSweepCount,
            lastBackupTimestamp = lastBackupTs,
            lastBackupSummary = lastBackupSummary,
            senderCategoryOverrides = overrides,
            localReadTimestamps = localReadTimestamps,
            localUnreadThreadIds = localUnreadThreadIds
        )
    }

    suspend fun getCurrentPreferences(): UserPreferences = preferencesFlow.first()

    suspend fun setThemePalette(palette: ThemePalette) {
        context.smsPrefsDataStore.edit { it[Keys.THEME_PALETTE] = palette.name }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.smsPrefsDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setAutoDeleteOtps(enabled: Boolean) {
        context.smsPrefsDataStore.edit { it[Keys.AUTO_DELETE_OTPS] = enabled }
    }

    suspend fun setAutoMarkReadOnOtpCopy(enabled: Boolean) {
        context.smsPrefsDataStore.edit { it[Keys.AUTO_MARK_READ_ON_OTP_COPY] = enabled }
    }

    suspend fun setSensitiveOtpClipboard(enabled: Boolean) {
        context.smsPrefsDataStore.edit { it[Keys.SENSITIVE_OTP_CLIPBOARD] = enabled }
    }

    suspend fun setShowOtpOnLockScreen(enabled: Boolean) {
        context.smsPrefsDataStore.edit { it[Keys.SHOW_OTP_ON_LOCK_SCREEN] = enabled }
    }

    suspend fun recordOtpSweep(deletedCount: Int, timestamp: Long = System.currentTimeMillis()) {
        context.smsPrefsDataStore.edit {
            it[Keys.LAST_OTP_SWEEP_TS] = timestamp
            it[Keys.LAST_OTP_SWEEP_COUNT] = deletedCount
        }
    }

    suspend fun recordBackup(summary: String, timestamp: Long = System.currentTimeMillis()) {
        context.smsPrefsDataStore.edit {
            it[Keys.LAST_BACKUP_TS] = timestamp
            it[Keys.LAST_BACKUP_SUMMARY] = summary
        }
    }

    suspend fun restorePreferences(
        themePalette: ThemePalette,
        themeMode: ThemeMode,
        autoDeleteOtpsEnabled: Boolean,
        autoMarkReadOnOtpCopy: Boolean,
        sensitiveOtpClipboard: Boolean,
        senderCategoryOverrides: Map<String, SmsCategory>
    ) {
        context.smsPrefsDataStore.edit { prefs ->
            prefs[Keys.THEME_PALETTE] = themePalette.name
            prefs[Keys.THEME_MODE] = themeMode.name
            prefs[Keys.AUTO_DELETE_OTPS] = autoDeleteOtpsEnabled
            prefs[Keys.AUTO_MARK_READ_ON_OTP_COPY] = autoMarkReadOnOtpCopy
            prefs[Keys.SENSITIVE_OTP_CLIPBOARD] = sensitiveOtpClipboard
            prefs[Keys.SENDER_OVERRIDES_JSON] = json.encodeToString(
                senderCategoryOverrides.mapValues { it.value.name }
            )
        }
    }

    suspend fun setSenderCategoryOverride(normalizedAddress: String, category: SmsCategory?) {
        setSenderCategoryOverrides(listOf(normalizedAddress), category)
    }

    suspend fun setSenderCategoryOverrides(
        normalizedAddresses: Collection<String>,
        category: SmsCategory?
    ) {
        val valid = normalizedAddresses.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (valid.isEmpty()) return
        context.smsPrefsDataStore.edit { prefs ->
            val current = decodeOverrides(prefs[Keys.SENDER_OVERRIDES_JSON]).toMutableMap()
            valid.forEach { addr ->
                if (category == null) {
                    current.remove(addr)
                } else {
                    current[addr] = category
                }
            }
            val encoded = json.encodeToString(current.mapValues { it.value.name })
            prefs[Keys.SENDER_OVERRIDES_JSON] = encoded
        }
    }

    suspend fun markThreadsLocallyRead(threadTimestamps: Map<Long, Long>) {
        val valid = threadTimestamps.filterKeys { it > 0L }
        if (valid.isEmpty()) return
        context.smsPrefsDataStore.edit { prefs ->
            val currentRead = decodeLongMap(prefs[Keys.LOCAL_READ_TIMESTAMPS_JSON]).toMutableMap()
            val currentUnread = decodeLongSet(prefs[Keys.LOCAL_UNREAD_THREAD_IDS_JSON]).toMutableSet()
            valid.forEach { (threadId, ts) ->
                val prev = currentRead[threadId] ?: 0L
                currentRead[threadId] = maxOf(prev, ts)
                currentUnread.remove(threadId)
            }
            prefs[Keys.LOCAL_READ_TIMESTAMPS_JSON] = json.encodeToString(
                currentRead.mapKeys { it.key.toString() }
            )
            prefs[Keys.LOCAL_UNREAD_THREAD_IDS_JSON] = json.encodeToString(currentUnread.toList())
        }
    }

    suspend fun markThreadsLocallyUnread(threadIds: Collection<Long>) {
        val valid = threadIds.filter { it > 0L }.toSet()
        if (valid.isEmpty()) return
        context.smsPrefsDataStore.edit { prefs ->
            val currentRead = decodeLongMap(prefs[Keys.LOCAL_READ_TIMESTAMPS_JSON]).toMutableMap()
            val currentUnread = decodeLongSet(prefs[Keys.LOCAL_UNREAD_THREAD_IDS_JSON]).toMutableSet()
            valid.forEach { threadId ->
                currentRead.remove(threadId)
                currentUnread.add(threadId)
            }
            prefs[Keys.LOCAL_READ_TIMESTAMPS_JSON] = json.encodeToString(
                currentRead.mapKeys { it.key.toString() }
            )
            prefs[Keys.LOCAL_UNREAD_THREAD_IDS_JSON] = json.encodeToString(currentUnread.toList())
        }
    }

    private fun decodeOverrides(raw: String?): Map<String, SmsCategory> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching {
            val map = json.decodeFromString<Map<String, String>>(raw)
            map.mapNotNull { (address, catName) ->
                runCatching { SmsCategory.valueOf(catName) }.getOrNull()?.let { address to it }
            }.toMap()
        }.getOrDefault(emptyMap())
    }

    private fun decodeLongMap(raw: String?): Map<Long, Long> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching {
            val map = json.decodeFromString<Map<String, Long>>(raw)
            map.mapNotNull { (k, v) -> k.toLongOrNull()?.let { it to v } }.toMap()
        }.getOrDefault(emptyMap())
    }

    private fun decodeLongSet(raw: String?): Set<Long> {
        if (raw.isNullOrBlank()) return emptySet()
        return runCatching {
            json.decodeFromString<List<Long>>(raw).toSet()
        }.getOrDefault(emptySet())
    }
}
