
package com.maealdawas.app.models

data class Product(
    val id: String,
    val name: String,
    val size: String,
    val wholesalePrice: Double,
    val retailPrice: Double,
    val minimumPrice: Double,
    val stock: Int,
    val isRefillable: Boolean
)
