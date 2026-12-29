package com.maealdawas.app.data

import com.maealdawas.app.security.InputValidation
import io.github.jan.supabase.postgrest.from
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.json.JSONArray

/**
 * تحويل المنتجات المحلية إلى JSON مع التحقق من سلامة البيانات قبل المزامنة.
 */
fun convertProductsToJson(products: JSONArray): JsonArray {
    return buildJsonArray {
        for (i in 0 until products.length()) {
            val product = products.optJSONObject(i) ?: continue

            val id = product.optString("id")
            val name = InputValidation.sanitizeText(product.optString("name", ""))
            if (!InputValidation.isValidUuid(id) || name.isBlank()) continue

            val wholesale = product.optDouble("wholesale_price", Double.NaN)
            val retail = product.optDouble("retail_price", Double.NaN)
            val stock = product.optDouble(
                "stock_quantity",
                product.optDouble("stock", Double.NaN)
            )
            val minPriceRaw = product.optDouble("min_price", 0.0)
            val minPrice = if (minPriceRaw.isFinite() && minPriceRaw >= 0.0) minPriceRaw else 0.0

            val validNumbers = wholesale.isFinite() && wholesale >= 0.0 &&
                wholesale <= InputValidation.MAX_FINANCIAL_AMOUNT &&
                retail.isFinite() && retail >= 0.0 &&
                retail <= InputValidation.MAX_FINANCIAL_AMOUNT &&
                stock.isFinite() && stock >= 0.0 &&
                stock <= InputValidation.MAX_QUANTITY &&
                minPrice <= wholesale &&
                minPrice <= retail

            if (!validNumbers) continue

            add(
                buildJsonObject {
                    put("id", id)
                    put("name", name)
                    put(
                        "size",
                        InputValidation.sanitizeText(product.optString("size", ""), 50)
                    )
                    put(
                        "unit",
                        InputValidation.sanitizeText(product.optString("unit", "عبوة"), 50)
                    )
                    put("wholesale_price", wholesale)
                    put("retail_price", retail)
                    put("min_price", minPrice)
                    put("stock_quantity", stock)
                    put("is_active", product.optBoolean("is_active", true))
                }
            )
        }
    }
}

/**
 * مزامنة المنتجات مع Supabase (تتطلب صلاحية مدير أو مستودع نشط).
 */
suspend fun syncProductsToSupabase(products: JSONArray): Int {
    SupabaseClient.requireActiveRole(setOf("manager"))

    val jsonProducts = convertProductsToJson(products)
    if (jsonProducts.isEmpty()) {
        throw IllegalArgumentException("لا توجد منتجات صالحة للمزامنة")
    }

    SupabaseClient.client
        .from("products")
        .upsert(jsonProducts)

    return jsonProducts.size
}

/**
 * مزامنة مجموعة JSON جاهزة (تتطلب صلاحية مدير نشط).
 */
suspend fun syncProductsToSupabase(products: JsonArray) {
    SupabaseClient.requireActiveRole(setOf("manager"))

    if (products.isEmpty()) {
        throw IllegalArgumentException("لا توجد منتجات للمزامنة")
    }

    SupabaseClient.client
        .from("products")
        .upsert(products)
}
