package com.maealdawas.app.data

import com.maealdawas.app.security.InputValidation
import io.github.jan.supabase.postgrest.from
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.json.JSONObject

data class SalesSyncResult(
    val success: Boolean,
    val message: String
)

suspend fun syncLocalSales(store: LocalStore): SalesSyncResult {
    return try {
        val (userId, _) = SupabaseClient.requireActiveRole(
            setOf("manager", "distributor")
        )

        val sales = store.getRecords("sales")
        val items = store.getRecords("sale_items")

        var syncedCount = 0
        var saveWarning = false

        for (i in 0 until sales.length()) {
            val sale = sales.optJSONObject(i) ?: continue
            if (sale.optBoolean("synced", false)) continue

            val saleId = sale.optString("id")
            val invoiceNumber = InputValidation.sanitizeText(
                sale.optString("invoice_number", ""),
                64
            )
            if (!InputValidation.isValidUuid(saleId) || invoiceNumber.isBlank()) {
                continue
            }

            val distributorId = sale.optString("distributor_id")
            // Fail closed: prevent uploading another user's offline invoice on a shared device.
            if (distributorId != userId) continue

            val totalAmount = sale.optDouble("total_amount", Double.NaN)
            val paidAmount = sale.optDouble("paid_amount", Double.NaN)
            if (
                !totalAmount.isFinite() || totalAmount <= 0.0 ||
                totalAmount > InputValidation.MAX_FINANCIAL_AMOUNT ||
                !paidAmount.isFinite() || paidAmount < 0.0 ||
                paidAmount > totalAmount
            ) {
                continue
            }
            val remainingAmount = (totalAmount - paidAmount).coerceAtLeast(0.0)

            val rawStatus = sale.optString("status", "completed").trim().lowercase()
            val status = if (rawStatus in InputValidation.ALLOWED_SALE_STATUSES) {
                rawStatus
            } else {
                if (remainingAmount == 0.0) "paid" else "partial"
            }

            val customerId = sale.optString("customer_id", "")
            val hasValidCustomerId = InputValidation.isValidUuid(customerId)

            val invoiceItems = mutableListOf<kotlinx.serialization.json.JsonObject>()
            val matchedItemObjects = mutableListOf<JSONObject>()

            for (j in 0 until items.length()) {
                val item = items.optJSONObject(j) ?: continue
                if (item.optString("sale_id") != saleId) continue

                val itemId = item.optString("id")
                if (!InputValidation.isValidUuid(itemId)) continue

                val qty = item.optDouble("quantity", Double.NaN)
                val unitPrice = item.optDouble("unit_price", Double.NaN)
                val totalPrice = item.optDouble("total_price", Double.NaN)
                if (
                    !qty.isFinite() || qty <= 0.0 || qty > InputValidation.MAX_QUANTITY ||
                    !unitPrice.isFinite() || unitPrice < 0.0 ||
                    !totalPrice.isFinite() || totalPrice < 0.0 ||
                    totalPrice > InputValidation.MAX_FINANCIAL_AMOUNT
                ) {
                    continue
                }

                val productId = item.optString("product_id", "")
                val itemPayload = buildJsonObject {
                    put("id", itemId)
                    put("sale_id", saleId)

                    if (InputValidation.isValidUuid(productId)) {
                        put("product_id", productId)
                    }

                    put(
                        "product_name",
                        InputValidation.sanitizeText(
                            item.optString("product_name", "منتج")
                        )
                    )
                    put("quantity", qty)
                    put("unit_price", unitPrice)
                    put("total_price", totalPrice)
                }

                invoiceItems.add(itemPayload)
                matchedItemObjects.add(item)
            }

            val salePayload = buildJsonObject {
                put("id", saleId)
                put("invoice_number", invoiceNumber)
                put("distributor_id", userId)
                put("user_id", userId)

                if (hasValidCustomerId) {
                    put("customer_id", customerId)
                }

                put("total_amount", totalAmount)
                put("paid_amount", paidAmount)
                put("remaining_amount", remainingAmount)
                put(
                    "payment_method",
                    InputValidation.normalizePaymentMethod(
                        sale.optString("payment_method", "cash")
                    )
                )
                put("status", status)
                put(
                    "notes",
                    InputValidation.sanitizeText(
                        sale.optString("notes", ""),
                        InputValidation.MAX_NOTES_LENGTH
                    )
                )
                put(
                    "created_at",
                    InputValidation.toSafeIsoTimestamp(sale.opt("created_at"))
                )
            }

            // رفع الفاتورة أولاً
            SupabaseClient.client
                .from("sales")
                .upsert(salePayload)

            // رفع أصناف الفاتورة
            if (invoiceItems.isNotEmpty()) {
                SupabaseClient.client
                    .from("sale_items")
                    .upsert(JsonArray(invoiceItems))
            }

            // تحديد الفاتورة والأصناف كمزامنة وحفظ التقدم فوراً
            sale.put("synced", true)
            for (item in matchedItemObjects) {
                item.put("synced", true)
            }

            val salesSaved = store.saveData("sales", sales.toString())
            val itemsSaved = store.saveData("sale_items", items.toString())
            if (!salesSaved || !itemsSaved) {
                saveWarning = true
            }

            syncedCount++
        }

        if (saveWarning) {
            SalesSyncResult(
                false,
                "تم رفع البيانات، لكن تعذر حفظ حالة المزامنة محلياً"
            )
        } else if (syncedCount == 0) {
            SalesSyncResult(
                true,
                "لا توجد فواتير جديدة صالحة للمزامنة"
            )
        } else {
            SalesSyncResult(
                true,
                "تمت مزامنة $syncedCount فاتورة بنجاح"
            )
        }
    } catch (e: Exception) {
        SalesSyncResult(
            false,
            InputValidation.sanitizeErrorMessage(e, "فشلت مزامنة الفواتير.")
        )
    }
}
