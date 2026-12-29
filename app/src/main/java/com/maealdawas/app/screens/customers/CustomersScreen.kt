package com.maealdawas.app.screens.customers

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

@Composable
fun CustomersScreen(store: LocalStore) {
    var customers by remember {
        mutableStateOf(store.getRecords("customers"))
    }

    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("عادية") }
    var debtLimit by remember { mutableStateOf("50000") }
    var message by remember { mutableStateOf("") }

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            "إدارة البقالات والديون",
            style = MaterialTheme.typography.headlineSmall
        )

        OutlinedTextField(
            value = name,
            onValueChange = { if (it.length <= InputValidation.MAX_TEXT_LENGTH) name = it },
            label = { Text("اسم البقالة") },
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = phone,
            onValueChange = { if (it.length <= 30) phone = it },
            label = { Text("رقم الهاتف") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = address,
            onValueChange = { if (it.length <= InputValidation.MAX_TEXT_LENGTH) address = it },
            label = { Text("العنوان") },
            modifier = Modifier.fillMaxWidth()
        )

        Text("تصنيف البقالة")

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("ذهبية", "فضية", "عادية").forEach { item ->
                FilterChip(
                    selected = category == item,
                    onClick = { category = item },
                    label = { Text(item) }
                )
            }
        }

        OutlinedTextField(
            value = debtLimit,
            onValueChange = { debtLimit = it },
            label = { Text("سقف الدين بالريال") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth()
        )

        Button(
            onClick = {
                val cleanName = InputValidation.sanitizeText(name)
                val cleanPhone = InputValidation.sanitizeText(phone, 30)
                val cleanAddress = InputValidation.sanitizeText(address)
                val limit = InputValidation.parseNonNegativeFiniteDouble(debtLimit)

                if (cleanName.isBlank() || limit == null) {
                    message = "أدخل اسم البقالة وسقف دين صحيحاً."
                } else {
                    val customer = JSONObject()
                        .put("id", UUID.randomUUID().toString())
                        .put("name", cleanName)
                        .put("phone", cleanPhone)
                        .put("address", cleanAddress)
                        .put("customer_type", category)
                        .put("category", category)
                        .put("balance", 0.0)
                        .put("debtBalance", 0.0)
                        .put("credit_limit", limit)
                        .put("debtLimit", limit)
                        .put("synced", false)

                    val updated = JSONArray(store.getRecords("customers").toString())
                    updated.put(customer)

                    if (store.saveData("customers", updated.toString())) {
                        customers = updated
                        recordAudit(
                            store = store,
                            action = "إضافة بقالة",
                            details = "$cleanName (سقف الدين: ${limit.toLong()} ريال)"
                        )
                        name = ""
                        phone = ""
                        address = ""
                        category = "عادية"
                        debtLimit = "50000"
                        message = "تمت إضافة البقالة بنجاح."
                    } else {
                        message = "تعذر حفظ البقالة على الهاتف."
                    }
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("إضافة البقالة")
        }

        Text(message)

        HorizontalDivider()

        Text("قائمة البقالات", style = MaterialTheme.typography.titleLarge)

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(customers.length()) { index ->
                val item = customers.optJSONObject(index) ?: return@items
                val debt = item.optDouble(
                    "balance",
                    item.optDouble("debtBalance", 0.0)
                )
                val limit = item.optDouble(
                    "credit_limit",
                    item.optDouble("debtLimit", 0.0)
                )

                ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            item.optString("name"),
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text("الهاتف: ${item.optString("phone")}")
                        Text("العنوان: ${item.optString("address")}")
                        Text(
                            "التصنيف: ${item.optString("customer_type",
                                item.optString("category"))}"
                        )
                        Text("الدين الحالي: ${debt.toLong()} ريال")
                        Text("سقف الدين: ${limit.toLong()} ريال")

                        if (debt >= limit && limit > 0) {
                            Text(
                                "تنبيه: وصلت البقالة إلى سقف الدين!",
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }
        }
    }
}
