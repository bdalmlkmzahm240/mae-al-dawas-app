
package com.maealdawas.app.models

data class Payment(
    val id: String,
    val distributorId: String,
    val amount: Double,
    val paymentMethod: String,
    val walletName: String? = null,
    val transferReference: String? = null,
    val status: String = "pending",
    val createdAt: Long = System.currentTimeMillis(),
    val approvedBy: String? = null
)
