package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.model.Client
import com.example.data.model.Loan
import com.example.data.model.LoanWithClient
import com.example.data.model.Payment
import com.example.data.repository.LoanRepository
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.util.Calendar

data class FinancialStats(
    val totalLent: Double = 0.0,
    val activeCapital: Double = 0.0,
    val activeLentOutstanding: Double = 0.0,
    val recoveredCapital: Double = 0.0,
    val collectedInterests: Double = 0.0,
    val projectedMonthlyRevenue: Double = 0.0,
    val yieldPercentage: Double = 0.0,
    val activeLoansCount: Int = 0,
    val overdueClientsCount: Int = 0,
    val overdueLoansCount: Int = 0,
    val clientsCount: Int = 0,
    val monthlyEarnings: Map<String, Double> = emptyMap() // e.g. "Ene" to 120.0
)

data class LoanFinancialSummary(
    val loanId: Int,
    val originalAmount: Double,
    val interestRate: Double,
    val totalPrincipalPaid: Double,
    val totalInterestPaid: Double,
    val remainingPrincipal: Double,
    val monthlyInterestAmount: Double,
    val isPaidOff: Boolean
)

data class PrincipalAdjustmentResult(
    val loanId: Int,
    val payment: Payment,
    val remainingPrincipal: Double,
    val adjustedMonthlyInterest: Double,
    val isPaidOff: Boolean
)

class LoanViewModel(private val repository: LoanRepository) : ViewModel() {

    companion object {
        fun calculateRemainingPrincipal(originalAmount: Double, payments: List<Payment>): Double {
            val totalPrincipalPaid = payments
                .filter { it.type == "PRINCIPAL" }
                .sumOf { it.amount }
            return (originalAmount - totalPrincipalPaid).coerceAtLeast(0.0)
        }

        fun calculateMonthlyInterest(remainingPrincipal: Double, interestRate: Double): Double {
            if (remainingPrincipal <= 0.0 || interestRate <= 0.0) return 0.0
            return remainingPrincipal * (interestRate / 100.0)
        }

        fun computeLoanFinancialSummary(
            loan: LoanWithClient,
            loanPayments: List<Payment>
        ): LoanFinancialSummary {
            val totalPrincipalPaid = loanPayments.filter { it.type == "PRINCIPAL" }.sumOf { it.amount }
            val totalInterestPaid = loanPayments.filter { it.type == "INTEREST" }.sumOf { it.amount }
            val remainingPrincipal = (loan.amount - totalPrincipalPaid).coerceAtLeast(0.0)
            val isPaidOff = loan.status == "PAID" || remainingPrincipal <= 0.0
            val monthlyInterestAmount = if (isPaidOff) {
                0.0
            } else {
                calculateMonthlyInterest(remainingPrincipal, loan.interestRate)
            }
            return LoanFinancialSummary(
                loanId = loan.loanId,
                originalAmount = loan.amount,
                interestRate = loan.interestRate,
                totalPrincipalPaid = totalPrincipalPaid,
                totalInterestPaid = totalInterestPaid,
                remainingPrincipal = remainingPrincipal,
                monthlyInterestAmount = monthlyInterestAmount,
                isPaidOff = isPaidOff
            )
        }

        fun computeFinancialStats(
            clients: List<Client>,
            loans: List<LoanWithClient>,
            payments: List<Payment>,
            nowMillis: Long = System.currentTimeMillis()
        ): FinancialStats {
            val activeLoans = loans.filter { it.status == "ACTIVE" }
            val totalLent = loans.sumOf { it.amount }
            val activeCapital = activeLoans.sumOf { it.amount }

            val principalPaidByLoan = payments
                .filter { it.type == "PRINCIPAL" }
                .groupBy { it.loanId }
                .mapValues { (_, list) -> list.sumOf { it.amount } }

            val activeLentOutstanding = activeLoans.sumOf { loan ->
                val paidForLoan = principalPaidByLoan[loan.loanId] ?: 0.0
                (loan.amount - paidForLoan).coerceAtLeast(0.0)
            }

            val recoveredCapital = payments.filter { it.type == "PRINCIPAL" }.sumOf { it.amount }
            val collectedInterests = payments.filter { it.type == "INTEREST" }.sumOf { it.amount }
            val projectedMonthlyRevenue = activeLoans.sumOf { loan ->
                val paidForLoan = principalPaidByLoan[loan.loanId] ?: 0.0
                val remainingPrincipal = (loan.amount - paidForLoan).coerceAtLeast(0.0)
                calculateMonthlyInterest(remainingPrincipal, loan.interestRate)
            }
            val yield = if (totalLent > 0) (collectedInterests / totalLent) * 100.0 else 0.0

            val overdueLoans = activeLoans.filter { it.nextPaymentDate < nowMillis }
            val overdueClientsCount = overdueLoans.map { it.clientId }.distinct().size
            val overdueLoansCount = overdueLoans.size

            val calendar = Calendar.getInstance()
            val monthNames = arrayOf("Ene", "Feb", "Mar", "Abr", "May", "Jun", "Jul", "Ago", "Sep", "Oct", "Nov", "Dic")
            val earningsMap = LinkedHashMap<String, Double>()

            // Initialize last 6 months with 0.0
            for (i in 5 downTo 0) {
                val cal = Calendar.getInstance()
                cal.timeInMillis = nowMillis
                cal.add(Calendar.MONTH, -i)
                val mName = monthNames[cal.get(Calendar.MONTH)]
                earningsMap[mName] = 0.0
            }

            // Aggregate actual payment sums (both interest and principal) by month name
            payments.forEach { payment ->
                calendar.timeInMillis = payment.date
                val mName = monthNames[calendar.get(Calendar.MONTH)]
                if (earningsMap.containsKey(mName)) {
                    earningsMap[mName] = (earningsMap[mName] ?: 0.0) + payment.amount
                }
            }

            return FinancialStats(
                totalLent = totalLent,
                activeCapital = activeCapital,
                activeLentOutstanding = activeLentOutstanding,
                recoveredCapital = recoveredCapital,
                collectedInterests = collectedInterests,
                projectedMonthlyRevenue = projectedMonthlyRevenue,
                yieldPercentage = yield,
                activeLoansCount = activeLoans.size,
                overdueClientsCount = overdueClientsCount,
                overdueLoansCount = overdueLoansCount,
                clientsCount = clients.size,
                monthlyEarnings = earningsMap
            )
        }
    }

    val clientsState: StateFlow<List<Client>> = repository.allClients
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val loansState: StateFlow<List<LoanWithClient>> = repository.loansWithClient
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val paymentsState: StateFlow<List<Payment>> = repository.allPayments
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val statsState: StateFlow<FinancialStats> = combine(
        clientsState,
        loansState,
        paymentsState
    ) { clients, loans, payments ->
        computeFinancialStats(clients = clients, loans = loans, payments = payments)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), FinancialStats())

    val loanSummariesState: StateFlow<Map<Int, LoanFinancialSummary>> = combine(
        loansState,
        paymentsState
    ) { loans, payments ->
        val paymentsByLoan = payments.groupBy { it.loanId }
        loans.associate { loan ->
            loan.loanId to computeLoanFinancialSummary(loan, paymentsByLoan[loan.loanId].orEmpty())
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    private val _lastPaymentAdjustment = MutableStateFlow<PrincipalAdjustmentResult?>(null)
    val lastPaymentAdjustment: StateFlow<PrincipalAdjustmentResult?> = _lastPaymentAdjustment.asStateFlow()

    fun clearLastPaymentAdjustment() {
        _lastPaymentAdjustment.value = null
    }

    // --- CLIENT OPERATIONS ---

    fun addClient(name: String, phone: String, email: String, notes: String, onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            repository.insertClient(
                Client(name = name, phone = phone, email = email, notes = notes)
            )
            onComplete()
        }
    }

    fun updateClient(client: Client, onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            repository.updateClient(client)
            onComplete()
        }
    }

    fun deleteClient(client: Client, onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            // Delete client loans and payments first to maintain consistency
            val clientLoans = repository.getLoansByClientId(client.id).first()
            clientLoans.forEach { loan ->
                val payments = repository.getPaymentsForLoan(loan.id).first()
                payments.forEach { repository.deletePayment(it) }
                repository.deleteLoan(loan)
            }
            repository.deleteClient(client)
            onComplete()
        }
    }

    // --- LOAN OPERATIONS ---

    fun addLoan(clientId: Int, amount: Double, interestRate: Double, notes: String, startDate: Long, notificationDaysBefore: Int, onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            val calendar = Calendar.getInstance()
            calendar.timeInMillis = startDate
            calendar.add(Calendar.MONTH, 1)
            val nextPaymentDate = calendar.timeInMillis

            repository.insertLoan(
                Loan(
                    clientId = clientId,
                    amount = amount,
                    interestRate = interestRate,
                    startDate = startDate,
                    nextPaymentDate = nextPaymentDate,
                    status = "ACTIVE",
                    notes = notes,
                    notificationDaysBefore = notificationDaysBefore
                )
            )
            onComplete()
        }
    }

    fun updateLoanInfo(
        loanId: Int,
        amount: Double,
        interestRate: Double,
        nextPaymentDate: Long,
        notificationDaysBefore: Int,
        notes: String,
        onComplete: () -> Unit = {}
    ) {
        viewModelScope.launch {
            val loan = repository.getLoanById(loanId).first()
            if (loan != null) {
                repository.updateLoan(
                    loan.copy(
                        amount = amount,
                        interestRate = interestRate,
                        nextPaymentDate = nextPaymentDate,
                        notificationDaysBefore = notificationDaysBefore,
                        notes = notes
                    )
                )
            }
            onComplete()
        }
    }

    fun updateLoanNotes(loanId: Int, notes: String, onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            val loan = repository.getLoanById(loanId).first()
            if (loan != null) {
                repository.updateLoan(loan.copy(notes = notes))
            }
            onComplete()
        }
    }

    fun deleteLoan(loanId: Int, onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            val loan = repository.getLoanById(loanId).first()
            if (loan != null) {
                // Delete associated payments
                val payments = repository.getPaymentsForLoan(loanId).first()
                payments.forEach { repository.deletePayment(it) }
                repository.deleteLoan(loan)
            }
            onComplete()
        }
    }

    // --- PAYMENT OPERATIONS ---

    fun recordPayment(
        loanId: Int,
        amount: Double,
        type: String,
        notes: String,
        onComplete: (Payment, Double) -> Unit = { _, _ -> }
    ) {
        viewModelScope.launch {
            val newPayment = Payment(
                loanId = loanId,
                amount = amount,
                type = type,
                notes = notes
            )
            // 1. Insert the payment record
            val insertedId = repository.insertPayment(newPayment).toInt()
            val savedPayment = newPayment.copy(id = insertedId)

            // 2. Retrieve the loan and payments to recalculate remaining balance and proportional monthly interest
            val loan = repository.getLoanById(loanId).first()
            val payments = repository.getPaymentsForLoan(loanId).first()
            var remainingPrincipal = 0.0

            if (loan != null) {
                remainingPrincipal = calculateRemainingPrincipal(loan.amount, payments)
                val isPaidOff = loan.status == "PAID" || remainingPrincipal <= 0.0
                val adjustedMonthlyInterest = if (isPaidOff) {
                    0.0
                } else {
                    calculateMonthlyInterest(remainingPrincipal, loan.interestRate)
                }

                if (type == "PRINCIPAL") {
                    if (remainingPrincipal <= 0.0 && loan.status != "PAID") {
                        repository.updateLoan(loan.copy(status = "PAID"))
                    }
                } else if (type == "INTEREST") {
                    // Update next payment date: advance by 1 month
                    val calendar = Calendar.getInstance()
                    calendar.timeInMillis = loan.nextPaymentDate
                    calendar.add(Calendar.MONTH, 1)
                    repository.updateLoan(loan.copy(nextPaymentDate = calendar.timeInMillis))
                }

                _lastPaymentAdjustment.value = PrincipalAdjustmentResult(
                    loanId = loanId,
                    payment = savedPayment,
                    remainingPrincipal = remainingPrincipal,
                    adjustedMonthlyInterest = adjustedMonthlyInterest,
                    isPaidOff = isPaidOff
                )
            }
            onComplete(savedPayment, remainingPrincipal)
        }
    }

    fun deletePayment(payment: Payment, onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            // 1. Delete payment record
            repository.deletePayment(payment)

            // 2. Retrieve the loan to recalculate remaining principal and update state
            val loan = repository.getLoanById(payment.loanId).first()
            if (loan != null) {
                val payments = repository.getPaymentsForLoan(payment.loanId).first()
                val remainingPrincipal = calculateRemainingPrincipal(loan.amount, payments)

                if (payment.type == "PRINCIPAL") {
                    if (remainingPrincipal > 0.0 && loan.status == "PAID") {
                        repository.updateLoan(loan.copy(status = "ACTIVE"))
                    }
                } else if (payment.type == "INTEREST") {
                    // Revert next payment date: subtract 1 month
                    val calendar = Calendar.getInstance()
                    calendar.timeInMillis = loan.nextPaymentDate
                    calendar.add(Calendar.MONTH, -1)
                    repository.updateLoan(loan.copy(nextPaymentDate = calendar.timeInMillis))
                }

                val isPaidOff = remainingPrincipal <= 0.0 && (payment.type != "PRINCIPAL" && loan.status == "PAID")
                val adjustedMonthlyInterest = if (isPaidOff) {
                    0.0
                } else {
                    calculateMonthlyInterest(remainingPrincipal, loan.interestRate)
                }
                _lastPaymentAdjustment.value = PrincipalAdjustmentResult(
                    loanId = payment.loanId,
                    payment = payment,
                    remainingPrincipal = remainingPrincipal,
                    adjustedMonthlyInterest = adjustedMonthlyInterest,
                    isPaidOff = isPaidOff
                )
            }
            onComplete()
        }
    }

    fun getPaymentsForLoanFlow(loanId: Int): Flow<List<Payment>> = repository.getPaymentsForLoan(loanId)

    // --- BACKUP & EXCEL EXPORT OPERATIONS ---

    suspend fun exportJsonBackup(): String = com.example.data.util.BackupHelper.createJsonBackup(repository)

    suspend fun importJsonBackup(jsonString: String): Int = com.example.data.util.BackupHelper.restoreJsonBackup(jsonString, repository)

    suspend fun exportExcelCsv(): String = com.example.data.util.BackupHelper.createCsvExcelExport(repository)

    suspend fun importExcelCsv(csvString: String): Int = com.example.data.util.BackupHelper.restoreCsvExcelImport(csvString, repository)

    fun preloadDemoData(onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            // Check if data already exists to avoid duplicates
            val existingClients = repository.allClients.first()
            if (existingClients.isNotEmpty()) {
                onComplete()
                return@launch
            }

            // 1. Insert Clients
            val c1Id = repository.insertClient(Client(name = "Alejandro Pérez", phone = "555-0192", email = "alejandro@email.com", notes = "Cliente puntual, pago en efectivo"))
            val c2Id = repository.insertClient(Client(name = "María Camila Restrepo", phone = "555-0143", email = "camila@email.com", notes = "Transferencias bancarias"))
            val c3Id = repository.insertClient(Client(name = "Carlos Mendoza", phone = "555-0187", email = "carlos@email.com", notes = "Comerciante del centro"))

            val calendar = Calendar.getInstance()

            // 2. Insert Loan for Alejandro ($10,000 at 5% monthly interest, started 3 months ago)
            calendar.timeInMillis = System.currentTimeMillis()
            calendar.add(Calendar.MONTH, -3)
            val loan1Start = calendar.timeInMillis
            calendar.add(Calendar.MONTH, 1)
            val loan1Next = calendar.timeInMillis

            val l1Id = repository.insertLoan(
                Loan(
                    clientId = c1Id.toInt(),
                    amount = 10000.0,
                    interestRate = 5.0,
                    startDate = loan1Start,
                    nextPaymentDate = loan1Next,
                    status = "ACTIVE",
                    notes = "Préstamo para remodelación"
                )
            ).toInt()

            // Insert payments for Alejandro (3 interest payments, 1 principal payment)
            // Month 1 Interest Payment ($500)
            calendar.timeInMillis = loan1Start
            calendar.add(Calendar.MONTH, 1)
            repository.insertPayment(Payment(loanId = l1Id, amount = 500.0, type = "INTEREST", date = calendar.timeInMillis, notes = "Interés Mes 1"))
            
            // Month 2 Interest Payment ($500) and a Principal Payment ($2000)
            calendar.add(Calendar.MONTH, 1)
            repository.insertPayment(Payment(loanId = l1Id, amount = 500.0, type = "INTEREST", date = calendar.timeInMillis, notes = "Interés Mes 2"))
            repository.insertPayment(Payment(loanId = l1Id, amount = 2000.0, type = "PRINCIPAL", date = calendar.timeInMillis, notes = "Abono a Capital"))

            // Month 3 Interest Payment ($400 - calculated on remaining $8000 if manual, but let's pay full $500 for simplicity)
            calendar.add(Calendar.MONTH, 1)
            repository.insertPayment(Payment(loanId = l1Id, amount = 500.0, type = "INTEREST", date = calendar.timeInMillis, notes = "Interés Mes 3"))


            // 3. Insert Loan for Maria Camila ($5,000 at 8% interest, started 2 months ago)
            calendar.timeInMillis = System.currentTimeMillis()
            calendar.add(Calendar.MONTH, -2)
            val loan2Start = calendar.timeInMillis
            calendar.add(Calendar.MONTH, 1)
            val loan2Next = calendar.timeInMillis

            val l2Id = repository.insertLoan(
                Loan(
                    clientId = c2Id.toInt(),
                    amount = 5000.0,
                    interestRate = 8.0,
                    startDate = loan2Start,
                    nextPaymentDate = loan2Next,
                    status = "ACTIVE",
                    notes = "Mercancía de temporada"
                )
            ).toInt()

            // Interest Month 1 ($400)
            calendar.timeInMillis = loan2Start
            calendar.add(Calendar.MONTH, 1)
            repository.insertPayment(Payment(loanId = l2Id, amount = 400.0, type = "INTEREST", date = calendar.timeInMillis, notes = "Interés Mes 1"))


            // 4. Insert Loan for Carlos ($15,000 at 6% interest, started 4 months ago)
            calendar.timeInMillis = System.currentTimeMillis()
            calendar.add(Calendar.MONTH, -4)
            val loan3Start = calendar.timeInMillis
            calendar.add(Calendar.MONTH, 1)
            val loan3Next = calendar.timeInMillis

            val l3Id = repository.insertLoan(
                Loan(
                    clientId = c3Id.toInt(),
                    amount = 15000.0,
                    interestRate = 6.0,
                    startDate = loan3Start,
                    nextPaymentDate = loan3Next,
                    status = "ACTIVE",
                    notes = "Inversión en local comercial"
                )
            ).toInt()

            // Interest payments for Month 1, 2, 3, 4 ($900 each) and a Principal Payment ($5000) in Month 3
            calendar.timeInMillis = loan3Start
            
            calendar.add(Calendar.MONTH, 1)
            repository.insertPayment(Payment(loanId = l3Id, amount = 900.0, type = "INTEREST", date = calendar.timeInMillis, notes = "Interés Mes 1"))
            
            calendar.add(Calendar.MONTH, 1)
            repository.insertPayment(Payment(loanId = l3Id, amount = 900.0, type = "INTEREST", date = calendar.timeInMillis, notes = "Interés Mes 2"))
            
            calendar.add(Calendar.MONTH, 1)
            repository.insertPayment(Payment(loanId = l3Id, amount = 900.0, type = "INTEREST", date = calendar.timeInMillis, notes = "Interés Mes 3"))
            repository.insertPayment(Payment(loanId = l3Id, amount = 5000.0, type = "PRINCIPAL", date = calendar.timeInMillis, notes = "Abono parcial de capital"))

            calendar.add(Calendar.MONTH, 1)
            repository.insertPayment(Payment(loanId = l3Id, amount = 900.0, type = "INTEREST", date = calendar.timeInMillis, notes = "Interés Mes 4"))

            onComplete()
        }
    }
}

// ViewModel Factory to assist simple construction injection
class LoanViewModelFactory(private val repository: LoanRepository) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(LoanViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return LoanViewModel(repository) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}
