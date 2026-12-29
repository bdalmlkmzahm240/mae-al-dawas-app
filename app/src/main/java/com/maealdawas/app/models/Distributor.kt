
package com.maealdawas.app.models

data class Distributor(
    val id: String,
    val fullName: String,
    val email: String,
    val phone: String,
    val distributionArea: String,
    val role: String = "distributor",
    val isApproved: Boolean = false,
    val cashCustody: Double = 0.0,
    val goodsCustody: Double = 0.0,
    val isActive: Boolean = true
)
