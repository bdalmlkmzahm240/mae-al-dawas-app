package com.maealdawas.app.screens.expenses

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
fun ExpensesScreen(store: LocalStore) {

    var records by remember {
        mutableStateOf(store.getRecords("expenses"))
    }

    var title by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("مصروف تشغيلي") }
    var notes by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }

    val categories = listOf(
        "مصروف تشغيلي",
        "رواتب",
        "وقود",
        "صيانة",
        "مشتريات",
        "أخرى"
    )

    val totalExpenses = (0 until records.length()).sumOf {
        val value = records.optJSONObject(it)?.optDouble("amount", 0.0) ?: 0.0
        if (value.isFinite()) value else 0.0
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {

        Text("المصروفات والرواتب", style = MaterialTheme.typography.headlineSmall)

        Text("إجمالي المصروفات: ${totalExpenses.toLong()} ريال")

        OutlinedTextField(
            value = title,
            onValueChange = { if (it.length <= InputValidation.MAX_TEXT_LENGTH) title = it },
            label = { Text("بيان المصروف أو اسم الموظف") },
            modifier = Modifier.fillMaxWidth()
        )

        Text("نوع المصروف")

        Column {
            categories.chunked(2).forEach { group ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    group.forEach { item ->
                        FilterChip(
                            selected = category == item,
                            onClick = { category = item },
                            label = { Text(item) }
                        )
                    }
                }
            }
        }

        OutlinedTextField(
            value = amount,
            onValueChange = { amount = it },
            label = { Text("المبلغ بالريال اليمني") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = notes,
            onValueChange = { if (it.length <= InputValidation.MAX_NOTES_LENGTH) notes = it },
            label = { Text("ملاحظات") },
            modifier = Modifier.fillMaxWidth()
        )

        Button(
            onClick = {
                val cleanTitle = InputValidation.sanitizeText(title)
                val cleanNotes = InputValidation.sanitizeText(notes, InputValidation.MAX_NOTES_LENGTH)
                val value = InputValidation.parsePositiveFiniteDouble(amount)

                if (cleanTitle.isNotBlank() && value != null) {
                    val updated = JSONArray(store.getRecords("expenses").toString())

                    updated.put(
                        JSONObject()
                            .put("id", UUID.randomUUID().toString())
                            .put("title", cleanTitle)
                            .put("category", category)
                            .put("amount", value)
                            .put("notes", cleanNotes)
                            .put("createdAt", System.currentTimeMillis())
                    )

                    if (store.saveData("expenses", updated.toString())) {
                        records = updated
                        recordAudit(
                            store = store,
                            action = "تسجيل مصروف",
                            details = "$cleanTitle - ${value.toLong()} ريال ($category)"
                        )
                        title = ""
                        amount = ""
                        notes = ""
                        message = "تم تسجيل المصروف بنجاح."
                    } else {
                        message = "تعذر حفظ المصروف محلياً."
                    }
                } else {
                    message = "أدخل البيان والمبلغ بشكل صحيح."
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("حفظ المصروف")
        }

        Text(message)

        HorizontalDivider()

        Text("سجل المصروفات", style = MaterialTheme.typography.titleLarge)

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(records.length()) { index ->
                val item = records.optJSONObject(records.length() - 1 - index) ?: return@items

                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text(item.optString("title"), style = MaterialTheme.typography.titleMedium)
                        Text("التصنيف: ${item.optString("category")}")
                        Text("المبلغ: ${item.optDouble("amount").toLong()} ريال")
                        Text("ملاحظات: ${item.optString("notes")}")
                    }
                }
            }
        }
    }
}
