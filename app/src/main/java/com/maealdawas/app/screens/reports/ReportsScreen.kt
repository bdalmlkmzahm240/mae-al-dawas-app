package com.maealdawas.app.screens.reports

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.maealdawas.app.data.LocalStore

@Composable
fun ReportsScreen(store: LocalStore) {

    val sales = remember {
        store.getRecords("sales")
    }

    val payments = remember {
        store.getRecords("payments")
    }

    val expenses = remember {
        store.getRecords("expenses")
    }

    val salesTotal = (0 until sales.length()).sumOf {
        val sale = sales.optJSONObject(it) ?: return@sumOf 0.0
        val amount = sale.optDouble("total_amount", sale.optDouble("total", 0.0))
        if (amount.isFinite()) amount else 0.0
    }

    val paymentsTotal = (0 until payments.length()).sumOf {
        val payment = payments.optJSONObject(it) ?: return@sumOf 0.0
        val status = payment.optString("status").trim().lowercase()
        val isPending = status == "pending" || status == "بانتظار مراجعة المدير"
        if (isPending) 0.0
        else payment.optDouble("amount", 0.0).takeIf { v -> v.isFinite() } ?: 0.0
    }

    val expensesTotal = (0 until expenses.length()).sumOf {
        val expense = expenses.optJSONObject(it) ?: return@sumOf 0.0
        expense.optDouble("amount", 0.0).takeIf { v -> v.isFinite() } ?: 0.0
    }

    val net = salesTotal - expensesTotal

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            "التقارير والإحصائيات",
            style = MaterialTheme.typography.headlineSmall
        )

        ReportCard("إجمالي المبيعات", "${salesTotal.toLong()} ريال")
        ReportCard("التحصيلات المعتمدة", "${paymentsTotal.toLong()} ريال")
        ReportCard("إجمالي المصروفات", "${expensesTotal.toLong()} ريال")
        ReportCard("صافي المبيعات بعد المصروفات", "${net.toLong()} ريال")
        ReportCard("عدد الفواتير", "${sales.length()} فاتورة")
    }
}

@Composable
private fun ReportCard(title: String, valueText: String) {
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(
                valueText,
                style = MaterialTheme.typography.headlineSmall
            )
        }
    }
}
