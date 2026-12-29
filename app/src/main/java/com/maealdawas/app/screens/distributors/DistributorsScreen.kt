package com.maealdawas.app.screens.distributors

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
fun DistributorsScreen(store: LocalStore) {

    var distributors by remember {
        mutableStateOf(store.getRecords("distributors"))
    }

    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var area by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {

        Text(
            "إدارة الموزعين",
            style = MaterialTheme.typography.headlineSmall
        )

        OutlinedTextField(
            value = name,
            onValueChange = { if (it.length <= InputValidation.MAX_TEXT_LENGTH) name = it },
            label = { Text("اسم الموزع") },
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
            value = email,
            onValueChange = { if (it.length <= 254) email = it },
            label = { Text("البريد الإلكتروني") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = area,
            onValueChange = { if (it.length <= InputValidation.MAX_TEXT_LENGTH) area = it },
            label = { Text("خط أو منطقة التوزيع") },
            modifier = Modifier.fillMaxWidth()
        )

        Button(
            onClick = {
                val cleanName = InputValidation.sanitizeText(name)
                val cleanPhone = InputValidation.sanitizeText(phone, 30)
                val cleanEmail = email.trim()
                val cleanArea = InputValidation.sanitizeText(area)

                if (cleanName.isBlank()) {
                    message = "أدخل اسم الموزع."
                } else if (cleanEmail.isNotBlank() && !InputValidation.isValidEmail(cleanEmail)) {
                    message = "أدخل بريداً إلكترونياً صحيحاً أو اتركه فارغاً."
                } else {
                    val updated = JSONArray(store.getRecords("distributors").toString())

                    updated.put(
                        JSONObject()
                            .put("id", UUID.randomUUID().toString())
                            .put("name", cleanName)
                            .put("phone", cleanPhone)
                            .put("email", cleanEmail)
                            .put("area", cleanArea)
                            .put("cashCustody", 0)
                            .put("goodsCustody", 0)
                            .put("active", true)
                    )

                    if (store.saveData("distributors", updated.toString())) {
                        distributors = updated
                        recordAudit(store, "إضافة موزع", cleanName)
                        name = ""
                        phone = ""
                        email = ""
                        area = ""
                        message = "تمت إضافة الموزع بنجاح."
                    } else {
                        message = "تعذر حفظ بيانات الموزع محلياً."
                    }
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("إضافة موزع")
        }

        Text(message)

        HorizontalDivider()

        Text(
            "قائمة الموزعين",
            style = MaterialTheme.typography.titleLarge
        )

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(distributors.length()) { index ->
                val item = distributors.optJSONObject(index) ?: return@items

                ElevatedCard(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            item.optString("name"),
                            style = MaterialTheme.typography.titleMedium
                        )

                        Text("الهاتف: ${item.optString("phone")}")
                        Text("البريد: ${item.optString("email")}")
                        Text("منطقة التوزيع: ${item.optString("area")}")
                        Text("العهدة النقدية: ${item.optDouble("cashCustody").toLong()} ريال")
                        Text("عهدة البضاعة: ${item.optDouble("goodsCustody").toLong()} ريال")
                    }
                }
            }
        }
    }
}
