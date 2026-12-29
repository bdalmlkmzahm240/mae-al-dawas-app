package com.maealdawas.app.data

import com.maealdawas.app.security.InputValidation
import io.github.jan.supabase.postgrest.from
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.json.JSONObject

data class InventorySyncResult(
    val success: Boolean,
    val message: String
)

suspend fun syncLocalInventory(
    store: LocalStore
): InventorySyncResult {
    return try {
        val (userId, _) = SupabaseClient.requireActiveRole(
            setOf("manager", "warehouse")
        )

        val records = store.getRecords("inventory_movements")
        val payloads = mutableListOf<kotlinx.serialization.json.JsonObject>()
        val syncedRecords = mutableListOf<JSONObject>()

        for (i in 0 until records.length()) {
            val record = records.optJSONObject(i) ?: continue
            if (record.optBoolean("synced", false)) continue

            val id = record.optString("id")
            val productId = record.optString("product_id")
            if (!InputValidation.isValidUuid(id) || !InputValidation.isValidUuid(productId)) {
                continue
            }

            val movementType = record.optString("movement_type").trim().lowercase()
            if (movementType !in InputValidation.ALLOWED_MOVEMENT_TYPES) continue

            val createdBy = record.optString("created_by")
            // Fail closed: record must explicitly belong to the authenticated user.
            if (createdBy != userId) continue

            val quantity = record.optDouble("quantity", Double.NaN)
            if (!quantity.isFinite() || quantity <= 0.0 || quantity > InputValidation.MAX_QUANTITY) {
                continue
            }

            val payload = buildJsonObject {
                put("id", id)
                put("product_id", productId)
                put("quantity", quantity)
                put("movement_type", movementType)
                put(
                    "notes",
                    InputValidation.sanitizeText(
                        record.optString("notes", ""),
                        InputValidation.MAX_NOTES_LENGTH
                    )
                )
                put("created_by", userId)
                put(
                    "created_at",
                    InputValidation.toSafeIsoTimestamp(record.opt("created_at"))
                )
            }

            payloads.add(payload)
            syncedRecords.add(record)
        }

        if (payloads.isEmpty()) {
            return InventorySyncResult(
                true,
                "لا توجد حركات مخزون جديدة صالحة للمزامنة"
            )
        }

        SupabaseClient.client
            .from("inventory_movements")
            .upsert(JsonArray(payloads))

        for (record in syncedRecords) {
            record.put("synced", true)
        }

        val saved = store.saveData("inventory_movements", records.toString())
        if (!saved) {
            InventorySyncResult(
                false,
                "تم الرفع لكن تعذر حفظ حالة المزامنة محلياً"
            )
        } else {
            InventorySyncResult(
                true,
                "تمت مزامنة ${payloads.size} حركة مخزون"
            )
        }
    } catch (e: Exception) {
        InventorySyncResult(
            false,
            InputValidation.sanitizeErrorMessage(e, "فشلت مزامنة المخزون.")
        )
    }
}
