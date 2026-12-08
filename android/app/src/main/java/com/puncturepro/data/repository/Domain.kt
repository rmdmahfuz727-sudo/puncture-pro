package com.puncturepro.data.repository

import com.puncturepro.data.local.SaleStatus

class DomainException(message: String) : Exception(message)

data class CartLine(
    val kind: String,
    val itemId: String,
    val name: String,
    val qty: Int,
    val unitPrice: Long,
    val unitCost: Long = 0,
) {
    val lineTotal: Long get() = unitPrice * qty
}

data class NewSale(
    val lines: List<CartLine>,
    val customerId: String? = null,
    val customerName: String? = null,
    val vehicleType: String? = null,
    val discount: Long = 0,
    val paymentMethod: String = "cash",
    val amountPaid: Long = 0,
    val note: String? = null,
)

fun statusFor(total: Long, paid: Long): String = when {
    paid >= total -> SaleStatus.PAID
    paid > 0 -> SaleStatus.PARTIAL
    else -> SaleStatus.UNPAID
}
