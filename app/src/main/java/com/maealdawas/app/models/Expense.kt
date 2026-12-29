
package com.maealdawas.app.models

data class Expense(
    val id: String,
    val title: String,
    val category: String,
    val amount: Double,
    val distributorId: String? = null,
    val branchId: String? = null,
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis()
)
