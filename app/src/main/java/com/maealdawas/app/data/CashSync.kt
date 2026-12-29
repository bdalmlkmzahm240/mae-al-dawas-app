package com.maealdawas.app.data

import com.maealdawas.app.security.InputValidation
import io.github.jan.supabase.postgrest.from
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.json.JSONObject

data class CashSyncResult(
    val success: Boolean,
    val message: String
)

suspend fun syncLocalCash(
    store: LocalStore
): CashSyncResult {
    return try {
        val (userId, _) = SupabaseClient.requireActiveRole(
            setOf("manager", "distributor", "accountant")
        )

        val records = store.getRecords("cash_transactions")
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

            val amount = record.optDouble("amount", Double.NaN)
            if (!amount.isFinite() || amount <= 0.0 || amount > InputValidation.MAX_FINANCIAL_AMOUNT) {
                continue
            }

            val normalizedMethod = InputValidation.normalizePaymentMethod(
                record.optString("method", "cash")
            )
            if (normalizedMethod !in InputValidation.ALLOWED_PAYMENT_METHODS) continue

            val payload = buildJsonObject {
                put("id", id)
                put("distributor_id", userId)
                put("amount", amount)
                put("method", normalizedMethod)

                val reference = InputValidation.sanitizeText(
                    record.optString("reference_number", ""),
                    100
                )
                if (reference.isNotBlank() && reference != "null") {
                    put("reference_number", reference)
                }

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
                // لا نرسل status حتى يبقى pending عند الإنشاء،
                // ولا نغيّر حالة اعتماد المدير عند إعادة المزامنة.
            }

            payloads.add(payload)
            syncedRecords.add(record)
        }

        if (payloads.isEmpty()) {
            return CashSyncResult(
                true,
                "لا توجد تحصيلات جديدة صالحة للمزامنة"
            )
        }

        SupabaseClient.client
            .from("cash_transactions")
            .upsert(JsonArray(payloads))

        for (record in syncedRecords) {
            record.put("synced", true)
        }

        val saved = store.saveData("cash_transactions", records.toString())
        if (!saved) {
            CashSyncResult(
                false,
                "تم رفع التحصيلات لكن تعذر حفظ حالة المزامنة محلياً"
            )
        } else {
            CashSyncResult(
                true,
                "تمت مزامنة ${payloads.size} عملية تحصيل"
            )
        }
    } catch (e: Exception) {
        CashSyncResult(
            false,
            InputValidation.sanitizeErrorMessage(e, "فشلت مزامنة التحصيلات.")
        )
    }
}
