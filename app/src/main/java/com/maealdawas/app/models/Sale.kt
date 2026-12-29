
package com.maealdawas.app.models

data class Sale(
    val id: String,
    val invoiceNumber: String,
    val distributorId: String,
    val customerId: String?,
    val productId: String,
    val productName: String,
    val quantity: Int,
    val unitPrice: Double,
    val total: Double,
    val paymentType: String,
    val createdAt: Long,
    val synced: Boolean = false
)
