package com.example.ui.screens

import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.Client
import com.example.data.model.Loan
import com.example.data.model.LoanWithClient
import com.example.data.model.Payment
import com.example.ui.theme.EmeraldGreen
import com.example.ui.theme.TealAccent
import com.example.data.util.PdfReportGenerator
import com.example.ui.viewmodel.LoanFinancialSummary
import com.example.ui.viewmodel.LoanViewModel
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import kotlinx.coroutines.flow.first
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.*

private data class RecentPaymentReceipt(
    val loan: LoanWithClient,
    val payment: Payment,
    val remainingPrincipal: Double
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoansScreen(
    loans: List<LoanWithClient>,
    clients: List<Client>,
    loanSummaries: Map<Int, LoanFinancialSummary> = emptyMap(),
    onAddLoan: (clientId: Int, amount: Double, interestRate: Double, startDate: Long, notificationDaysBefore: Int, notes: String) -> Unit,
    onUpdateLoan: (loanId: Int, amount: Double, interestRate: Double, nextPaymentDate: Long, notificationDaysBefore: Int, notes: String) -> Unit,
    onRecordPayment: (loanId: Int, amount: Double, type: String, notes: String, onSaved: (Payment, Double) -> Unit) -> Unit,
    onDeleteLoan: (loanId: Int) -> Unit,
    onDeletePayment: (Payment) -> Unit,
    getPaymentsForLoan: (Int) -> kotlinx.coroutines.flow.Flow<List<Payment>>,
    onExportCsvClick: () -> Unit = {}
) {
    val context = LocalContext.current
    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Activos, 1 = Pagados
    var isAddLoanOpen by remember { mutableStateOf(false) }
    var selectedLoanForPayment by remember { mutableStateOf<LoanWithClient?>(null) }
    var selectedLoanForHistory by remember { mutableStateOf<LoanWithClient?>(null) }
    var selectedLoanForEdit by remember { mutableStateOf<LoanWithClient?>(null) }
    var loanToDeleteId by remember { mutableStateOf<Int?>(null) }
    var expandedLoanId by remember { mutableStateOf<Int?>(null) }

    val activeLoans = remember(loans) { loans.filter { it.status == "ACTIVE" } }
    val paidLoans = remember(loans) { loans.filter { it.status == "PAID" } }
    val currentDisplayLoans = if (selectedTab == 0) activeLoans else paidLoans

    val formatMoney = remember {
        NumberFormat.getCurrencyInstance(Locale("es", "CO")).apply {
            maximumFractionDigits = 0
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize()
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(innerPadding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Screen Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Préstamos",
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    )
                    Text(
                        text = "Monitorea capital, vencimientos e intereses",
                        style = MaterialTheme.typography.bodyMedium.copy(
                            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f)
                        )
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onExportCsvClick,
                        colors = IconButtonDefaults.iconButtonColors(
                            containerColor = EmeraldGreen.copy(alpha = 0.14f),
                            contentColor = EmeraldGreen
                        ),
                        modifier = Modifier
                            .size(40.dp)
                            .testTag("loans_export_csv_button")
                    ) {
                        Icon(
                            Icons.Default.FileDownload,
                            contentDescription = "Exportar historial a CSV",
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    if (clients.isNotEmpty()) {
                        IconButton(
                            onClick = { isAddLoanOpen = true },
                            colors = IconButtonDefaults.iconButtonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(Icons.Default.AddCard, contentDescription = "Nuevo Préstamo", modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }

            // Tabs layout
            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = Color.Transparent,
                divider = { Divider(color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.08f)) }
            ) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("Activos (${activeLoans.size})", fontWeight = FontWeight.Bold) }
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("Pagados (${paidLoans.size})", fontWeight = FontWeight.Bold) }
                )
            }

            // Loans Ledger List
            if (currentDisplayLoans.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.ReceiptLong,
                            contentDescription = "Sin préstamos",
                            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.4f),
                            modifier = Modifier.size(64.dp)
                        )
                        Text(
                            text = if (selectedTab == 0) "No hay préstamos activos" else "No hay préstamos saldados",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                        Text(
                            text = if (clients.isEmpty()) "Primero registra un cliente en la pestaña de Clientes"
                                   else if (selectedTab == 0) "Presiona + para crear el primer préstamo"
                                   else "Los préstamos totalmente cobrados aparecerán aquí",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
                            modifier = Modifier.padding(horizontal = 24.dp),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(currentDisplayLoans, key = { it.loanId }) { loan ->
                        // Gather history of payments inside this block
                        var paymentsList by remember(loan.loanId) { mutableStateOf<List<Payment>>(emptyList()) }
                        LaunchedEffect(loan.loanId) {
                            getPaymentsForLoan(loan.loanId).collect { paymentsList = it }
                        }

                        LoanItemCard(
                            loan = loan,
                            payments = paymentsList,
                            summary = loanSummaries[loan.loanId],
                            isExpanded = expandedLoanId == loan.loanId,
                            formatMoney = formatMoney,
                            onExpandClick = {
                                expandedLoanId = if (expandedLoanId == loan.loanId) null else loan.loanId
                            },
                            onRecordPaymentClick = { selectedLoanForPayment = loan },
                            onHistoryClick = { selectedLoanForHistory = loan },
                            onEditClick = { selectedLoanForEdit = loan },
                            onSharePdfClick = {
                                PdfReportGenerator.generateAndShareInvoicePdf(
                                    context = context,
                                    loan = loan,
                                    payments = paymentsList,
                                    formatMoney = formatMoney
                                )
                            },
                            onDeleteClick = { loanToDeleteId = loan.loanId }
                        )
                    }
                }
            }
        }
    }

    // --- MODAL DIALOGS ---

    // 1. Create Loan Dialog
    if (isAddLoanOpen && clients.isNotEmpty()) {
        AddLoanDialog(
            clients = clients,
            onDismiss = { isAddLoanOpen = false },
            onSave = { clientId, amount, interestRate, startDate, notificationDaysBefore, notes ->
                onAddLoan(clientId, amount, interestRate, startDate, notificationDaysBefore, notes)
                isAddLoanOpen = false
            }
        )
    }

    // 2. Record Payment Dialog (Interest or Principal)
    var recentPaymentReceipt by remember { mutableStateOf<RecentPaymentReceipt?>(null) }

    selectedLoanForPayment?.let { loan ->
        var paymentsList by remember { mutableStateOf<List<Payment>>(emptyList()) }
        LaunchedEffect(loan.loanId) {
            getPaymentsForLoan(loan.loanId).collect { paymentsList = it }
        }

        RecordPaymentDialog(
            loan = loan,
            payments = paymentsList,
            summary = loanSummaries[loan.loanId],
            formatMoney = formatMoney,
            onDismiss = { selectedLoanForPayment = null },
            onSave = { amount, type, notes ->
                onRecordPayment(loan.loanId, amount, type, notes) { savedPayment, remaining ->
                    recentPaymentReceipt = RecentPaymentReceipt(
                        loan = loan,
                        payment = savedPayment,
                        remainingPrincipal = remaining
                    )
                }
                selectedLoanForPayment = null
            }
        )
    }

    // 2b. Post Payment Receipt Prompt Dialog
    recentPaymentReceipt?.let { receipt ->
        val latestLoan = loans.firstOrNull { it.loanId == receipt.loan.loanId } ?: receipt.loan
        val isPaidOff = receipt.remainingPrincipal <= 0.0
        val conceptText = when {
            receipt.payment.type == "INTEREST" -> "Cobro de interés mensual"
            isPaidOff -> "Cancelación total del préstamo"
            else -> "Abono a capital"
        }

        AlertDialog(
            onDismissRequest = { recentPaymentReceipt = null },
            icon = {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = "Éxito",
                    tint = EmeraldGreen,
                    modifier = Modifier.size(36.dp)
                )
            },
            title = {
                Text(
                    text = if (isPaidOff) "¡Préstamo Saldado!" else "¡Cobro Registrado!",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "El recaudo de ${latestLoan.clientName} fue guardado exitosamente.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Monto: ${formatMoney.format(receipt.payment.amount)}",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold)
                            )
                            Text(
                                text = "Concepto: $conceptText",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text(
                                text = if (isPaidOff) "Saldo restante: ${formatMoney.format(0.0)} (Saldado)" else "Saldo restante: ${formatMoney.format(receipt.remainingPrincipal)}",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isPaidOff) EmeraldGreen else MaterialTheme.colorScheme.primary
                                )
                            )
                            if (receipt.payment.type == "PRINCIPAL" && !isPaidOff) {
                                val updatedMonthlyInterest = receipt.remainingPrincipal * (latestLoan.interestRate / 100.0)
                                Text(
                                    text = "Nuevo interés mensual: ${formatMoney.format(updatedMonthlyInterest)} (${latestLoan.interestRate}%)",
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f)
                                    )
                                )
                            }
                        }
                    }
                    Text(
                        text = "¿Deseas generar y enviar el comprobante de pago en PDF?",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        PdfReportGenerator.generateAndSharePaymentReceiptPdf(
                            context = context,
                            loan = latestLoan,
                            payment = receipt.payment,
                            remainingPrincipal = receipt.remainingPrincipal,
                            formatMoney = formatMoney
                        )
                        recentPaymentReceipt = null
                    },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.testTag("share_payment_receipt_button")
                ) {
                    Icon(Icons.Default.ReceiptLong, contentDescription = "Comprobante PDF", modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Comprobante PDF")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { recentPaymentReceipt = null },
                    modifier = Modifier.testTag("close_receipt_prompt_button")
                ) {
                    Text("Cerrar")
                }
            }
        )
    }

    // 3. Payment History Ledger Detail Modal
    selectedLoanForHistory?.let { loan ->
        var paymentsList by remember { mutableStateOf<List<Payment>>(emptyList()) }
        LaunchedEffect(loan.loanId) {
            getPaymentsForLoan(loan.loanId).collect { paymentsList = it }
        }

        PaymentHistoryDialog(
            loan = loan,
            payments = paymentsList,
            formatMoney = formatMoney,
            onDismiss = { selectedLoanForHistory = null },
            onDeletePayment = onDeletePayment
        )
    }

    // 4. Edit Loan Dialog
    selectedLoanForEdit?.let { loan ->
        EditLoanDialog(
            loan = loan,
            onDismiss = { selectedLoanForEdit = null },
            onSave = { amount, interestRate, nextPaymentDate, notificationDaysBefore, notes ->
                onUpdateLoan(loan.loanId, amount, interestRate, nextPaymentDate, notificationDaysBefore, notes)
                selectedLoanForEdit = null
            }
        )
    }

    // 4. Delete Loan Dialog
    loanToDeleteId?.let { id ->
        AlertDialog(
            onDismissRequest = { loanToDeleteId = null },
            icon = { Icon(Icons.Default.DeleteForever, contentDescription = "Borrar", tint = MaterialTheme.colorScheme.error) },
            title = { Text("¿Eliminar Préstamo?") },
            text = { Text("Esta acción eliminará el préstamo y todos sus registros de pagos de forma permanente. ¿Deseas continuar?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteLoan(id)
                        loanToDeleteId = null
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Eliminar")
                }
            },
            dismissButton = {
                TextButton(onClick = { loanToDeleteId = null }) {
                    Text("Cancelar")
                }
            }
        )
    }
}

@Composable
fun LoanItemCard(
    loan: LoanWithClient,
    payments: List<Payment>,
    isExpanded: Boolean,
    formatMoney: NumberFormat,
    onExpandClick: () -> Unit,
    onRecordPaymentClick: () -> Unit,
    onHistoryClick: () -> Unit,
    onEditClick: () -> Unit,
    onSharePdfClick: () -> Unit,
    onDeleteClick: () -> Unit,
    summary: LoanFinancialSummary? = null
) {
    val dateFormat = remember { SimpleDateFormat("dd MMM, yyyy", Locale("es", "CO")) }

    val resolvedSummary = remember(loan, payments, summary) {
        summary ?: LoanViewModel.computeLoanFinancialSummary(loan, payments)
    }
    val totalPrincipalPaid = resolvedSummary.totalPrincipalPaid
    val totalInterestPaid = resolvedSummary.totalInterestPaid
    val remainingPrincipal = resolvedSummary.remainingPrincipal
    val monthlyInterestDue = resolvedSummary.monthlyInterestAmount

    val isOverdue = remember(loan.nextPaymentDate) {
        loan.status == "ACTIVE" && System.currentTimeMillis() > loan.nextPaymentDate
    }

    val isNotificationActive = remember(loan.nextPaymentDate, loan.notificationDaysBefore) {
        if (loan.status != "ACTIVE") return@remember false
        val today = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val diffTime = loan.nextPaymentDate - today
        val diffDays = (diffTime / (1000 * 60 * 60 * 24)).toInt()
        diffDays in 0..loan.notificationDaysBefore
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onExpandClick() },
        colors = CardDefaults.cardColors(
            containerColor = if (isExpanded) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f) else MaterialTheme.colorScheme.surface
        ),
        shape = RoundedCornerShape(16.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.5.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            // Header: Client Name & Loan Balance Status
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = loan.clientName,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Fec. Inicio: ${dateFormat.format(loan.startDate)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                    )
                }
                
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = formatMoney.format(remainingPrincipal),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                color = if (loan.status == "ACTIVE") MaterialTheme.colorScheme.primary else EmeraldGreen
                            )
                        )
                        Text(
                            text = if (loan.status == "ACTIVE") "Capital Pendiente" else "Saldado",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (loan.status == "ACTIVE") MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f) else EmeraldGreen
                        )
                    }

                    Icon(
                        imageVector = if (isExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        contentDescription = "Expandible",
                        tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                        modifier = Modifier.size(24.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Progress Bar (Total principal amortized)
            val amortizationProgress = if (loan.amount > 0) (totalPrincipalPaid / loan.amount).toFloat() else 0f
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                LinearProgressIndicator(
                    progress = amortizationProgress.coerceIn(0f, 1f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp)),
                    color = if (loan.status == "ACTIVE") MaterialTheme.colorScheme.primary else EmeraldGreen,
                    trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Amortizado: ${String.format("%.0f%%", amortizationProgress * 100)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                    )
                    Text(
                        text = "Orig: ${formatMoney.format(loan.amount)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Two core details: interest rate & next interest payment date
            Row(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Tasa de Interés",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                    )
                    Text(
                        text = "${loan.interestRate}% mensual (${formatMoney.format(monthlyInterestDue)}/mes)",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
                    )
                }

                if (loan.status == "ACTIVE") {
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.End
                    ) {
                        Text(
                            text = "Próximo Pago",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isOverdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (isOverdue) {
                                Icon(
                                    imageVector = Icons.Default.EventBusy,
                                    contentDescription = "Vencido",
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(14.dp)
                                )
                            } else if (isNotificationActive) {
                                Icon(
                                    imageVector = Icons.Default.NotificationsActive,
                                    contentDescription = "Alerta de Cobro",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                            Text(
                                text = dateFormat.format(loan.nextPaymentDate),
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    color = if (isOverdue) {
                                        MaterialTheme.colorScheme.error
                                    } else if (isNotificationActive) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    }
                                )
                            )
                        }
                    }
                }
            }

            // Expanded Ledger Details & Management Controls
            AnimatedVisibility(
                visible = isExpanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp)
                ) {
                    Divider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                    Spacer(modifier = Modifier.height(12.dp))


                    // Financial metrics card
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Intereses Recaudados:",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                                )
                                Text(
                                    text = formatMoney.format(totalInterestPaid),
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold, color = TealAccent)
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Abonos a Capital:",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                                )
                                Text(
                                    text = formatMoney.format(totalPrincipalPaid),
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold, color = EmeraldGreen)
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Alerta de Cobro Anticipada:",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                                )
                                Text(
                                    text = if (loan.notificationDaysBefore == 0) "El mismo día del pago" else "${loan.notificationDaysBefore} días antes",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Row 1: Primary Transaction Buttons (Historial & Registrar Cobro)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onHistoryClick,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.History, contentDescription = "Historial", modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Historial", style = MaterialTheme.typography.labelLarge)
                        }

                        if (loan.status == "ACTIVE") {
                            Button(
                                onClick = onRecordPaymentClick,
                                modifier = Modifier.weight(1.2f),
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                            ) {
                                Icon(Icons.Default.AddCard, contentDescription = "Cobro", modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Cobro", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // Row 2: Management Tools (Editar and Factura PDF on Left, Eliminar on Right)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = onEditClick,
                                colors = IconButtonDefaults.iconButtonColors(containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
                            ) {
                                Icon(Icons.Default.Edit, contentDescription = "Editar", tint = MaterialTheme.colorScheme.primary)
                            }

                            IconButton(
                                onClick = onSharePdfClick,
                                colors = IconButtonDefaults.iconButtonColors(containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
                            ) {
                                Icon(Icons.Default.PictureAsPdf, contentDescription = "Factura PDF", tint = MaterialTheme.colorScheme.primary)
                            }
                        }

                        IconButton(
                            onClick = onDeleteClick,
                            colors = IconButtonDefaults.iconButtonColors(containerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.12f))
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = "Eliminar", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AddLoanDialog(
    clients: List<Client>,
    onDismiss: () -> Unit,
    onSave: (clientId: Int, amount: Double, interestRate: Double, startDate: Long, notificationDaysBefore: Int, notes: String) -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val simpleDateFormat = remember { SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()) }
    
    var selectedClient by remember { mutableStateOf<Client?>(null) }
    var amountStr by remember { mutableStateOf("") }
    var interestRateStr by remember { mutableStateOf("5.0") } // Default 5%
    var startDate by remember { mutableStateOf(System.currentTimeMillis()) }
    var notes by remember { mutableStateOf("") }
    var isDropdownExpanded by remember { mutableStateOf(false) }

    var isNotificationDropdownExpanded by remember { mutableStateOf(false) }
    val notificationOptions = listOf(
        0 to "El mismo día del vencimiento",
        1 to "1 día antes",
        3 to "3 días antes (Recomendado)",
        5 to "5 días antes",
        7 to "7 días antes",
        15 to "15 días antes"
    )
    var selectedNotificationDays by remember { mutableStateOf(3) }
    val selectedLabel = notificationOptions.firstOrNull { it.first == selectedNotificationDays }?.second ?: "3 días antes"

    var amountError by remember { mutableStateOf(false) }
    var interestError by remember { mutableStateOf(false) }
    var clientError by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Registrar Nuevo Préstamo", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                // Client Selector (Custom Dropdown)
                Box(modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { isDropdownExpanded = !isDropdownExpanded },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.onSurface
                        )
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = selectedClient?.name ?: "Seleccionar Cliente *",
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (selectedClient == null) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f) else MaterialTheme.colorScheme.onSurface
                            )
                            Icon(
                                imageVector = if (isDropdownExpanded) Icons.Default.ArrowDropUp else Icons.Default.ArrowDropDown,
                                contentDescription = "Desplegar"
                            )
                        }
                    }

                    DropdownMenu(
                        expanded = isDropdownExpanded,
                        onDismissRequest = { isDropdownExpanded = false },
                        modifier = Modifier.fillMaxWidth(0.75f)
                    ) {
                        clients.forEach { client ->
                            DropdownMenuItem(
                                text = { Text(client.name) },
                                onClick = {
                                    selectedClient = client
                                    isDropdownExpanded = false
                                    clientError = false
                                }
                            )
                        }
                    }
                }
                
                if (clientError) {
                    Text("Por favor selecciona un cliente.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }

                // Loan Principal Amount
                OutlinedTextField(
                    value = amountStr,
                    onValueChange = {
                        amountStr = it
                        amountError = false
                    },
                    label = { Text("Monto Principal ($) *") },
                    isError = amountError,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp)
                )

                // Interest Rate
                OutlinedTextField(
                    value = interestRateStr,
                    onValueChange = {
                        interestRateStr = it
                        interestError = false
                    },
                    label = { Text("Tasa de Interés Mensual (%) *") },
                    isError = interestError,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp)
                )

                // Fecha de Inicio Row (DatePickerDialog trigger)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Fecha de Inicio *", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f))
                            .clickable {
                                val calendar = Calendar.getInstance()
                                calendar.timeInMillis = startDate
                                android.app.DatePickerDialog(
                                    context,
                                    { _, year, month, dayOfMonth ->
                                        val selectedCal = Calendar.getInstance()
                                        selectedCal.set(Calendar.YEAR, year)
                                        selectedCal.set(Calendar.MONTH, month)
                                        selectedCal.set(Calendar.DAY_OF_MONTH, dayOfMonth)
                                        startDate = selectedCal.timeInMillis
                                    },
                                    calendar.get(Calendar.YEAR),
                                    calendar.get(Calendar.MONTH),
                                    calendar.get(Calendar.DAY_OF_MONTH)
                                ).show()
                            }
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(simpleDateFormat.format(startDate), style = MaterialTheme.typography.bodyLarge)
                        Icon(Icons.Default.CalendarToday, contentDescription = "Elegir Fecha", modifier = Modifier.size(20.dp))
                    }
                }

                // Alertas de Cobro (Notification days dropdown)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Notificaciones de Cobro (Anticipación) *", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                    Box(modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { isNotificationDropdownExpanded = !isNotificationDropdownExpanded },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = MaterialTheme.colorScheme.onSurface
                            )
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(selectedLabel, style = MaterialTheme.typography.bodyMedium)
                                Icon(
                                    imageVector = if (isNotificationDropdownExpanded) Icons.Default.ArrowDropUp else Icons.Default.ArrowDropDown,
                                    contentDescription = "Desplegar alerta"
                                )
                            }
                        }

                        DropdownMenu(
                            expanded = isNotificationDropdownExpanded,
                            onDismissRequest = { isNotificationDropdownExpanded = false },
                            modifier = Modifier.fillMaxWidth(0.8f)
                        ) {
                            notificationOptions.forEach { (days, label) ->
                                DropdownMenuItem(
                                    text = { Text(label) },
                                    onClick = {
                                        selectedNotificationDays = days
                                        isNotificationDropdownExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }

                // Notes
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Propósito / Observaciones") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp)
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val amount = amountStr.toDoubleOrNull()
                    val rate = interestRateStr.toDoubleOrNull()
                    
                    if (selectedClient == null) clientError = true
                    if (amount == null || amount <= 0.0) amountError = true
                    if (rate == null || rate < 0.0) interestError = true

                    if (selectedClient != null && amount != null && amount > 0.0 && rate != null && rate >= 0.0) {
                        onSave(selectedClient!!.id, amount, rate, startDate, selectedNotificationDays, notes.trim())
                    }
                }
            ) {
                Text("Registrar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar")
            }
        }
    )
}

@Composable
fun RecordPaymentDialog(
    loan: LoanWithClient,
    payments: List<Payment>,
    formatMoney: NumberFormat,
    onDismiss: () -> Unit,
    onSave: (amount: Double, type: String, notes: String) -> Unit,
    summary: LoanFinancialSummary? = null
) {
    var selectedType by remember { mutableStateOf("INTEREST") } // "INTEREST" or "PRINCIPAL"
    var amountStr by remember { mutableStateOf("") }
    var hasUserEditedAmount by remember { mutableStateOf(false) }
    var notes by remember { mutableStateOf("") }
    var amountError by remember { mutableStateOf(false) }

    val resolvedSummary = remember(loan, payments, summary) {
        summary ?: LoanViewModel.computeLoanFinancialSummary(loan, payments)
    }
    val remainingPrincipal = resolvedSummary.remainingPrincipal
    val monthlyInterestAmount = resolvedSummary.monthlyInterestAmount

    // Keep interest amount synchronized with latest remaining principal unless manually edited
    LaunchedEffect(selectedType, monthlyInterestAmount) {
        if (!hasUserEditedAmount) {
            amountStr = if (selectedType == "INTEREST") {
                kotlin.math.round(monthlyInterestAmount).toLong().toString()
            } else {
                ""
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Registrar Recaudo", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                // Segmented Toggle for payment type
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f))
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Button(
                        onClick = {
                            selectedType = "INTEREST"
                            hasUserEditedAmount = false
                            amountError = false
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (selectedType == "INTEREST") MaterialTheme.colorScheme.primary else Color.Transparent,
                            contentColor = if (selectedType == "INTEREST") MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
                        ),
                        shape = RoundedCornerShape(6.dp),
                        contentPadding = PaddingValues(8.dp)
                    ) {
                        Text("Cobrar Interés", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }

                    Button(
                        onClick = {
                            selectedType = "PRINCIPAL"
                            hasUserEditedAmount = false
                            amountError = false
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (selectedType == "PRINCIPAL") EmeraldGreen else Color.Transparent,
                            contentColor = if (selectedType == "PRINCIPAL") Color.White else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
                        ),
                        shape = RoundedCornerShape(6.dp),
                        contentPadding = PaddingValues(8.dp)
                    ) {
                        Text("Abono Capital", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                }

                // Reference guidelines text
                if (selectedType == "INTEREST") {
                    Text(
                        text = "Esta acción cobrará el interés mensual de ${formatMoney.format(monthlyInterestAmount)} (${loan.interestRate}% sobre saldo de ${formatMoney.format(remainingPrincipal)}) y avanzará la próxima fecha de cobro 1 mes.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                    )
                } else {
                    Text(
                        text = "Amortización directa al saldo principal. Saldo actual: ${formatMoney.format(remainingPrincipal)}. Si el abono liquida la deuda por completo, el préstamo se archivará como Saldado.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                    )
                }

                // Amount text input
                OutlinedTextField(
                    value = amountStr,
                    onValueChange = {
                        amountStr = it
                        hasUserEditedAmount = true
                        amountError = false
                    },
                    label = { Text("Monto Recaudado ($) *") },
                    isError = amountError,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp)
                )

                // Notes
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Comentarios / Recibo") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp)
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val amount = amountStr.toDoubleOrNull()
                    if (amount == null || amount <= 0.0 || (selectedType == "PRINCIPAL" && amount > remainingPrincipal)) {
                        amountError = true
                    } else {
                        onSave(amount, selectedType, notes.trim())
                    }
                }
            ) {
                Text("Confirmar Pago")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar")
            }
        }
    )
}

@Composable
fun PaymentHistoryDialog(
    loan: LoanWithClient,
    payments: List<Payment>,
    formatMoney: NumberFormat,
    onDismiss: () -> Unit,
    onDeletePayment: (Payment) -> Unit
) {
    val context = LocalContext.current
    val dateFormat = remember { SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale("es", "CO")) }
    var paymentToDelete by remember { mutableStateOf<Payment?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text("Historial de Transacciones", fontWeight = FontWeight.Bold)
                Text(
                    text = "Préstamo a ${loan.clientName}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                )
            }
        },
        text = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 300.dp)
            ) {
                if (payments.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No hay cobros registrados en esta cuenta.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                        )
                    }
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(payments) { payment ->
                            val isInterest = payment.type == "INTEREST"
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.03f))
                                    .padding(10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (isInterest) "Cobro de Interés" else "Abono a Capital",
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                        color = if (isInterest) TealAccent else EmeraldGreen
                                    )
                                    Text(
                                        text = dateFormat.format(payment.date),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                                    )
                                    if (payment.notes.isNotEmpty()) {
                                        Text(
                                            text = "\"${payment.notes}\"",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                                            fontStyle = androidx.compose.ui.text.font.FontStyle.Italic
                                        )
                                    }
                                }
                                
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = formatMoney.format(payment.amount),
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                        modifier = Modifier.padding(end = 4.dp)
                                    )

                                    IconButton(
                                        onClick = {
                                            val remaining = PdfReportGenerator.calculateRemainingPrincipalAfterPayment(
                                                loanAmount = loan.amount,
                                                allPayments = payments,
                                                targetPayment = payment
                                            )
                                            PdfReportGenerator.generateAndSharePaymentReceiptPdf(
                                                context = context,
                                                loan = loan,
                                                payment = payment,
                                                remainingPrincipal = remaining,
                                                formatMoney = formatMoney
                                            )
                                        },
                                        modifier = Modifier
                                            .size(36.dp)
                                            .testTag("payment_receipt_button_${payment.id}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.ReceiptLong,
                                            contentDescription = "Generar comprobante PDF",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }

                                    IconButton(
                                        onClick = { paymentToDelete = payment },
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Delete,
                                            contentDescription = "Eliminar cobro",
                                            tint = MaterialTheme.colorScheme.error.copy(alpha = 0.8f),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        PdfReportGenerator.generateAndShareInvoicePdf(
                            context = context,
                            loan = loan,
                            payments = payments,
                            formatMoney = formatMoney
                        )
                    },
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Icon(Icons.Default.PictureAsPdf, contentDescription = "PDF", modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Factura PDF")
                }

                Button(onClick = onDismiss) {
                    Text("Cerrar")
                }
            }
        }
    )

    // Inner Confirmation dialog
    paymentToDelete?.let { payment ->
        AlertDialog(
            onDismissRequest = { paymentToDelete = null },
            title = { Text("¿Eliminar Transacción?", fontWeight = FontWeight.Bold) },
            text = {
                Text("¿Estás seguro de que deseas eliminar este cobro de ${formatMoney.format(payment.amount)}? Esto revertirá los cálculos correspondientes en la deuda de manera automática.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeletePayment(payment)
                        paymentToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Eliminar")
                }
            },
            dismissButton = {
                TextButton(onClick = { paymentToDelete = null }) {
                    Text("Cancelar")
                }
            }
        )
    }
}

@Composable
fun EditLoanDialog(
    loan: LoanWithClient,
    onDismiss: () -> Unit,
    onSave: (amount: Double, interestRate: Double, nextPaymentDate: Long, notificationDaysBefore: Int, notes: String) -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val simpleDateFormat = remember { SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()) }

    var amountStr by remember { mutableStateOf(loan.amount.toInt().toString()) }
    var interestRateStr by remember { mutableStateOf(loan.interestRate.toString()) }
    var nextPaymentDate by remember { mutableLongStateOf(loan.nextPaymentDate) }
    var selectedNotificationDays by remember { mutableIntStateOf(loan.notificationDaysBefore) }
    var notes by remember { mutableStateOf(loan.notes) }

    var isNotificationDropdownExpanded by remember { mutableStateOf(false) }
    val notificationOptions = listOf(
        0 to "El mismo día del vencimiento",
        1 to "1 día antes",
        3 to "3 días antes (Recomendado)",
        5 to "5 días antes",
        7 to "7 días antes",
        15 to "15 días antes"
    )
    val selectedLabel = notificationOptions.firstOrNull { it.first == selectedNotificationDays }?.second ?: "${selectedNotificationDays} días antes"

    var amountError by remember { mutableStateOf(false) }
    var interestError by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.Edit, contentDescription = "Editar", tint = MaterialTheme.colorScheme.primary)
                Text("Editar Préstamo (${loan.clientName})", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Monto original
                OutlinedTextField(
                    value = amountStr,
                    onValueChange = {
                        amountStr = it
                        amountError = false
                    },
                    label = { Text("Monto del Préstamo ($) *") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    isError = amountError,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp)
                )

                // Tasa de interés
                OutlinedTextField(
                    value = interestRateStr,
                    onValueChange = {
                        interestRateStr = it
                        interestError = false
                    },
                    label = { Text("Tasa de Interés Mensual (%) *") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    isError = interestError,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp)
                )

                // Próxima Fecha de Pago
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Próxima Fecha de Pago *", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f))
                            .clickable {
                                val calendar = Calendar.getInstance()
                                calendar.timeInMillis = nextPaymentDate
                                android.app.DatePickerDialog(
                                    context,
                                    { _, year, month, dayOfMonth ->
                                        val selectedCal = Calendar.getInstance()
                                        selectedCal.set(Calendar.YEAR, year)
                                        selectedCal.set(Calendar.MONTH, month)
                                        selectedCal.set(Calendar.DAY_OF_MONTH, dayOfMonth)
                                        nextPaymentDate = selectedCal.timeInMillis
                                    },
                                    calendar.get(Calendar.YEAR),
                                    calendar.get(Calendar.MONTH),
                                    calendar.get(Calendar.DAY_OF_MONTH)
                                ).show()
                            }
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(simpleDateFormat.format(Date(nextPaymentDate)), style = MaterialTheme.typography.bodyLarge)
                        Icon(Icons.Default.CalendarToday, contentDescription = "Elegir Fecha", modifier = Modifier.size(20.dp))
                    }
                }

                // Notificaciones de Cobro
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Notificación de Cobro (Anticipación) *", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                    Box(modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { isNotificationDropdownExpanded = !isNotificationDropdownExpanded },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(selectedLabel, style = MaterialTheme.typography.bodyMedium)
                                Icon(
                                    imageVector = if (isNotificationDropdownExpanded) Icons.Default.ArrowDropUp else Icons.Default.ArrowDropDown,
                                    contentDescription = "Desplegar alerta"
                                )
                            }
                        }

                        DropdownMenu(
                            expanded = isNotificationDropdownExpanded,
                            onDismissRequest = { isNotificationDropdownExpanded = false },
                            modifier = Modifier.fillMaxWidth(0.8f)
                        ) {
                            notificationOptions.forEach { (days, label) ->
                                DropdownMenuItem(
                                    text = { Text(label) },
                                    onClick = {
                                        selectedNotificationDays = days
                                        isNotificationDropdownExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }

                // Notas
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notas / Observaciones") },
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 3,
                    shape = RoundedCornerShape(8.dp)
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val amount = amountStr.toDoubleOrNull()
                    val rate = interestRateStr.toDoubleOrNull()
                    if (amount == null || amount <= 0.0) amountError = true
                    if (rate == null || rate < 0.0) interestError = true

                    if (amount != null && amount > 0.0 && rate != null && rate >= 0.0) {
                        onSave(amount, rate, nextPaymentDate, selectedNotificationDays, notes.trim())
                    }
                }
            ) {
                Text("Guardar Cambios")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar")
            }
        }
    )
}
