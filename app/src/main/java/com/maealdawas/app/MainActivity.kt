package com.maealdawas.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

import com.maealdawas.app.data.AccountAccessException
import com.maealdawas.app.data.LocalStore
import com.maealdawas.app.data.SupabaseClient
import com.maealdawas.app.data.syncLocalInventory
import com.maealdawas.app.data.syncLocalProducts
import com.maealdawas.app.data.syncLocalSales
import com.maealdawas.app.security.InputValidation

import com.maealdawas.app.screens.audit.AuditScreen
import com.maealdawas.app.screens.audit.recordAudit
import com.maealdawas.app.screens.auth.LoginScreen
import com.maealdawas.app.screens.branches.BranchesScreen
import com.maealdawas.app.screens.collections.CollectionsScreen
import com.maealdawas.app.screens.custody.CustodyScreen
import com.maealdawas.app.screens.customers.CustomersScreen
import com.maealdawas.app.screens.distributors.DistributorsScreen
import com.maealdawas.app.screens.employees.EmployeesScreen
import com.maealdawas.app.screens.expenses.ExpensesScreen
import com.maealdawas.app.screens.inventory.InventoryScreen
import com.maealdawas.app.screens.products.ProductsScreen
import com.maealdawas.app.screens.reports.ReportsScreen
import com.maealdawas.app.screens.sales.SalesScreen

import kotlinx.coroutines.launch

private val Blue = Color(0xFF063B65)
private val Background = Color(0xFFF2F6FA)

private val AppColorScheme = lightColorScheme(
    primary = Blue,
    onPrimary = Color.White,
    background = Background,
    surface = Color.White
)

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        SupabaseClient.initialize(applicationContext)

        setContent {
            MaterialTheme(colorScheme = AppColorScheme) {
                val context = LocalContext.current
                val store = remember { LocalStore(context) }

                var isLoggedIn by remember {
                    mutableStateOf(false)
                }

                var userRole by remember {
                    mutableStateOf("")
                }

                var activeUserId by remember {
                    mutableStateOf<String?>(null)
                }

                val performLogout: () -> Unit = {
                    store.setActiveUser(null)
                    activeUserId = null
                    userRole = ""
                    isLoggedIn = false
                }

                if (isLoggedIn && userRole in InputValidation.ALLOWED_ROLES && activeUserId != null) {
                    AppScreen(
                        store = store,
                        role = userRole,
                        onRoleUpdated = { updatedRole ->
                            userRole = updatedRole
                        },
                        onLogout = performLogout
                    )
                } else {
                    Surface(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Background)
                            .systemBarsPadding()
                            .imePadding()
                    ) {
                        LoginScreen(
                            onLoginSuccess = { role ->
                                val currentId = SupabaseClient.currentUserIdOrNull()
                                if (currentId != null && role in InputValidation.ALLOWED_ROLES) {
                                    store.setActiveUser(currentId)
                                    recordAudit(
                                        store = store,
                                        action = "تسجيل دخول",
                                        details = "دخول ناجح بصلاحية $role",
                                        user = role
                                    )
                                    activeUserId = currentId
                                    userRole = role
                                    isLoggedIn = true
                                } else {
                                    performLogout()
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun AppScreen(
    store: LocalStore,
    role: String,
    onRoleUpdated: (String) -> Unit,
    onLogout: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    var selectedPage by remember {
        mutableStateOf("الرئيسية")
    }

    var isSyncing by remember {
        mutableStateOf(false)
    }

    var isLoggingOut by remember {
        mutableStateOf(false)
    }

    var syncMessage by remember {
        mutableStateOf("")
    }

    val pages = when (role) {
        "manager" -> listOf(
            "الرئيسية",
            "المنتجات",
            "المبيعات",
            "البقالات",
            "الموزعين",
            "التحصيلات",
            "العهدة",
            "المصروفات",
            "التقارير",
            "المخزون",
            "الفروع",
            "الموظفون",
            "سجل التدقيق"
        )

        "distributor" -> listOf(
            "الرئيسية",
            "المبيعات",
            "البقالات",
            "التحصيلات",
            "العهدة"
        )

        "accountant" -> listOf(
            "الرئيسية",
            "المبيعات",
            "البقالات",
            "التحصيلات",
            "العهدة",
            "المصروفات",
            "التقارير"
        )

        "warehouse" -> listOf(
            "الرئيسية",
            "المنتجات",
            "المخزون",
            "العهدة"
        )

        else -> emptyList()
    }

    LaunchedEffect(role) {
        if (selectedPage !in pages) {
            selectedPage = "الرئيسية"
        }
    }

    // Re-validate active status and role on resume; revoke access if disabled on server.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                scope.launch {
                    try {
                        val serverRole = SupabaseClient.getActiveRole()
                        if (serverRole != role) {
                            onRoleUpdated(serverRole)
                        }
                    } catch (_: AccountAccessException) {
                        SupabaseClient.safeSignOut()
                        onLogout()
                    } catch (_: Exception) {
                        // Keep offline access if network is temporarily unavailable.
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Blue)
            .systemBarsPadding()
            .imePadding()
    ) {

        // رأس التطبيق
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Blue)
                .padding(16.dp)
        ) {

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {

                Column {
                    Text(
                        text = "مياه الدواس",
                        color = Color.White,
                        fontSize = 25.sp
                    )

                    Text(
                        text = when (role) {
                            "manager" -> "مركز تحكم المدير"
                            "distributor" -> "لوحة الموزع"
                            "accountant" -> "لوحة المحاسب"
                            "warehouse" -> "إدارة المستودع"
                            else -> "النظام"
                        },
                        color = Color.White
                    )
                }

                TextButton(
                    enabled = !isLoggingOut && !isSyncing,
                    onClick = {
                        isLoggingOut = true
                        syncMessage = ""
                        scope.launch {
                            try {
                                recordAudit(
                                    store = store,
                                    action = "تسجيل خروج",
                                    details = "خروج المستخدم من التطبيق",
                                    user = role
                                )
                                SupabaseClient.safeSignOut()
                            } finally {
                                isLoggingOut = false
                                onLogout()
                            }
                        }
                    }
                ) {
                    Text(
                        if (isLoggingOut) "..." else "خروج",
                        color = Color.White
                    )
                }
            }

            // مزامنة فواتير المبيعات للمدير والموزع
            if (role == "manager" || role == "distributor") {

                Spacer(Modifier.height(8.dp))

                OutlinedButton(
                    enabled = !isSyncing && !isLoggingOut,
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = Color.White
                    ),
                    onClick = {
                        scope.launch {
                            isSyncing = true
                            syncMessage = "جاري مزامنة فواتير المبيعات..."

                            try {
                                val result = syncLocalSales(store)
                                syncMessage = result.message
                                recordAudit(
                                    store = store,
                                    action = "مزامنة المبيعات",
                                    details = result.message,
                                    user = role
                                )
                            } catch (e: Exception) {
                                syncMessage = InputValidation.sanitizeErrorMessage(
                                    e,
                                    "فشلت مزامنة الفواتير."
                                )
                            } finally {
                                isSyncing = false
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("مزامنة فواتير المبيعات")
                }
            }

            // مزامنة المنتجات والمخزون للمدير والمستودع (المنتجات للمدير فقط)
            if (role == "manager" || role == "warehouse") {

                Spacer(Modifier.height(8.dp))

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {

                    if (role == "manager") {
                        OutlinedButton(
                            enabled = !isSyncing && !isLoggingOut,
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = Color.White
                            ),
                            onClick = {
                                scope.launch {
                                    isSyncing = true
                                    syncMessage = "جاري مزامنة المنتجات..."

                                    try {
                                        val result = syncLocalProducts(store)
                                        syncMessage = result.message
                                        recordAudit(
                                            store = store,
                                            action = "مزامنة المنتجات",
                                            details = result.message,
                                            user = role
                                        )
                                    } catch (e: Exception) {
                                        syncMessage = InputValidation.sanitizeErrorMessage(
                                            e,
                                            "فشلت مزامنة المنتجات."
                                        )
                                    } finally {
                                        isSyncing = false
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("مزامنة المنتجات")
                        }
                    }

                    OutlinedButton(
                        enabled = !isSyncing && !isLoggingOut,
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = Color.White
                        ),
                        onClick = {
                            scope.launch {
                                isSyncing = true
                                syncMessage = "جاري مزامنة المخزون..."

                                try {
                                    val result = syncLocalInventory(store)
                                    syncMessage = result.message
                                    recordAudit(
                                        store = store,
                                        action = "مزامنة المخزون",
                                        details = result.message,
                                        user = role
                                    )
                                } catch (e: Exception) {
                                    syncMessage = InputValidation.sanitizeErrorMessage(
                                        e,
                                        "فشلت مزامنة المخزون."
                                    )
                                } finally {
                                    isSyncing = false
                                }
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("مزامنة المخزون")
                    }
                }
            }

            if (syncMessage.isNotBlank()) {
                Text(
                    text = syncMessage,
                    color = Color.White,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
        }

        // قائمة الأقسام
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.White)
                .horizontalScroll(rememberScrollState())
        ) {

            pages.forEach { page ->

                Column(
                    modifier = Modifier
                        .clickable {
                            selectedPage = page
                        }
                        .padding(
                            horizontal = 14.dp,
                            vertical = 16.dp
                        )
                ) {

                    Text(
                        text = page,
                        color = if (selectedPage == page)
                            Blue
                        else
                            Color.DarkGray,
                        style = MaterialTheme.typography.labelLarge
                    )

                    if (selectedPage == page) {
                        HorizontalDivider(
                            color = Blue,
                            thickness = 3.dp
                        )
                    }
                }
            }
        }

        // محتوى الصفحات (محمي بالتحقق من الصلاحيات)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Background)
                .padding(8.dp)
        ) {

            if (selectedPage !in pages) {
                Text("القسم غير متاح")
            } else when (selectedPage) {

                "الرئيسية" -> {

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {

                        Text(
                            text = "لوحة التحكم",
                            style = MaterialTheme.typography.headlineSmall,
                            color = Blue
                        )

                        ElevatedCard(
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                Modifier.padding(18.dp)
                            ) {
                                Text(
                                    text = when (role) {
                                        "manager" -> "مرحباً بك في مركز تحكم المدير"
                                        "distributor" -> "مرحباً بك في لوحة الموزع"
                                        "accountant" -> "مرحباً بك في لوحة المحاسب"
                                        "warehouse" -> "مرحباً بك في إدارة المستودع"
                                        else -> "مرحباً بك"
                                    },
                                    style = MaterialTheme.typography.titleMedium
                                )

                                Text(
                                    text = "مياه الدواس لإدارة التوزيع والحسابات"
                                )
                            }
                        }

                        pages.drop(1).forEach { page ->

                            OutlinedButton(
                                onClick = {
                                    selectedPage = page
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(page)
                            }
                        }
                    }
                }

                "المنتجات" -> ProductsScreen(store)

                "المبيعات" -> SalesScreen(store)

                "البقالات" -> CustomersScreen(store)

                "الموزعين" -> DistributorsScreen(store)

                "التحصيلات" -> CollectionsScreen(store)

                "العهدة" -> CustodyScreen(store)

                "المصروفات" -> ExpensesScreen(store)

                "التقارير" -> ReportsScreen(store)

                "المخزون" -> InventoryScreen(store)

                "الفروع" -> BranchesScreen(store)

                "الموظفون" -> EmployeesScreen(store)

                "سجل التدقيق" -> AuditScreen(store)

                else -> {
                    Text("القسم غير متاح")
                }
            }
        }
    }
}
