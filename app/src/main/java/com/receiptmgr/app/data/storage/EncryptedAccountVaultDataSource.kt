package com.receiptmgr.app.data.storage

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.receiptmgr.app.domain.model.auth.AccountVaultSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * 基於 Android Keystore (AES-256-GCM) 的多帳號加密保險庫實作。
 */
class EncryptedAccountVaultDataSource(private val context: Context) : AccountVaultDataSource {

    companion object {
        private const val TAG = "EncryptedAccountVault"
        private const val PREFS_FILE_NAME = "receiptmgr_account_vault"
        private const val KEY_VAULT_JSON = "key_account_vault_json"
    }

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val ioMutex = Mutex()
    @Volatile
    private var cachedSnapshot: AccountVaultSnapshot? = null

    private val securePrefs: SharedPreferences by lazy {
        try {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()

            EncryptedSharedPreferences.create(
                context,
                PREFS_FILE_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (e: Exception) {
            Log.w(TAG, "MasterKey/EncryptedSharedPreferences initialization failed, falling back: ${e.message}")
            context.getSharedPreferences("${PREFS_FILE_NAME}_compat", Context.MODE_PRIVATE)
        }
    }

    override suspend fun load(): AccountVaultSnapshot {
        cachedSnapshot?.let { return it }
        return withContext(Dispatchers.IO) {
            ioMutex.withLock {
                cachedSnapshot?.let { return@withLock it }
                val loaded = try {
                    val serialized = securePrefs.getString(KEY_VAULT_JSON, null)
                    if (serialized.isNullOrBlank()) {
                        AccountVaultSnapshot()
                    } else {
                        json.decodeFromString<AccountVaultSnapshot>(serialized)
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to read account vault: ${e.message}", e)
                    AccountVaultSnapshot()
                }
                cachedSnapshot = loaded
                loaded
            }
        }
    }

    override suspend fun save(snapshot: AccountVaultSnapshot): Unit = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            try {
                val serialized = json.encodeToString(snapshot)
                securePrefs.edit().putString(KEY_VAULT_JSON, serialized).commit()
                cachedSnapshot = snapshot
            } catch (e: Exception) {
                Log.e(TAG, "Failed to persist account vault: ${e.message}", e)
            }
        }
    }
}
