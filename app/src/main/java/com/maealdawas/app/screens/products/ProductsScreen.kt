package com.maealdawas.app.screens.products

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.maealdawas.app.data.LocalStore
import com.maealdawas.app.screens.audit.recordAudit
import com.maealdawas.app.security.InputValidation
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

private fun loadProducts(store: LocalStore): JSONArray {
    val old = store.getRecords("products")
    val updated = JSONArray()
    var changed = false

    for (i in 0 until old.length()) {
        val item = old.optJSONObject(i) ?: continue
        val id = item.optString("id")

        if (!InputValidation.isValidUuid(id)) {
            item.put("id", UUID.randomUUID().toString())
            changed = true
        }

        if (!item.has("wholesale_price")) {
            item.put("wholesale_price", item.optDouble("price", 0.0))
            changed = true
        }

        if (!item.has("retail_price")) {
            item.put("retail_price", item.optDouble("price", 0.0))
            changed = true
        }

        if (!item.has("stock_quantity")) {
            item.put("stock_quantity", item.optDouble("stock", 0.0))
            changed = true
        }

        if (!item.has("is_active")) {
            item.put("is_active", true)
            changed = true
        }

        if (!item.has("unit")) {
            item.put("unit", "عبوة")
            changed = true
        }

        updated.put(item)
    }

    if (changed) {
        store.saveData("products", updated.toString())
    }

    return updated
}

@Composable
fun ProductsScreen(store: LocalStore) {
    var products by remember {
        mutableStateOf(loadProducts(store))
    }

    var name by remember { mutableStateOf("") }
    var size by remember { mutableStateOf("20 لتر") }
    var wholesale by remember { mutableStateOf("") }
    var retail by remember { mutableStateOf("") }
    var minimum by remember { mutableStateOf("") }
    var stock by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }

    val sizes = listOf(
        "20 لتر", "5 لتر", "2 لتر", "1.5 لتر", "1 لتر"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        Text(
            text = "إدارة المنتجات",
            style = MaterialTheme.typography.headlineSmall
        )

        Spacer(Modifier.height(12.dp))

        OutlinedTextField(
            value = name,
            onValueChange = { if (it.length <= InputValidation.MAX_TEXT_LENGTH) name = it },
            label = { Text("اسم المنتج") },
            modifier = Modifier.fillMaxWidth()
        )

        Text("حجم العبوة")

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            sizes.take(3).forEach { value ->
                FilterChip(
                    selected = size == value,
                    onClick = { size = value },
                    label = { Text(value) }
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            sizes.drop(3).forEach { value ->
                FilterChip(
                    selected = size == value,
                    onClick = { size = value },
                    label = { Text(value) }
                )
            }
        }

        OutlinedTextField(
            value = wholesale,
            onValueChange = { wholesale = it },
            label = { Text("سعر الجملة") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = retail,
            onValueChange = { retail = it },
            label = { Text("سعر التجزئة") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = minimum,
            onValueChange = { minimum = it },
            label = { Text("الحد الأدنى للسعر (اختياري)") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = stock,
            onValueChange = { stock = it },
            label = { Text("الكمية المتوفرة") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth()
        )

        Button(
            onClick = {
                val cleanName = InputValidation.sanitizeText(name)
                val w = InputValidation.parseNonNegativeFiniteDouble(wholesale)
                val r = InputValidation.parseNonNegativeFiniteDouble(retail)
                val m = if (minimum.isBlank()) null
                else InputValidation.parseNonNegativeFiniteDouble(minimum)
                val q = InputValidation.parseNonNegativeFiniteDouble(stock, InputValidation.MAX_QUANTITY)

                if (
                    cleanName.isBlank() || w == null || r == null || q == null ||
                    (minimum.isNotBlank() && m == null)
                ) {
                    message = "تأكد من إدخال البيانات والأسعار بشكل صحيح"
                } else if (m != null && (m > w || m > r)) {
                    message = "الحد الأدنى للسعر يجب ألا يتجاوز سعر الجملة أو التجزئة"
                } else {
                    val updated = JSONArray(store.getRecords("products").toString())

                    val product = JSONObject()
                        .put("id", UUID.randomUUID().toString())
                        .put("name", cleanName)
                        .put("size", size)
                        .put("unit", "عبوة")
                        .put("wholesale_price", w)
                        .put("retail_price", r)
                        .put("min_price", m ?: 0.0)
                        .put("stock_quantity", q)
                        .put("is_active", true)

                    updated.put(product)
                    if (store.saveData("products", updated.toString())) {
                        products = updated
                        recordAudit(
                            store = store,
                            action = "إضافة منتج",
                            details = "$cleanName - $size"
                        )
                        name = ""
                        wholesale = ""
                        retail = ""
                        minimum = ""
                        stock = ""
                        message = "تم حفظ المنتج محلياً بنجاح"
                    } else {
                        message = "تعذر حفظ المنتج محلياً"
                    }
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("إضافة المنتج")
        }

        if (message.isNotBlank()) {
            Text(message)
        }

        HorizontalDivider(Modifier.padding(vertical = 12.dp))

        Text("المنتجات المسجلة")

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(products.length()) { index ->
                val item = products.optJSONObject(index) ?: return@items

                ElevatedCard(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Text(
                            item.optString("name"),
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text("الحجم: ${item.optString("size")}")
                        Text("الجملة: ${item.optDouble("wholesale_price")} ريال")
                        Text("التجزئة: ${item.optDouble("retail_price")} ريال")
                        Text("المخزون: ${item.optDouble("stock_quantity")}")
                    }
                }
            }
        }
    }
}
