package com.maealdawas.app.data

import android.content.Context
import com.maealdawas.app.security.SecureCrypto
import org.json.JSONArray
import org.json.JSONObject

/**
 * Thread-safe, per-user isolated, AES-256-GCM encrypted local store.
 * Sensitive records are namespaced under the active authenticated user ID so
 * users sharing a device cannot read or sync each other's offline data.
 */
class LocalStore(context: Context) {

    private val preferences = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    @Volatile
    private var activeUserId: String? = null

    @Synchronized
    fun setActiveUser(userId: String?) {
        activeUserId = userId?.trim()?.takeIf { it.isNotEmpty() }
    }

    @Synchronized
    fun getActiveUser(): String? = activeUserId

    private fun scopedKey(key: String): String? {
        val userId = activeUserId ?: return null
        val safeUser = userId.replace(Regex("[^A-Za-z0-9_-]"), "_")
        val safeKey = key.replace(Regex("[^A-Za-z0-9_-]"), "_")
        return "u_${safeUser}__$safeKey"
    }

    // حفظ البيانات مشفرة ومعزولة لكل مستخدم
    @Synchronized
    fun saveData(key: String, json: String): Boolean {
        val storageKey = scopedKey(key) ?: return false
        return try {
            val encrypted = SecureCrypto.encrypt(json)
            preferences.edit()
                .putString(storageKey, encrypted)
                .commit()
        } catch (_: Exception) {
            false
        }
    }

    // قراءة البيانات وفك تشفيرها بأمان
    @Synchronized
    fun getData(key: String): String {
        val storageKey = scopedKey(key) ?: return "[]"
        val stored = preferences.getString(storageKey, null) ?: return "[]"
        return try {
            if (SecureCrypto.isEncrypted(stored)) {
                SecureCrypto.decrypt(stored)
            } else {
                // Reject unencrypted tampered/legacy entries inside user-scoped storage.
                preferences.edit().remove(storageKey).commit()
                "[]"
            }
        } catch (_: Exception) {
            // Corrupted or tampered ciphertext: fail closed and avoid crashing.
            "[]"
        }
    }

    // إضافة سجل جديد
    @Synchronized
    fun saveRecord(key: String, record: JSONObject): Boolean {
        return try {
            val records = getRecords(key)
            records.put(record)
            saveData(key, records.toString())
        } catch (_: Exception) {
            false
        }
    }

    // قراءة جميع السجلات
    @Synchronized
    fun getRecords(key: String): JSONArray {
        return try {
            JSONArray(getData(key))
        } catch (_: Exception) {
            JSONArray()
        }
    }

    // البحث عن سجل بواسطة المعرف
    @Synchronized
    fun getRecordById(
        key: String,
        id: String
    ): JSONObject? {
        return try {
            val records = getRecords(key)
            for (i in 0 until records.length()) {
                val record = records.optJSONObject(i) ?: continue
                if (record.optString("id") == id) {
                    return record
                }
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    // تحديث سجل موجود
    @Synchronized
    fun updateRecord(
        key: String,
        id: String,
        updatedRecord: JSONObject
    ): Boolean {
        return try {
            val records = getRecords(key)
            val updated = JSONArray()
            var found = false

            for (i in 0 until records.length()) {
                val record = records.optJSONObject(i) ?: continue
                if (record.optString("id") == id) {
                    updated.put(updatedRecord)
                    found = true
                } else {
                    updated.put(record)
                }
            }

            if (!found) return false
            saveData(key, updated.toString())
        } catch (_: Exception) {
            false
        }
    }

    // حذف سجل بواسطة المعرف
    @Synchronized
    fun deleteRecord(
        key: String,
        id: String
    ): Boolean {
        return try {
            val records = getRecords(key)
            val updated = JSONArray()

            for (i in 0 until records.length()) {
                val record = records.optJSONObject(i) ?: continue
                if (record.optString("id") != id) {
                    updated.put(record)
                }
            }

            saveData(key, updated.toString())
        } catch (_: Exception) {
            false
        }
    }

    // حذف بيانات قسم محدد للمستخدم الحالي فقط
    @Synchronized
    fun clearData(key: String): Boolean {
        val storageKey = scopedKey(key) ?: return false
        return try {
            preferences.edit()
                .remove(storageKey)
                .commit()
        } catch (_: Exception) {
            false
        }
    }

    // التحقق من وجود بيانات
    @Synchronized
    fun hasData(key: String): Boolean {
        return getRecords(key).length() > 0
    }

    companion object {
        private const val PREFS_NAME = "maealdawas_encrypted_data_v1"
    }
}
