package com.maealdawas.app.data

import com.maealdawas.app.security.InputValidation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class ProductSyncResult(
    val success: Boolean,
    val message: String
)

suspend fun syncLocalProducts(
    store: LocalStore
): ProductSyncResult {
    return withContext(Dispatchers.IO) {
        try {
            val products = store.getRecords("products")
            if (products.length() == 0) {
                return@withContext ProductSyncResult(
                    true,
                    "لا توجد منتجات للمزامنة"
                )
            }

            val syncedCount = syncProductsToSupabase(products)

            ProductSyncResult(
                true,
                "تمت مزامنة $syncedCount منتجات بنجاح"
            )
        } catch (e: IllegalArgumentException) {
            ProductSyncResult(
                false,
                e.message ?: "لا توجد منتجات صالحة للمزامنة"
            )
        } catch (e: Exception) {
            ProductSyncResult(
                false,
                InputValidation.sanitizeErrorMessage(e, "فشلت مزامنة المنتجات.")
            )
        }
    }
}
