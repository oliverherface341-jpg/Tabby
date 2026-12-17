package com.example.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.tabulaSettingsStore: DataStore<Preferences> by preferencesDataStore(name = "tabula_settings")

enum class CapacityPreset(
    val label: String,
    val maxTriples: Int,
    val maxDocs: Int,
    val inferenceHops: Int,
    val crawlDepth: Int,
    val memoryBankLimit: Int
) {
    COMPACT("Compact", 250, 40, 1, 1, 75),
    STANDARD("Standard", 1000, 120, 2, 2, 300),
    EXTENDED("Extended", 5000, 400, 3, 2, 800),
    RESEARCH("Large", 15000, 1000, 3, 3, 2000),
    CUSTOM("Custom", 1000, 120, 2, 2, 300)
}

data class TabulaSettings(
    val useGoogleDrive: Boolean = false,
    val autoSyncDrive: Boolean = true,
    val driveFileId: String = "",
    val driveAccountEmail: String = "",
    val lastDriveSyncAt: Long = 0L,
    val lastDeviceBackupAt: Long = 0L,
    val capacityPreset: CapacityPreset = CapacityPreset.STANDARD,
    val maxTriplesCapacity: Int = CapacityPreset.STANDARD.maxTriples,
    val maxDocumentsCapacity: Int = CapacityPreset.STANDARD.maxDocs,
    val inferenceHops: Int = CapacityPreset.STANDARD.inferenceHops,
    val crawlDepth: Int = CapacityPreset.STANDARD.crawlDepth,
    val memoryBankLimit: Int = CapacityPreset.STANDARD.memoryBankLimit,
    val p2pEnabled: Boolean = false,
    val p2pNodeAlias: String = "Tabula-Node",
    val p2pFriendKey: String = "",
    val p2pShareTaughtFacts: Boolean = true,
    val p2pShareWebFacts: Boolean = false,
    val p2pShareMemoryBank: Boolean = true
)

class SettingsRepository(private val context: Context) {

    private object Keys {
        val USE_GOOGLE_DRIVE = booleanPreferencesKey("use_google_drive")
        val AUTO_SYNC_DRIVE = booleanPreferencesKey("auto_sync_drive")
        val DRIVE_FILE_ID = stringPreferencesKey("drive_file_id")
        val DRIVE_ACCOUNT_EMAIL = stringPreferencesKey("drive_account_email")
        val LAST_DRIVE_SYNC_AT = longPreferencesKey("last_drive_sync_at")
        val LAST_DEVICE_BACKUP_AT = longPreferencesKey("last_device_backup_at")
        val CAPACITY_PRESET = stringPreferencesKey("capacity_preset")
        val MAX_TRIPLES = intPreferencesKey("max_triples_capacity")
        val MAX_DOCUMENTS = intPreferencesKey("max_documents_capacity")
        val INFERENCE_HOPS = intPreferencesKey("inference_hops")
        val CRAWL_DEPTH = intPreferencesKey("crawl_depth")
        val MEMORY_BANK_LIMIT = intPreferencesKey("memory_bank_limit")
        val P2P_ENABLED = booleanPreferencesKey("p2p_enabled")
        val P2P_NODE_ALIAS = stringPreferencesKey("p2p_node_alias")
        val P2P_FRIEND_KEY = stringPreferencesKey("p2p_friend_key")
        val P2P_SHARE_TAUGHT = booleanPreferencesKey("p2p_share_taught")
        val P2P_SHARE_WEB = booleanPreferencesKey("p2p_share_web")
        val P2P_SHARE_MEMORY = booleanPreferencesKey("p2p_share_memory")
    }

    val settingsFlow: Flow<TabulaSettings> = context.tabulaSettingsStore.data.map { prefs ->
        val presetName = prefs[Keys.CAPACITY_PRESET] ?: CapacityPreset.STANDARD.name
        val preset = CapacityPreset.entries.firstOrNull { it.name == presetName } ?: CapacityPreset.STANDARD
        TabulaSettings(
            useGoogleDrive = prefs[Keys.USE_GOOGLE_DRIVE] ?: false,
            autoSyncDrive = prefs[Keys.AUTO_SYNC_DRIVE] ?: true,
            driveFileId = prefs[Keys.DRIVE_FILE_ID] ?: "",
            driveAccountEmail = prefs[Keys.DRIVE_ACCOUNT_EMAIL] ?: "",
            lastDriveSyncAt = prefs[Keys.LAST_DRIVE_SYNC_AT] ?: 0L,
            lastDeviceBackupAt = prefs[Keys.LAST_DEVICE_BACKUP_AT] ?: 0L,
            capacityPreset = preset,
            maxTriplesCapacity = (prefs[Keys.MAX_TRIPLES] ?: preset.maxTriples).coerceIn(250, 25000),
            maxDocumentsCapacity = (prefs[Keys.MAX_DOCUMENTS] ?: preset.maxDocs).coerceIn(20, 1000),
            inferenceHops = (prefs[Keys.INFERENCE_HOPS] ?: preset.inferenceHops).coerceIn(1, 3),
            crawlDepth = (prefs[Keys.CRAWL_DEPTH] ?: preset.crawlDepth).coerceIn(1, 3),
            memoryBankLimit = (prefs[Keys.MEMORY_BANK_LIMIT] ?: preset.memoryBankLimit).coerceIn(50, 2000),
            p2pEnabled = prefs[Keys.P2P_ENABLED] ?: false,
            p2pNodeAlias = prefs[Keys.P2P_NODE_ALIAS] ?: "Tabula-Node",
            p2pFriendKey = prefs[Keys.P2P_FRIEND_KEY] ?: "",
            p2pShareTaughtFacts = prefs[Keys.P2P_SHARE_TAUGHT] ?: true,
            p2pShareWebFacts = prefs[Keys.P2P_SHARE_WEB] ?: false,
            p2pShareMemoryBank = prefs[Keys.P2P_SHARE_MEMORY] ?: true
        )
    }

    suspend fun setUseGoogleDrive(enabled: Boolean) {
        context.tabulaSettingsStore.edit { it[Keys.USE_GOOGLE_DRIVE] = enabled }
    }

    suspend fun setAutoSyncDrive(enabled: Boolean) {
        context.tabulaSettingsStore.edit { it[Keys.AUTO_SYNC_DRIVE] = enabled }
    }

    suspend fun updateDriveMetadata(fileId: String?, email: String?, syncedAt: Long?) {
        context.tabulaSettingsStore.edit { prefs ->
            if (fileId != null) prefs[Keys.DRIVE_FILE_ID] = fileId
            if (email != null) prefs[Keys.DRIVE_ACCOUNT_EMAIL] = email
            if (syncedAt != null) prefs[Keys.LAST_DRIVE_SYNC_AT] = syncedAt
        }
    }

    suspend fun clearDriveMetadata() {
        context.tabulaSettingsStore.edit { prefs ->
            prefs[Keys.USE_GOOGLE_DRIVE] = false
            prefs[Keys.DRIVE_FILE_ID] = ""
            prefs[Keys.DRIVE_ACCOUNT_EMAIL] = ""
        }
    }

    suspend fun setDeviceBackupTimestamp(timestamp: Long) {
        context.tabulaSettingsStore.edit { it[Keys.LAST_DEVICE_BACKUP_AT] = timestamp }
    }

    suspend fun applyCapacityPreset(preset: CapacityPreset) {
        if (preset == CapacityPreset.CUSTOM) return
        context.tabulaSettingsStore.edit { prefs ->
            prefs[Keys.CAPACITY_PRESET] = preset.name
            prefs[Keys.MAX_TRIPLES] = preset.maxTriples
            prefs[Keys.MAX_DOCUMENTS] = preset.maxDocs
            prefs[Keys.INFERENCE_HOPS] = preset.inferenceHops
            prefs[Keys.CRAWL_DEPTH] = preset.crawlDepth
            prefs[Keys.MEMORY_BANK_LIMIT] = preset.memoryBankLimit
        }
    }

    suspend fun updateCustomParameters(
        maxTriples: Int,
        maxDocuments: Int,
        inferenceHops: Int,
        crawlDepth: Int,
        memoryBankLimit: Int
    ) {
        context.tabulaSettingsStore.edit { prefs ->
            prefs[Keys.CAPACITY_PRESET] = CapacityPreset.CUSTOM.name
            prefs[Keys.MAX_TRIPLES] = maxTriples.coerceIn(250, 25000)
            prefs[Keys.MAX_DOCUMENTS] = maxDocuments.coerceIn(20, 1000)
            prefs[Keys.INFERENCE_HOPS] = inferenceHops.coerceIn(1, 3)
            prefs[Keys.CRAWL_DEPTH] = crawlDepth.coerceIn(1, 3)
            prefs[Keys.MEMORY_BANK_LIMIT] = memoryBankLimit.coerceIn(50, 2000)
        }
    }

    suspend fun setP2pEnabled(enabled: Boolean) {
        context.tabulaSettingsStore.edit { it[Keys.P2P_ENABLED] = enabled }
    }

    suspend fun updateP2pIdentity(alias: String, friendKey: String) {
        context.tabulaSettingsStore.edit { prefs ->
            prefs[Keys.P2P_NODE_ALIAS] = alias.trim().ifBlank { "Tabula-Node" }.take(28)
            prefs[Keys.P2P_FRIEND_KEY] = friendKey.trim().take(48)
        }
    }

    suspend fun updateP2pSharingScope(
        shareTaught: Boolean,
        shareWeb: Boolean,
        shareMemory: Boolean
    ) {
        context.tabulaSettingsStore.edit { prefs ->
            prefs[Keys.P2P_SHARE_TAUGHT] = shareTaught
            prefs[Keys.P2P_SHARE_WEB] = shareWeb
            prefs[Keys.P2P_SHARE_MEMORY] = shareMemory
        }
    }
}
