package com.maealdawas.app.screens.custody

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
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

@Composable
fun CustodyScreen(store: LocalStore) {

    var records by remember {
        mutableStateOf(store.getRecords("custody"))
    }

    var distributor by remember { mutableStateOf("") }
    var openingCash by remember { mutableStateOf("0") }
    var receivedCash by remember { mutableStateOf("0") }
    var collectedCash by remember { mutableStateOf("0") }
    var transferredCash by remember { mutableStateOf("0") }
    var expenses by remember { mutableStateOf("0") }
    var openingGoods by remember { mutableStateOf("0") }
    var closingGoods by remember { mutableStateOf("0") }
    var message by remember { mutableStateOf("") }

    val openVal = InputValidation.parseNonNegativeFiniteDouble(openingCash) ?: 0.0
    val recvVal = InputValidation.parseNonNegativeFiniteDouble(receivedCash) ?: 0.0
    val collVal = InputValidation.parseNonNegativeFiniteDouble(collectedCash) ?: 0.0
    val transVal = InputValidation.parseNonNegativeFiniteDouble(transferredCash) ?: 0.0
    val expVal = InputValidation.parseNonNegativeFiniteDouble(expenses) ?: 0.0

    val closingCash = openVal + recvVal - collVal - transVal - expVal

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {

        Text("العهدة والتسوية اليومية", style = MaterialTheme.typography.headlineSmall)

        OutlinedTextField(
            value = distributor,
            onValueChange = { if (it.length <= InputValidation.MAX_TEXT_LENGTH) distributor = it },
            label = { Text("اسم الموزع") },
            modifier = Modifier.fillMaxWidth()
        )

        AmountField(openingCash, { openingCash = it }, "الرصيد النقدي الافتتاحي")
        AmountField(receivedCash, { receivedCash = it }, "المبالغ المستلمة")
        AmountField(collectedCash, { collectedCash = it }, "المبالغ المحصلة")
        AmountField(transferredCash, { transferredCash = it }, "المبالغ المسلمة للمدير")
        AmountField(expenses, { expenses = it }, "المصروفات")
        AmountField(openingGoods, { openingGoods = it }, "قيمة البضاعة أول اليوم")
        AmountField(closingGoods, { closingGoods = it }, "قيمة البضاعة آخر اليوم")

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("النقد المتوقع في نهاية اليوم")
                Text(
                    "${closingCash.toLong()} ريال",
                    style = MaterialTheme.typography.headlineSmall
                )
                Text("المعادلة: الافتتاحي + المستلم - المحصل - المسلم - المصروفات")
            }
        }

        Button(
            onClick = {
                val cleanDistributor = InputValidation.sanitizeText(distributor)
                val open = InputValidation.parseNonNegativeFiniteDouble(openingCash)
                val recv = InputValidation.parseNonNegativeFiniteDouble(receivedCash)
                val coll = InputValidation.parseNonNegativeFiniteDouble(collectedCash)
                val trans = InputValidation.parseNonNegativeFiniteDouble(transferredCash)
                val exp = InputValidation.parseNonNegativeFiniteDouble(expenses)
                val openGoods = InputValidation.parseNonNegativeFiniteDouble(openingGoods)
                val closeGoods = InputValidation.parseNonNegativeFiniteDouble(closingGoods)

                if (
                    cleanDistributor.isNotBlank() &&
                    open != null && recv != null && coll != null &&
                    trans != null && exp != null &&
                    openGoods != null && closeGoods != null
                ) {
                    val computedClosing = open + recv - coll - trans - exp
                    val updated = JSONArray(store.getRecords("custody").toString())
                    val currentUserId = SupabaseClient.currentUserIdOrNull().orEmpty()

                    updated.put(
                        JSONObject()
                            .put("id", UUID.randomUUID().toString())
                            .put("distributor_id", currentUserId)
                            .put("distributor", cleanDistributor)
                            .put("openingCash", open)
                            .put("receivedCash", recv)
                            .put("collectedCash", coll)
                            .put("transferredCash", trans)
                            .put("expenses", exp)
                            .put("closingCash", computedClosing)
                            .put("openingGoods", openGoods)
                            .put("closingGoods", closeGoods)
                            .put("createdAt", System.currentTimeMillis())
                            .put("synced", false)
                    )

                    if (store.saveData("custody", updated.toString())) {
                        records = updated
                        recordAudit(
                            store = store,
                            action = "حفظ تسوية عهدة",
                            details = "$cleanDistributor - النقد الختامي ${computedClosing.toLong()} ريال"
                        )
                        distributor = ""
                        openingCash = "0"
                        receivedCash = "0"
                        collectedCash = "0"
                        transferredCash = "0"
                        expenses = "0"
                        openingGoods = "0"
                        closingGoods = "0"
                        message = "تم حفظ التسوية."
                    } else {
                        message = "تعذر حفظ التسوية محلياً."
                    }
                } else {
                    message = "تأكد من اسم الموزع وصحة جميع المبالغ."
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("حفظ التسوية اليومية")
        }

        Text(message)

        HorizontalDivider()

        Text("سجل التسويات", style = MaterialTheme.typography.titleLarge)

        for (index in 0 until records.length()) {
            val item = records.optJSONObject(records.length() - 1 - index) ?: continue

            ElevatedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text(item.optString("distributor"), style = MaterialTheme.typography.titleMedium)
                    Text("النقد الختامي: ${item.optDouble("closingCash").toLong()} ريال")
                    Text("بضاعة أول اليوم: ${item.optDouble("openingGoods").toLong()} ريال")
                    Text("بضاعة آخر اليوم: ${item.optDouble("closingGoods").toLong()} ريال")
                }
            }
        }
    }
}

@Composable
private fun AmountField(
    value: String,
    onChange: (String) -> Unit,
    label: String
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = Modifier.fillMaxWidth()
    )
}
