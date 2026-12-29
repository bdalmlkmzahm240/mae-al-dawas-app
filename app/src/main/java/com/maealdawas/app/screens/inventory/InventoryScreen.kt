package com.maealdawas.app.screens.inventory

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.maealdawas.app.data.LocalStore
import com.maealdawas.app.data.SupabaseClient
import com.maealdawas.app.screens.audit.recordAudit
import com.maealdawas.app.security.InputValidation
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InventoryScreen(store: LocalStore) {

    var products by remember {
        mutableStateOf(store.getRecords("products"))
    }

    var movements by remember {
        mutableStateOf(store.getRecords("inventory_movements"))
    }

    var selectedProduct by remember { mutableStateOf("") }
    var quantity by remember { mutableStateOf("") }
    var warehouse by remember { mutableStateOf("المستودع الرئيسي") }
    var message by remember { mutableStateOf("") }
    var isAddition by remember { mutableStateOf(true) }
    var expanded by remember { mutableStateOf(false) }

    fun refreshData() {
        products = store.getRecords("products")
        movements = store.getRecords("inventory_movements")
    }

    fun updateStock(addition: Boolean) {
        val currentUserId = SupabaseClient.currentUserIdOrNull()
        val amount = InputValidation.parsePositiveFiniteDouble(quantity, InputValidation.MAX_QUANTITY)

        if (currentUserId == null) {
            message = "يرجى تسجيل الدخول أولاً"
            return
        }

        if (selectedProduct.isBlank()) {
            message = "اختر المنتج أولاً"
            return
        }

        if (amount == null) {
            message = "أدخل كمية صحيحة"
            return
        }

        val updatedProducts = store.getRecords("products")
        val updatedMovements = store.getRecords("inventory_movements")

        var productIndex = -1
        for (i in 0 until updatedProducts.length()) {
            if (updatedProducts.optJSONObject(i)?.optString("id") == selectedProduct) {
                productIndex = i
                break
            }
        }

        if (productIndex == -1) {
            message = "المنتج غير موجود"
            return
        }

        val product = updatedProducts.getJSONObject(productIndex)
        val oldStock = product.optDouble(
            "stock_quantity",
            product.optDouble("stock", 0.0)
        )

        if (!oldStock.isFinite()) {
            message = "رصيد المنتج الحالي غير صالح"
            return
        }

        val newStock = if (addition) oldStock + amount else oldStock - amount
        if (!newStock.isFinite() || newStock < 0 || newStock > InputValidation.MAX_QUANTITY) {
            message = if (newStock < 0) "الرصيد غير كافٍ للصرف" else "الكمية خارج الحد المسموح"
            return
        }

        val prevProductsJson = updatedProducts.toString()
        product.put("stock_quantity", newStock)
        product.put("stock", newStock)

        val savedProducts = store.saveData("products", updatedProducts.toString())
        if (!savedProducts) {
            message = "تعذر حفظ رصيد المنتج"
            return
        }

        val movementType = if (addition) "addition" else "withdrawal"
        val cleanWarehouse = InputValidation.sanitizeText(warehouse, 100).ifBlank { "المستودع الرئيسي" }

        val movement = JSONObject().apply {
            put("id", UUID.randomUUID().toString())
            put("product_id", selectedProduct)
            put("quantity", amount)
            put("movement_type", movementType)
            put("type", movementType)
            put("warehouse", cleanWarehouse)
            put("old_stock", oldStock)
            put("new_stock", newStock)
            put("created_by", currentUserId)
            put("created_at", System.currentTimeMillis())
            put("synced", false)
        }

        updatedMovements.put(movement)

        val savedMovement = store.saveData(
            "inventory_movements",
            updatedMovements.toString()
        )

        if (!savedMovement) {
            store.saveData("products", prevProductsJson)
            message = "تعذر حفظ حركة المخزون"
            return
        }

        recordAudit(
            store = store,
            action = if (addition) "إضافة مخزون" else "صرف مخزون",
            details = "المنتج $selectedProduct - الكمية $amount - $cleanWarehouse"
        )

        quantity = ""
        refreshData()
        message = "تم حفظ الحركة محلياً بنجاح"
    }

    val productNames = buildList {
        for (i in 0 until products.length()) {
            val product = products.optJSONObject(i) ?: continue
            add(
                product.optString("id") to
                    "${product.optString("name")} - ${product.optString("size")}"
            )
        }
    }

    val pendingCount = (0 until movements.length()).count {
        val movement = movements.optJSONObject(it)
        movement != null && !movement.optBoolean("synced", false)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {

        Text("إدارة المخزون", style = MaterialTheme.typography.headlineSmall)

        Card(Modifier.fillMaxWidth()) {
            Column(
                Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("إحصائيات الحركات", style = MaterialTheme.typography.titleMedium)
                Text("عدد الحركات المحفوظة: ${movements.length()}")
                Text("حركات بانتظار المزامنة: $pendingCount")
            }
        }

        ExposedDropdownMenuBox(
            expanded = expanded,
            onExpandedChange = { expanded = !expanded }
        ) {
            OutlinedTextField(
                value = productNames.firstOrNull { it.first == selectedProduct }?.second ?: "",
                onValueChange = {},
                readOnly = true,
                label = { Text("اختر المنتج") },
                trailingIcon = {
                    ExposedDropdownMenuDefaults.TrailingIcon(expanded)
                },
                modifier = Modifier
                    .menuAnchor(
                        ExposedDropdownMenuAnchorType.PrimaryNotEditable,
                        enabled = true
                    )
                    .fillMaxWidth()
            )

            ExposedDropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false }
            ) {
                productNames.forEach { item ->
                    DropdownMenuItem(
                        text = { Text(item.second) },
                        onClick = {
                            selectedProduct = item.first
                            expanded = false
                        }
                    )
                }
            }
        }

        OutlinedTextField(
            value = warehouse,
            onValueChange = { if (it.length <= 100) warehouse = it },
            label = { Text("المستودع") },
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = quantity,
            onValueChange = { quantity = it },
            label = { Text("الكمية") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth()
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (isAddition) {
                Button(
                    onClick = { isAddition = true },
                    modifier = Modifier.weight(1f)
                ) { Text("إضافة") }
                OutlinedButton(
                    onClick = { isAddition = false },
                    modifier = Modifier.weight(1f)
                ) { Text("صرف") }
            } else {
                OutlinedButton(
                    onClick = { isAddition = true },
                    modifier = Modifier.weight(1f)
                ) { Text("إضافة") }
                Button(
                    onClick = { isAddition = false },
                    modifier = Modifier.weight(1f)
                ) { Text("صرف") }
            }
        }

        Button(
            onClick = { updateStock(isAddition) },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (isAddition) "حفظ حركة إضافة" else "حفظ حركة صرف")
        }

        if (message.isNotBlank()) {
            Text(message, color = MaterialTheme.colorScheme.primary)
        }

        HorizontalDivider()

        Text("أرصدة المنتجات", style = MaterialTheme.typography.titleLarge)

        productNames.forEach { item ->
            val product = (0 until products.length())
                .asSequence()
                .mapNotNull { products.optJSONObject(it) }
                .firstOrNull { it.optString("id") == item.first }

            if (product != null) {
                val stock = product.optDouble(
                    "stock_quantity",
                    product.optDouble("stock", 0.0)
                )

                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text(item.second)
                        Text("الرصيد الحالي: $stock")
                    }
                }
            }
        }

        HorizontalDivider()

        Text("سجل حركات المخزون", style = MaterialTheme.typography.titleLarge)

        if (movements.length() == 0) {
            Text("لا توجد حركات مخزون حتى الآن")
        } else {
            for (i in movements.length() - 1 downTo 0) {
                val movement = movements.optJSONObject(i) ?: continue

                val productName = productNames.firstOrNull {
                    it.first == movement.optString("product_id")
                }?.second ?: "منتج غير معروف"

                val createdAt = movement.optLong("created_at", 0L)
                val date = if (createdAt > 0L) {
                    SimpleDateFormat(
                        "yyyy/MM/dd HH:mm",
                        Locale.getDefault()
                    ).format(Date(createdAt))
                } else {
                    "غير محدد"
                }

                Card(Modifier.fillMaxWidth()) {
                    Column(
                        Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(productName)
                        Text("نوع الحركة: ${movement.optString("movement_type")}")
                        Text("الكمية: ${movement.optDouble("quantity")}")
                        Text("المستودع: ${movement.optString("warehouse")}")
                        Text("التاريخ: $date")
                        Text(
                            if (movement.optBoolean("synced", false))
                                "تمت المزامنة"
                            else
                                "بانتظار المزامنة"
                        )
                    }
                }
            }
        }
    }
}
