
package com.maealdawas.app.models

data class Customer(
    val id: String,
    val name: String,
    val phone: String,
    val address: String,
    val category: String,
    val debtBalance: Double,
    val debtLimit: Double,
    val paymentDueDate: Long? = null,
    val isActive: Boolean = true
)
