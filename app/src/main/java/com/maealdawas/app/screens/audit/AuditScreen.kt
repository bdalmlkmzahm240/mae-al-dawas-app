package com.maealdawas.app.screens.audit

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.maealdawas.app.data.LocalStore
import com.maealdawas.app.data.SupabaseClient
import com.maealdawas.app.security.InputValidation
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

@Composable
fun AuditScreen(store: LocalStore) {

    val logs = remember {
        store.getRecords("audit_logs")
    }

    Column(
        Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            "سجل التدقيق والعمليات",
            style = MaterialTheme.typography.headlineSmall
        )

        Text("عدد العمليات المسجلة: ${logs.length()}")

        HorizontalDivider()

        if (logs.length() == 0) {
            Text("لا توجد عمليات مسجلة حتى الآن.")
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(logs.length()) { index ->
                    val log = logs.optJSONObject(logs.length() - 1 - index) ?: return@items

                    val createdAt = log.optLong("createdAt", 0L)
                    val formattedDate = if (createdAt > 0L) {
                        SimpleDateFormat(
                            "yyyy/MM/dd - hh:mm a",
                            Locale.getDefault()
                        ).format(Date(createdAt))
                    } else {
                        "غير محدد"
                    }

                    ElevatedCard(Modifier.fillMaxWidth()) {
                        Column(
                            Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text(
                                log.optString("action"),
                                style = MaterialTheme.typography.titleMedium
                            )

                            Text("المستخدم: ${log.optString("user")}")
                            Text("التفاصيل: ${log.optString("details")}")
                            Text("التاريخ: $formattedDate")
                        }
                    }
                }
            }
        }
    }
}

fun recordAudit(
    store: LocalStore,
    action: String,
    details: String,
    user: String? = null
): Boolean {
    val resolvedUser = user?.takeIf { it.isNotBlank() }
        ?: SupabaseClient.currentUserIdOrNull()
        ?: "غير معروف"

    val log = JSONObject()
        .put("id", UUID.randomUUID().toString())
        .put("action", InputValidation.sanitizeText(action, 100))
        .put("details", InputValidation.sanitizeText(details, InputValidation.MAX_NOTES_LENGTH))
        .put("user", InputValidation.sanitizeText(resolvedUser, 100))
        .put("createdAt", System.currentTimeMillis())

    return store.saveRecord("audit_logs", log)
}
