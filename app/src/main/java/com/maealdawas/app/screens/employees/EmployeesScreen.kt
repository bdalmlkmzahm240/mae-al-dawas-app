package com.maealdawas.app.screens.employees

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
fun EmployeesScreen(store: LocalStore) {

    var employees by remember {
        mutableStateOf(store.getRecords("employees"))
    }

    var name by remember { mutableStateOf("") }
    var job by remember { mutableStateOf("") }
    var salary by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }

    fun markAttendance(employeeId: String, status: String) {
        val updated = JSONArray(store.getRecords("employees").toString())
        var matchedName = ""
        var found = false

        for (i in 0 until updated.length()) {
            val item = updated.optJSONObject(i) ?: continue
            if (item.optString("id") == employeeId) {
                val attendance = item.optJSONArray("attendance") ?: JSONArray()
                attendance.put(
                    JSONObject()
                        .put("status", status)
                        .put("date", System.currentTimeMillis())
                )
                item.put("attendance", attendance)
                updated.put(i, item)
                matchedName = item.optString("name")
                found = true
                break
            }
        }

        if (!found) {
            message = "تعذر العثور على الموظف."
            return
        }

        if (store.saveData("employees", updated.toString())) {
            employees = updated
            recordAudit(store, "تسجيل $status", matchedName)
            message = "تم تسجيل $status للموظف $matchedName."
        } else {
            message = "تعذر حفظ سجل الحضور محلياً."
        }
    }

    Column(
        Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("الموظفون والحضور", style = MaterialTheme.typography.headlineSmall)

        OutlinedTextField(
            value = name,
            onValueChange = { if (it.length <= InputValidation.MAX_TEXT_LENGTH) name = it },
            label = { Text("اسم الموظف") },
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = job,
            onValueChange = { if (it.length <= InputValidation.MAX_TEXT_LENGTH) job = it },
            label = { Text("الوظيفة") },
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = salary,
            onValueChange = { salary = it },
            label = { Text("الراتب الشهري") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth()
        )

        Button(
            onClick = {
                val cleanName = InputValidation.sanitizeText(name)
                val cleanJob = InputValidation.sanitizeText(job)
                val amount = InputValidation.parsePositiveFiniteDouble(salary)

                if (cleanName.isNotBlank() && cleanJob.isNotBlank() && amount != null) {
                    val updated = JSONArray(store.getRecords("employees").toString())

                    updated.put(
                        JSONObject()
                            .put("id", UUID.randomUUID().toString())
                            .put("name", cleanName)
                            .put("job", cleanJob)
                            .put("salary", amount)
                            .put("attendance", JSONArray())
                    )

                    if (store.saveData("employees", updated.toString())) {
                        employees = updated
                        recordAudit(store, "إضافة موظف", "$cleanName - $cleanJob")
                        name = ""
                        job = ""
                        salary = ""
                        message = "تم تسجيل الموظف."
                    } else {
                        message = "تعذر حفظ بيانات الموظف محلياً."
                    }
                } else {
                    message = "أكمل البيانات بشكل صحيح."
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("إضافة موظف")
        }

        Text(message)

        HorizontalDivider()

        Text("سجل الموظفين", style = MaterialTheme.typography.titleLarge)

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(employees.length()) { index ->
                val employee = employees.optJSONObject(index) ?: return@items
                val empId = employee.optString("id")

                ElevatedCard(Modifier.fillMaxWidth()) {
                    Column(
                        Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(employee.optString("name"), style = MaterialTheme.typography.titleMedium)
                        Text("الوظيفة: ${employee.optString("job")}")
                        Text("الراتب: ${employee.optDouble("salary").toLong()} ريال")

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { markAttendance(empId, "حاضر") }) {
                                Text("تسجيل حضور")
                            }

                            OutlinedButton(onClick = { markAttendance(empId, "إجازة") }) {
                                Text("إجازة")
                            }
                        }
                    }
                }
            }
        }
    }
}
