package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import com.example.data.database.AppDatabase
import com.example.data.notification.LoanReminderReceiver
import com.example.data.notification.LoanReminderScheduler
import com.example.data.preferences.PreferencesHelper
import com.example.data.repository.LoanRepository
import com.example.ui.components.ExportAccountingCsvDialog
import com.example.ui.screens.*
import com.example.ui.theme.EmeraldGreen
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.LoanViewModel
import com.example.ui.viewmodel.LoanViewModelFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private lateinit var database: AppDatabase
    private lateinit var repository: LoanRepository
    private lateinit var viewModel: LoanViewModel
    private lateinit var prefsHelper: PreferencesHelper
    private var requestedTabState by mutableStateOf("dashboard")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Ensure notification channels exist and resolve any deep-link tab from notification
        LoanReminderReceiver.createNotificationChannels(applicationContext)
        requestedTabState = resolveTabFromIntent(intent)

        // Request notification permission for Android 13+
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 101)
            }
        }

        // 1. Initialize DB and Security Preferences
        database = AppDatabase.getDatabase(this)
        repository = LoanRepository(
            clientDao = database.clientDao(),
            loanDao = database.loanDao(),
            paymentDao = database.paymentDao()
        )
        
        prefsHelper = PreferencesHelper(this)

        val factory = LoanViewModelFactory(repository)
        viewModel = ViewModelProvider(this, factory)[LoanViewModel::class.java]

        // Keep local alarms synchronized with current database state and evaluate due/overdue alerts once per day
        lifecycleScope.launch {
            combine(viewModel.loansState, viewModel.paymentsState) { loanList, paymentList ->
                loanList to paymentList
            }.collect { (loanList, paymentList) ->
                LoanReminderScheduler.syncAllReminders(applicationContext, loanList, paymentList)
                if (loanList.isNotEmpty() &&
                    prefsHelper.isNotificationsEnabled &&
                    LoanReminderReceiver.canPostNotifications(applicationContext)
                ) {
                    LoanReminderScheduler.checkAndNotifyNow(
                        context = applicationContext,
                        loans = loanList,
                        payments = paymentList,
                        force = false
                    )
                }
            }
        }

        setContent {
            MyApplicationTheme {
                // Keep track of authentication lock state
                var isUserAuthenticated by remember { 
                    mutableStateOf(!prefsHelper.isAuthEnabled) 
                }

                if (!isUserAuthenticated) {
                    LoginScreen(
                        prefsHelper = prefsHelper,
                        onLoginSuccess = { isUserAuthenticated = true }
                    )
                } else {
                    AppMainLayout(
                        viewModel = viewModel,
                        prefsHelper = prefsHelper,
                        initialTab = requestedTabState,
                        onResetDatabase = {
                            lifecycleScope.launch(Dispatchers.IO) {
                                database.clearAllTables()
                            }
                        }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        requestedTabState = resolveTabFromIntent(intent)
    }

    private fun resolveTabFromIntent(intent: Intent?): String {
        val target = intent?.getStringExtra(LoanReminderReceiver.EXTRA_OPEN_TAB)
        return when (target) {
            "dashboard", "clients", "loans", "settings" -> target
            else -> "dashboard"
        }
    }
}

@Composable
fun AppMainLayout(
    viewModel: LoanViewModel,
    prefsHelper: PreferencesHelper,
    initialTab: String = "dashboard",
    onResetDatabase: () -> Unit
) {
    var currentTab by remember { mutableStateOf(initialTab) }
    LaunchedEffect(initialTab) {
        currentTab = initialTab
    }
    var showExportCsvDialog by remember { mutableStateOf(false) }
    var exportFeedback by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    // State Collection
    val clients by viewModel.clientsState.collectAsState()
    val loans by viewModel.loansState.collectAsState()
    val payments by viewModel.paymentsState.collectAsState()
    val stats by viewModel.statsState.collectAsState()
    val loanSummaries by viewModel.loanSummariesState.collectAsState()

    Scaffold(
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surface,
                tonalElevation = NavigationBarDefaults.Elevation
            ) {
                NavigationBarItem(
                    selected = currentTab == "dashboard",
                    onClick = { currentTab = "dashboard" },
                    label = { Text("Resumen", fontWeight = FontWeight.Bold) },
                    icon = { Icon(Icons.Default.Dashboard, contentDescription = "Dashboard") }
                )
                NavigationBarItem(
                    selected = currentTab == "clients",
                    onClick = { currentTab = "clients" },
                    label = { Text("Clientes", fontWeight = FontWeight.Bold) },
                    icon = { Icon(Icons.Default.Group, contentDescription = "Clientes") }
                )
                NavigationBarItem(
                    selected = currentTab == "loans",
                    onClick = { currentTab = "loans" },
                    label = { Text("Préstamos", fontWeight = FontWeight.Bold) },
                    icon = { Icon(Icons.Default.ReceiptLong, contentDescription = "Préstamos") }
                )
                NavigationBarItem(
                    selected = currentTab == "settings",
                    onClick = { currentTab = "settings" },
                    label = { Text("Ajustes", fontWeight = FontWeight.Bold) },
                    icon = { Icon(Icons.Default.Settings, contentDescription = "Ajustes") }
                )
            }
        },
        modifier = Modifier.fillMaxSize()
    ) { innerPadding ->
        AnimatedContent(
            targetState = currentTab,
            transitionSpec = {
                fadeIn().togetherWith(fadeOut())
            },
            modifier = Modifier.padding(innerPadding),
            label = "tab_navigation"
        ) { tab ->
            when (tab) {
                "dashboard" -> DashboardScreen(
                    stats = stats,
                    recentPayments = payments,
                    onPreloadClick = { viewModel.preloadDemoData() },
                    onNavigateToLoans = { currentTab = "loans" }
                )
                "clients" -> ClientsScreen(
                    clients = clients,
                    loans = loans,
                    onAddClient = { name, phone, email, notes ->
                        viewModel.addClient(name, phone, email, notes)
                    },
                    onUpdateClient = { client ->
                        viewModel.updateClient(client)
                    },
                    onDeleteClient = { client ->
                        viewModel.deleteClient(client)
                    },
                    onExportCsvClick = { showExportCsvDialog = true }
                )
                "loans" -> LoansScreen(
                    loans = loans,
                    clients = clients,
                    loanSummaries = loanSummaries,
                    onAddLoan = { clientId, amount, interestRate, startDate, notificationDaysBefore, notes ->
                        viewModel.addLoan(clientId, amount, interestRate, notes, startDate, notificationDaysBefore)
                    },
                    onUpdateLoan = { loanId, amount, interestRate, nextPaymentDate, notificationDaysBefore, notes ->
                        viewModel.updateLoanInfo(loanId, amount, interestRate, nextPaymentDate, notificationDaysBefore, notes)
                    },
                    onRecordPayment = { loanId, amount, type, notes, onSaved ->
                        viewModel.recordPayment(loanId, amount, type, notes, onSaved)
                    },
                    onDeleteLoan = { loanId ->
                        viewModel.deleteLoan(loanId)
                    },
                    onDeletePayment = { payment ->
                        viewModel.deletePayment(payment)
                    },
                    getPaymentsForLoan = { loanId ->
                        viewModel.getPaymentsForLoanFlow(loanId)
                    },
                    onExportCsvClick = { showExportCsvDialog = true }
                )
                "settings" -> SettingsScreen(
                    viewModel = viewModel,
                    prefsHelper = prefsHelper,
                    onResetDatabase = onResetDatabase,
                    onExportAccountingCsvClick = { showExportCsvDialog = true }
                )
            }
        }
    }

    if (showExportCsvDialog) {
        ExportAccountingCsvDialog(
            clients = clients,
            loans = loans,
            payments = payments,
            prefsHelper = prefsHelper,
            onDismiss = { showExportCsvDialog = false },
            onExportFeedback = { isError, message ->
                exportFeedback = isError to message
            }
        )
    }

    exportFeedback?.let { (isError, message) ->
        AlertDialog(
            onDismissRequest = { exportFeedback = null },
            icon = {
                Icon(
                    imageVector = if (isError) Icons.Default.Error else Icons.Default.CheckCircle,
                    contentDescription = if (isError) "Error" else "Éxito",
                    tint = if (isError) MaterialTheme.colorScheme.error else EmeraldGreen
                )
            },
            title = { Text(if (isError) "Error al Exportar" else "Exportación Exitosa") },
            text = { Text(message) },
            confirmButton = {
                Button(onClick = { exportFeedback = null }) {
                    Text("Aceptar")
                }
            }
        )
    }
}
