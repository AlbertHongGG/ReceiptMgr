package com.receiptmgr.app.data.storage

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.receiptmgr.app.domain.model.auth.SessionCredentials
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class EncryptedSessionDataSource(private val context: Context) : SessionDataSource {

    companion object {
        private const val TAG = "EncryptedSessionData"
        private const val PREFS_FILE_NAME = "receiptmgr_secure_session"
        private const val KEY_SESSION_DATA = "key_encrypted_session_json"
    }

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val cacheMutex = Mutex()
    @Volatile
    private var isCacheInitialized = false
    @Volatile
    private var cachedSession: SessionCredentials? = null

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

    override suspend fun saveSession(session: SessionCredentials): Unit = withContext(Dispatchers.IO) {
        cacheMutex.withLock {
            try {
                val serialized = json.encodeToString(session)
                securePrefs.edit().putString(KEY_SESSION_DATA, serialized).commit()
                cachedSession = session
                isCacheInitialized = true
            } catch (e: Exception) {
                Log.e(TAG, "Failed to persist session: ${e.message}", e)
            }
        }
    }

    override suspend fun getSession(): SessionCredentials? {
        if (isCacheInitialized) {
            return cachedSession
        }
        return withContext(Dispatchers.IO) {
            cacheMutex.withLock {
                if (isCacheInitialized) {
                    return@withLock cachedSession
                }
                val loaded = try {
                    val serialized = securePrefs.getString(KEY_SESSION_DATA, null)
                    serialized?.let { json.decodeFromString<SessionCredentials>(it) }
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to read session: ${e.message}", e)
                    null
                }
                cachedSession = loaded
                isCacheInitialized = true
                loaded
            }
        }
    }

    override suspend fun clearSession(): Unit = withContext(Dispatchers.IO) {
        cacheMutex.withLock {
            try {
                securePrefs.edit().remove(KEY_SESSION_DATA).commit()
                cachedSession = null
                isCacheInitialized = true
            } catch (e: Exception) {
                Log.e(TAG, "Failed to clear session: ${e.message}", e)
            }
        }
    }
}
