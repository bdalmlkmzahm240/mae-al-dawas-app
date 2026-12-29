package com.maealdawas.app.data

import com.maealdawas.app.security.InputValidation
import io.github.jan.supabase.postgrest.from
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.json.JSONObject

data class CustodySyncResult(
    val success: Boolean,
    val message: String
)

suspend fun syncLocalCustody(store: LocalStore): CustodySyncResult {
    return try {
        val (userId, _) = SupabaseClient.requireActiveRole(
            setOf("manager", "distributor", "warehouse")
        )

        val records = store.getRecords("custody")
        val payloads = mutableListOf<kotlinx.serialization.json.JsonObject>()
        val syncedRecords = mutableListOf<JSONObject>()

        for (i in 0 until records.length()) {
            val record = records.optJSONObject(i) ?: continue
            if (record.optBoolean("synced", false)) continue

            val id = record.optString("id")
            if (!InputValidation.isValidUuid(id)) continue

            val distributorId = record.optString("distributor_id")
            // Fail closed: record must explicitly belong to the authenticated user.
            if (distributorId != userId) continue

            val quantity = record.optDouble("quantity", 0.0)
            val returnedQty = record.optDouble("returned_quantity", 0.0)
            val damagedQty = record.optDouble("damaged_quantity", 0.0)
            val cashAmount = record.optDouble("cash_amount", 0.0)

            val allValid = quantity.isFinite() && quantity >= 0.0 &&
                returnedQty.isFinite() && returnedQty >= 0.0 &&
                damagedQty.isFinite() && damagedQty >= 0.0 &&
                cashAmount.isFinite() && cashAmount >= 0.0 &&
                cashAmount <= InputValidation.MAX_FINANCIAL_AMOUNT &&
                quantity <= InputValidation.MAX_QUANTITY &&
                returnedQty <= InputValidation.MAX_QUANTITY &&
                damagedQty <= InputValidation.MAX_QUANTITY

            if (!allValid) continue

            val productId = record.optString("product_id", "")
            val hasValidProductId = InputValidation.isValidUuid(productId)

            val payload = buildJsonObject {
                put("id", id)
                put("distributor_id", userId)

                if (hasValidProductId) {
                    put("product_id", productId)
                }

                put("quantity", quantity)
                put("returned_quantity", returnedQty)
                put("damaged_quantity", damagedQty)
                put("cash_amount", cashAmount)
                put(
                    "notes",
                    InputValidation.sanitizeText(
                        record.optString("notes", ""),
                        InputValidation.MAX_NOTES_LENGTH
                    )
                )
                put(
                    "created_at",
                    InputValidation.toSafeIsoTimestamp(record.opt("created_at"))
                )
            }

            payloads.add(payload)
            syncedRecords.add(record)
        }

        if (payloads.isEmpty()) {
            return CustodySyncResult(true, "لا توجد عهد جديدة صالحة للمزامنة")
        }

        SupabaseClient.client
            .from("custody")
            .upsert(JsonArray(payloads))

        for (record in syncedRecords) {
            record.put("synced", true)
        }

        val saved = store.saveData("custody", records.toString())
        if (!saved) {
            CustodySyncResult(
                false,
                "تم رفع العهد، لكن تعذر حفظ حالة المزامنة محلياً"
            )
        } else {
            CustodySyncResult(
                true,
                "تمت مزامنة ${payloads.size} عهدة بنجاح"
            )
        }
    } catch (e: Exception) {
        CustodySyncResult(
            false,
            InputValidation.sanitizeErrorMessage(e, "فشلت مزامنة العهدة.")
        )
    }
}
