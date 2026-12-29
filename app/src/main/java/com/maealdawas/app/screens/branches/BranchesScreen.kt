package com.maealdawas.app.screens.branches

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.maealdawas.app.data.LocalStore
import com.maealdawas.app.screens.audit.recordAudit
import com.maealdawas.app.security.InputValidation
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

@Composable
fun BranchesScreen(store: LocalStore) {

    var branches by remember {
        mutableStateOf(store.getRecords("branches"))
    }

    var branchName by remember { mutableStateOf("") }
    var branchAddress by remember { mutableStateOf("") }

    var lineName by remember { mutableStateOf("") }
    var distributorName by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }

    var selectedBranch by remember { mutableStateOf(0) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {

        Text(
            text = "إدارة الفروع وخطوط التوزيع",
            style = MaterialTheme.typography.headlineSmall
        )

        HorizontalDivider()

        Text("إضافة فرع", style = MaterialTheme.typography.titleLarge)

        OutlinedTextField(
            value = branchName,
            onValueChange = { if (it.length <= InputValidation.MAX_TEXT_LENGTH) branchName = it },
            label = { Text("اسم الفرع") },
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = branchAddress,
            onValueChange = { if (it.length <= InputValidation.MAX_TEXT_LENGTH) branchAddress = it },
            label = { Text("عنوان الفرع") },
            modifier = Modifier.fillMaxWidth()
        )

        Button(
            onClick = {
                val cleanName = InputValidation.sanitizeText(branchName)
                val cleanAddress = InputValidation.sanitizeText(branchAddress)
                if (cleanName.isNotBlank()) {
                    val updated = JSONArray(store.getRecords("branches").toString())

                    updated.put(
                        JSONObject()
                            .put("id", UUID.randomUUID().toString())
                            .put("name", cleanName)
                            .put("address", cleanAddress)
                            .put("lines", JSONArray())
                    )

                    if (store.saveData("branches", updated.toString())) {
                        branches = updated
                        recordAudit(store, "إضافة فرع", cleanName)
                        branchName = ""
                        branchAddress = ""
                        message = "تمت إضافة الفرع."
                    } else {
                        message = "تعذر حفظ الفرع محلياً."
                    }
                } else {
                    message = "أدخل اسم الفرع."
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("حفظ الفرع")
        }

        HorizontalDivider()

        Text("إضافة خط توزيع", style = MaterialTheme.typography.titleLarge)

        if (branches.length() == 0) {
            Text("أضف فرعاً أولاً.")
        } else {
            val safeSelected = selectedBranch.coerceIn(0, branches.length() - 1)
            if (safeSelected != selectedBranch) {
                selectedBranch = safeSelected
            }

            (0 until branches.length()).forEach { index ->
                val branch = branches.optJSONObject(index) ?: return@forEach

                Row {
                    RadioButton(
                        selected = safeSelected == index,
                        onClick = { selectedBranch = index }
                    )

                    Text(
                        branch.optString("name"),
                        modifier = Modifier.padding(top = 12.dp)
                    )
                }
            }

            OutlinedTextField(
                value = lineName,
                onValueChange = { if (it.length <= InputValidation.MAX_TEXT_LENGTH) lineName = it },
                label = { Text("اسم منطقة أو خط التوزيع") },
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = distributorName,
                onValueChange = { if (it.length <= InputValidation.MAX_TEXT_LENGTH) distributorName = it },
                label = { Text("اسم الموزع المسؤول") },
                modifier = Modifier.fillMaxWidth()
            )

            Button(
                onClick = {
                    val cleanLine = InputValidation.sanitizeText(lineName)
                    val cleanDist = InputValidation.sanitizeText(distributorName)
                    if (cleanLine.isNotBlank() && cleanDist.isNotBlank()) {
                        val updated = JSONArray(store.getRecords("branches").toString())
                        if (safeSelected !in 0 until updated.length()) {
                            message = "اختر فرعاً صحيحاً."
                            return@Button
                        }

                        val branch = updated.optJSONObject(safeSelected) ?: run {
                            message = "تعذر العثور على الفرع."
                            return@Button
                        }

                        val lines = branch.optJSONArray("lines") ?: JSONArray()
                        lines.put(
                            JSONObject()
                                .put("name", cleanLine)
                                .put("distributor", cleanDist)
                        )

                        branch.put("lines", lines)
                        updated.put(safeSelected, branch)

                        if (store.saveData("branches", updated.toString())) {
                            branches = updated
                            recordAudit(store, "إضافة خط توزيع", "$cleanLine - $cleanDist")
                            lineName = ""
                            distributorName = ""
                            message = "تمت إضافة خط التوزيع."
                        } else {
                            message = "تعذر حفظ خط التوزيع محلياً."
                        }
                    } else {
                        message = "أدخل اسم الخط واسم الموزع."
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("حفظ خط التوزيع")
            }
        }

        Text(message)

        HorizontalDivider()

        Text("الفروع المسجلة", style = MaterialTheme.typography.titleLarge)

        for (index in 0 until branches.length()) {
            val branch = branches.optJSONObject(index) ?: continue
            val lines = branch.optJSONArray("lines") ?: JSONArray()

            ElevatedCard(
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        branch.optString("name"),
                        style = MaterialTheme.typography.titleMedium
                    )

                    Text("العنوان: ${branch.optString("address")}")
                    Text("خطوط التوزيع: ${lines.length()}")

                    for (i in 0 until lines.length()) {
                        val line = lines.optJSONObject(i) ?: continue
                        Text("• ${line.optString("name")}")
                        Text("  الموزع: ${line.optString("distributor")}")
                    }
                }
            }
        }
    }
}
