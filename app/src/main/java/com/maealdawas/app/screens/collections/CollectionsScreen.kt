package com.maealdawas.app.screens.collections

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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

@Composable
fun CollectionsScreen(store: LocalStore) {

    var payments by remember {
        mutableStateOf(store.getRecords("payments"))
    }

    var distributor by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var method by remember { mutableStateOf("نقدي") }
    var wallet by remember { mutableStateOf("") }
    var reference by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {

        Text(
            "التحصيلات",
            style = MaterialTheme.typography.headlineSmall
        )

        OutlinedTextField(
            value = distributor,
            onValueChange = { if (it.length <= InputValidation.MAX_TEXT_LENGTH) distributor = it },
            label = { Text("اسم الموزع") },
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = amount,
            onValueChange = { amount = it },
            label = { Text("المبلغ بالريال اليمني") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth()
        )

        Text("طريقة التحصيل")

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("نقدي", "حوالة").forEach { item ->
                FilterChip(
                    selected = method == item,
                    onClick = { method = item },
                    label = { Text(item) }
                )
            }
        }

        if (method == "حوالة") {
            OutlinedTextField(
                value = wallet,
                onValueChange = { if (it.length <= 100) wallet = it },
                label = { Text("اسم المحفظة مثل جيب") },
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = reference,
                onValueChange = { if (it.length <= 100) reference = it },
                label = { Text("رقم مرجع الحوالة") },
                modifier = Modifier.fillMaxWidth()
            )
        }

        Button(
            onClick = {
                val cleanDistributor = InputValidation.sanitizeText(distributor)
                val cleanWallet = InputValidation.sanitizeText(wallet, 100)
                val cleanRef = InputValidation.sanitizeText(reference, 100)
                val value = InputValidation.parsePositiveFiniteDouble(amount)

                if (cleanDistributor.isBlank() || value == null) {
                    message = "أدخل اسم الموزع ومبلغاً صحيحاً."
                } else if (method == "حوالة" && (cleanWallet.isBlank() || cleanRef.isBlank())) {
                    message = "أدخل اسم المحفظة ورقم مرجع الحوالة."
                } else {
                    val updated = JSONArray(store.getRecords("payments").toString())
                    val status = if (method == "حوالة") "بانتظار مراجعة المدير" else "مسجل نقدياً"
                    val currentUserId = SupabaseClient.currentUserIdOrNull().orEmpty()

                    updated.put(
                        JSONObject()
                            .put("id", UUID.randomUUID().toString())
                            .put("distributor_id", currentUserId)
                            .put("distributor", cleanDistributor)
                            .put("amount", value)
                            .put("method", method)
                            .put("wallet", cleanWallet)
                            .put("reference", cleanRef)
                            .put("status", status)
                            .put("createdAt", System.currentTimeMillis())
                            .put("synced", false)
                    )

                    if (store.saveData("payments", updated.toString())) {
                        payments = updated
                        recordAudit(
                            store = store,
                            action = "تسجيل تحصيل",
                            details = "$cleanDistributor - ${value.toLong()} ريال ($method)"
                        )
                        distributor = ""
                        amount = ""
                        wallet = ""
                        reference = ""
                        message = "تم تسجيل التحصيل."
                    } else {
                        message = "تعذر حفظ التحصيل محلياً."
                    }
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("تسجيل التحصيل")
        }

        Text(message)

        HorizontalDivider()

        Text("سجل التحصيلات", style = MaterialTheme.typography.titleLarge)

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(payments.length()) { index ->
                val item = payments.optJSONObject(payments.length() - 1 - index) ?: return@items

                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(
                        Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            item.optString("distributor"),
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text("المبلغ: ${item.optDouble("amount").toLong()} ريال")
                        Text("الطريقة: ${item.optString("method")}")
                        if (item.optString("method") == "حوالة") {
                            Text("المحفظة: ${item.optString("wallet")}")
                            Text("المرجع: ${item.optString("reference")}")
                        }
                        Text("الحالة: ${item.optString("status")}")
                    }
                }
            }
        }
    }
}
