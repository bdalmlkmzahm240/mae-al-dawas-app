package com.maealdawas.app.screens.sales

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.maealdawas.app.data.LocalStore
import com.maealdawas.app.data.SupabaseClient
import com.maealdawas.app.screens.audit.recordAudit
import com.maealdawas.app.security.InputValidation
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SalesScreen(store: LocalStore) {

    var products by remember {
        mutableStateOf(store.getRecords("products"))
    }
    var customers by remember {
        mutableStateOf(store.getRecords("customers"))
    }
    var sales by remember {
        mutableStateOf(store.getRecords("sales"))
    }

    var selectedProductId by remember { mutableStateOf("") }
    var selectedCustomerId by remember { mutableStateOf("") }
    var saleType by remember { mutableStateOf("جملة") }
    var quantity by remember { mutableStateOf("1") }
    var paid by remember { mutableStateOf("0") }
    var message by remember { mutableStateOf("") }

    var productExpanded by remember { mutableStateOf(false) }
    var customerExpanded by remember { mutableStateOf(false) }

    val productList = (0 until products.length()).mapNotNull {
        products.optJSONObject(it)
    }.filter {
        it.optBoolean("is_active", true)
    }

    val customerList = (0 until customers.length()).mapNotNull {
        customers.optJSONObject(it)
    }

    val selectedProductObject = productList.firstOrNull {
        it.optString("id") == selectedProductId
    }

    val selectedCustomerObject = customerList.firstOrNull {
        it.optString("id") == selectedCustomerId
    }

    val selectedProductLabel = selectedProductObject?.let {
        "${it.optString("name")} - ${it.optString("size")}"
    }.orEmpty()

    val selectedCustomerLabel = selectedCustomerObject?.optString("name").orEmpty()

    val unitPrice = selectedProductObject?.let {
        val raw = if (saleType == "جملة") {
            it.optDouble("wholesale_price", it.optDouble("price", 0.0))
        } else {
            it.optDouble("retail_price", it.optDouble("price", 0.0))
        }
        if (raw.isFinite() && raw >= 0.0) raw else 0.0
    } ?: 0.0

    val count = InputValidation.parsePositiveFiniteDouble(quantity, InputValidation.MAX_QUANTITY) ?: 0.0
    val total = (unitPrice * count).takeIf { it.isFinite() } ?: 0.0
    val paidValue = InputValidation.parseNonNegativeFiniteDouble(paid) ?: 0.0
    val remaining = (total - paidValue).takeIf { it.isFinite() } ?: 0.0

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {

        Text(
            "تسجيل المبيعات",
            style = MaterialTheme.typography.headlineSmall
        )

        Text("نوع البيع")

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("جملة", "تجزئة").forEach { type ->
                FilterChip(
                    selected = saleType == type,
                    onClick = { saleType = type },
                    label = { Text(type) }
                )
            }
        }

        ExposedDropdownMenuBox(
            expanded = productExpanded,
            onExpandedChange = { productExpanded = !productExpanded }
        ) {
            OutlinedTextField(
                value = selectedProductLabel,
                onValueChange = {},
                readOnly = true,
                label = { Text("اختر المنتج") },
                trailingIcon = {
                    ExposedDropdownMenuDefaults.TrailingIcon(productExpanded)
                },
                modifier = Modifier
                    .menuAnchor(
                        ExposedDropdownMenuAnchorType.PrimaryNotEditable
                    )
                    .fillMaxWidth()
            )

            ExposedDropdownMenu(
                expanded = productExpanded,
                onDismissRequest = { productExpanded = false }
            ) {
                productList.forEach { product ->
                    val id = product.optString("id")
                    DropdownMenuItem(
                        text = {
                            Text(
                                "${product.optString("name")} - ${product.optString("size")}"
                            )
                        },
                        onClick = {
                            selectedProductId = id
                            productExpanded = false
                        }
                    )
                }
            }
        }

        ExposedDropdownMenuBox(
            expanded = customerExpanded,
            onExpandedChange = { customerExpanded = !customerExpanded }
        ) {
            OutlinedTextField(
                value = selectedCustomerLabel,
                onValueChange = {},
                readOnly = true,
                label = { Text("اختر البقالة") },
                trailingIcon = {
                    ExposedDropdownMenuDefaults.TrailingIcon(customerExpanded)
                },
                modifier = Modifier
                    .menuAnchor(
                        ExposedDropdownMenuAnchorType.PrimaryNotEditable
                    )
                    .fillMaxWidth()
            )

            ExposedDropdownMenu(
                expanded = customerExpanded,
                onDismissRequest = { customerExpanded = false }
            ) {
                customerList.forEach { customer ->
                    val id = customer.optString("id")
                    DropdownMenuItem(
                        text = { Text(customer.optString("name")) },
                        onClick = {
                            selectedCustomerId = id
                            customerExpanded = false
                        }
                    )
                }
            }
        }

        OutlinedTextField(
            value = quantity,
            onValueChange = { quantity = it },
            label = { Text("الكمية") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth()
        )

        Text("سعر الوحدة: ${unitPrice.toLong()} ريال")
        Text("الإجمالي: ${total.toLong()} ريال")

        OutlinedTextField(
            value = paid,
            onValueChange = { paid = it },
            label = { Text("المبلغ المدفوع") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth()
        )

        Text(
            "المتبقي: ${remaining.toLong()} ريال",
            color = if (remaining > 0)
                MaterialTheme.colorScheme.error
            else MaterialTheme.colorScheme.primary
        )

        Button(
            onClick = {
                val currentUserId = SupabaseClient.currentUserIdOrNull()
                val latestProducts = store.getRecords("products")
                val latestCustomers = store.getRecords("customers")
                val latestSales = store.getRecords("sales")
                val latestSaleItems = store.getRecords("sale_items")

                val product = (0 until latestProducts.length())
                    .asSequence()
                    .mapNotNull { latestProducts.optJSONObject(it) }
                    .firstOrNull { it.optString("id") == selectedProductId }

                val customer = (0 until latestCustomers.length())
                    .asSequence()
                    .mapNotNull { latestCustomers.optJSONObject(it) }
                    .firstOrNull { it.optString("id") == selectedCustomerId }

                val qty = InputValidation.parsePositiveFiniteDouble(quantity, InputValidation.MAX_QUANTITY)
                val payment = InputValidation.parseNonNegativeFiniteDouble(paid)

                if (currentUserId == null) {
                    message = "يرجى تسجيل الدخول أولاً."
                } else if (product == null || customer == null) {
                    message = "اختر المنتج والبقالة."
                } else if (qty == null || payment == null) {
                    message = "تحقق من الكمية والمبلغ المدفوع."
                } else {
                    val actualUnitPrice = if (saleType == "جملة") {
                        product.optDouble("wholesale_price", product.optDouble("price", 0.0))
                    } else {
                        product.optDouble("retail_price", product.optDouble("price", 0.0))
                    }
                    val actualTotal = actualUnitPrice * qty

                    if (
                        !actualUnitPrice.isFinite() || actualUnitPrice <= 0.0 ||
                        !actualTotal.isFinite() || actualTotal <= 0.0 ||
                        actualTotal > InputValidation.MAX_FINANCIAL_AMOUNT ||
                        payment > actualTotal
                    ) {
                        message = "المبلغ المدفوع أو الإجمالي غير صحيح."
                    } else {
                        val stock = product.optDouble(
                            "stock_quantity",
                            product.optDouble("stock", 0.0)
                        )
                        val minPriceRaw = product.optDouble("min_price", 0.0)
                        val minPrice = if (minPriceRaw.isFinite() && minPriceRaw >= 0.0) minPriceRaw else 0.0

                        if (!stock.isFinite() || qty > stock) {
                            message = "الكمية أكبر من المخزون المتوفر."
                        } else if (actualUnitPrice < minPrice) {
                            message = "السعر أقل من الحد الأدنى المسموح."
                        } else {
                            val customerBalance = customer.optDouble(
                                "balance",
                                customer.optDouble("debtBalance", 0.0)
                            ).let { if (it.isFinite()) it else 0.0 }
                            val creditLimit = customer.optDouble(
                                "credit_limit",
                                customer.optDouble("debtLimit", 0.0)
                            ).let { if (it.isFinite()) it else 0.0 }

                            val remainingAmount = (actualTotal - payment).coerceAtLeast(0.0)
                            val newDebt = customerBalance + remainingAmount

                            if (creditLimit > 0 && newDebt > creditLimit) {
                                message = "تنبيه: ستتجاوز البقالة سقف الدين."
                            } else {
                                val invoiceId = UUID.randomUUID().toString()
                                val itemId = UUID.randomUUID().toString()
                                val productId = product.optString("id")
                                val customerId = customer.optString("id")
                                val invoiceNumber = "DW-${System.currentTimeMillis()}-${invoiceId.take(4).uppercase()}"

                                if (
                                    !InputValidation.isValidUuid(productId) ||
                                    !InputValidation.isValidUuid(customerId)
                                ) {
                                    message = "معرّف المنتج أو البقالة غير صالح. يلزم تصحيح بياناته."
                                } else {
                                    val prevProductsJson = latestProducts.toString()
                                    val prevCustomersJson = latestCustomers.toString()
                                    val prevSalesJson = latestSales.toString()
                                    val prevItemsJson = latestSaleItems.toString()

                                    val updatedProducts = JSONArray()
                                    for (i in 0 until latestProducts.length()) {
                                        val p = latestProducts.optJSONObject(i) ?: continue
                                        val item = JSONObject(p.toString())
                                        if (item.optString("id") == productId) {
                                            val newStock = (stock - qty).coerceAtLeast(0.0)
                                            item.put("stock_quantity", newStock)
                                            item.put("stock", newStock)
                                        }
                                        updatedProducts.put(item)
                                    }

                                    val updatedCustomers = JSONArray()
                                    for (i in 0 until latestCustomers.length()) {
                                        val c = latestCustomers.optJSONObject(i) ?: continue
                                        val item = JSONObject(c.toString())
                                        if (item.optString("id") == customerId) {
                                            item.put("balance", newDebt)
                                            item.put("debtBalance", newDebt)
                                        }
                                        updatedCustomers.put(item)
                                    }

                                    val paymentMethod = when {
                                        payment == 0.0 -> "آجل"
                                        else -> "نقدي"
                                    }

                                    val updatedSales = JSONArray(prevSalesJson)
                                    updatedSales.put(
                                        JSONObject()
                                            .put("id", invoiceId)
                                            .put("invoice_number", invoiceNumber)
                                            .put("distributor_id", currentUserId)
                                            .put("customer_id", customerId)
                                            .put("customer_name", customer.optString("name"))
                                            .put("product_id", productId)
                                            .put("product_name", product.optString("name"))
                                            .put("quantity", qty)
                                            .put("unit_price", actualUnitPrice)
                                            .put("total_amount", actualTotal)
                                            .put("paid_amount", payment)
                                            .put("remaining_amount", remainingAmount)
                                            .put("payment_method", paymentMethod)
                                            .put("status", if (remainingAmount == 0.0) "paid" else "partial")
                                            .put("created_at", System.currentTimeMillis())
                                            .put("sale_type", saleType)
                                            .put("synced", false)
                                    )

                                    val updatedSaleItems = JSONArray(prevItemsJson)
                                    updatedSaleItems.put(
                                        JSONObject()
                                            .put("id", itemId)
                                            .put("sale_id", invoiceId)
                                            .put("product_id", productId)
                                            .put("product_name", product.optString("name"))
                                            .put("quantity", qty)
                                            .put("unit_price", actualUnitPrice)
                                            .put("total_price", actualTotal)
                                            .put("synced", false)
                                    )

                                    val saved = store.saveData("products", updatedProducts.toString()) &&
                                        store.saveData("customers", updatedCustomers.toString()) &&
                                        store.saveData("sales", updatedSales.toString()) &&
                                        store.saveData("sale_items", updatedSaleItems.toString())

                                    if (saved) {
                                        products = updatedProducts
                                        customers = updatedCustomers
                                        sales = updatedSales
                                        selectedProductId = ""
                                        quantity = "1"
                                        paid = "0"
                                        message = "تم حفظ الفاتورة $invoiceNumber محلياً."
                                        recordAudit(
                                            store = store,
                                            action = "إنشاء فاتورة بيع",
                                            details = "فاتورة $invoiceNumber بقيمة ${actualTotal.toLong()} ريال"
                                        )
                                    } else {
                                        // Rollback all keys to prevent inconsistent partial state
                                        store.saveData("products", prevProductsJson)
                                        store.saveData("customers", prevCustomersJson)
                                        store.saveData("sales", prevSalesJson)
                                        store.saveData("sale_items", prevItemsJson)
                                        message = "تعذر حفظ جميع بيانات الفاتورة."
                                    }
                                }
                            }
                        }
                    }
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("حفظ الفاتورة")
        }

        Text(message)

        HorizontalDivider()

        Text(
            "الفواتير المسجلة",
            style = MaterialTheme.typography.titleLarge
        )

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(
                (0 until sales.length()).mapNotNull { sales.optJSONObject(it) }.reversed()
            ) { sale ->
                ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            sale.optString("invoice_number"),
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text("البقالة: ${sale.optString("customer_name")}")
                        Text("المنتج: ${sale.optString("product_name")}")
                        Text("الكمية: ${sale.optDouble("quantity")}")
                        Text("الإجمالي: ${sale.optDouble("total_amount").toLong()} ريال")
                        Text("المدفوع: ${sale.optDouble("paid_amount").toLong()} ريال")
                        Text("المتبقي: ${sale.optDouble("remaining_amount").toLong()} ريال")
                        Text(
                            if (sale.optBoolean("synced", false))
                                "حالة المزامنة: تمت"
                            else "حالة المزامنة: بانتظار الاتصال"
                        )
                    }
                }
            }
        }
    }
}
