
package com.maealdawas.app.models

data class Custody(
    val id: String,
    val distributorId: String,
    val openingCash: Double,
    val receivedCash: Double,
    val collectedCash: Double,
    val transferredCash: Double,
    val expenses: Double,
    val closingCash: Double,
    val openingGoodsValue: Double,
    val closingGoodsValue: Double,
    val createdAt: Long = System.currentTimeMillis(),
    val isClosed: Boolean = false
)
