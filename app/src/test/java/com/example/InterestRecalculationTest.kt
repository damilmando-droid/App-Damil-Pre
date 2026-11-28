package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.database.AppDatabase
import com.example.data.model.Client
import com.example.data.model.Loan
import com.example.data.model.LoanWithClient
import com.example.data.model.Payment
import com.example.data.notification.LoanReminderScheduler
import com.example.data.repository.LoanRepository
import com.example.ui.screens.LoanItemCard
import com.example.ui.screens.RecordPaymentDialog
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.LoanViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.text.NumberFormat
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class InterestRecalculationTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val localeCo = Locale.Builder().setLanguage("es").setRegion("CO").build()
    private val formatMoney = NumberFormat.getCurrencyInstance(localeCo).apply {
        maximumFractionDigits = 0
    }

    @Test
    fun loanItemCard_recalculatesMonthlyInterestAfterPrincipalPayment() {
        val now = 1_700_000_000_000L
        val loan = LoanWithClient(
            loanId = 1,
            clientId = 1,
            clientName = "Carlos",
            clientPhone = "3001112233",
            amount = 100_000.0,
            interestRate = 10.0,
            startDate = now,
            nextPaymentDate = now + 86_400_000L * 15,
            status = "ACTIVE",
            notes = "",
            createdAt = now
        )
        val payments = listOf(
            Payment(id = 1, loanId = 1, amount = 40_000.0, type = "PRINCIPAL", date = now + 1000L)
        )

        composeTestRule.setContent {
            MyApplicationTheme {
                LoanItemCard(
                    loan = loan,
                    payments = payments,
                    isExpanded = false,
                    formatMoney = formatMoney,
                    onExpandClick = {},
                    onRecordPaymentClick = {},
                    onHistoryClick = {},
                    onEditClick = {},
                    onSharePdfClick = {},
                    onDeleteClick = {}
                )
            }
        }

        // Remaining capital: 100,000 - 40,000 = 60,000 -> 10% = 6,000/mes (not 10,000/mes)
        composeTestRule.onNodeWithText(formatMoney.format(60_000.0)).assertIsDisplayed()
        composeTestRule.onNodeWithText("10.0% mensual (${formatMoney.format(6_000.0)}/mes)").assertIsDisplayed()
    }

    @Test
    fun recordPaymentDialog_prefillsRecalculatedInterestAfterPrincipalPayment() {
        val now = 1_700_000_000_000L
        val loan = LoanWithClient(
            loanId = 2,
            clientId = 1,
            clientName = "Lucía",
            clientPhone = "3004445566",
            amount = 200_000.0,
            interestRate = 5.0,
            startDate = now,
            nextPaymentDate = now + 86_400_000L * 15,
            status = "ACTIVE",
            notes = "",
            createdAt = now
        )
        val payments = listOf(
            Payment(id = 1, loanId = 2, amount = 50_000.0, type = "PRINCIPAL", date = now + 1000L)
        )

        composeTestRule.setContent {
            MyApplicationTheme {
                RecordPaymentDialog(
                    loan = loan,
                    payments = payments,
                    formatMoney = formatMoney,
                    onDismiss = {},
                    onSave = { _, _, _ -> }
                )
            }
        }

        composeTestRule.waitForIdle()

        // Remaining capital = 150,000 -> 5% interest = 7,500
        composeTestRule.onNodeWithText("7500").assertIsDisplayed()
        composeTestRule.onNodeWithText(
            "Esta acción cobrará el interés mensual de ${formatMoney.format(7_500.0)} (5.0% sobre saldo de ${formatMoney.format(150_000.0)}) y avanzará la próxima fecha de cobro 1 mes."
        ).assertIsDisplayed()
    }

    @Test
    fun reminderAlerts_recalculateExpectedInterestAfterPrincipalPayment() {
        val now = 1_700_000_000_000L
        val loan = LoanWithClient(
            loanId = 3,
            clientId = 1,
            clientName = "Mateo",
            clientPhone = "3007778899",
            amount = 100_000.0,
            interestRate = 10.0,
            startDate = now - 86_400_000L * 28,
            nextPaymentDate = now + 86_400_000L,
            status = "ACTIVE",
            notes = "",
            notificationDaysBefore = 3,
            createdAt = now - 86_400_000L * 28
        )
        val payments = listOf(
            Payment(id = 1, loanId = 3, amount = 30_000.0, type = "PRINCIPAL", date = now - 86_400_000L * 10)
        )

        val alerts = LoanReminderScheduler.evaluateAlerts(
            loans = listOf(loan),
            payments = payments,
            nowMillis = now
        )

        assertEquals(1, alerts.size)
        // Remaining = 70,000 -> 10% = 7,000
        assertEquals(7_000.0, alerts[0].expectedInterest, 0.01)
    }

    @Test
    fun viewModelRecordPayment_recalculatesRemainingPrincipalAndProportionalMonthlyInterest() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        try {
            val repository = LoanRepository(db.clientDao(), db.loanDao(), db.paymentDao())
            val viewModel = LoanViewModel(repository)

            val clientId = repository.insertClient(
                Client(name = "Andrés", phone = "3000000000", email = "")
            ).toInt()

            val now = System.currentTimeMillis()
            val loanId = repository.insertLoan(
                Loan(
                    clientId = clientId,
                    amount = 100_000.0,
                    interestRate = 10.0,
                    startDate = now,
                    nextPaymentDate = now + 86_400_000L * 30,
                    status = "ACTIVE"
                )
            ).toInt()

            // Register partial principal payment ($35,000) -> remaining should be $65,000, interest $6,500
            var callbackRemaining = -1.0
            viewModel.recordPayment(
                loanId = loanId,
                amount = 35_000.0,
                type = "PRINCIPAL",
                notes = "Abono parcial"
            ) { _, remaining ->
                callbackRemaining = remaining
            }

            repeat(30) {
                Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
                if (viewModel.lastPaymentAdjustment.value != null) return@repeat
                delay(20)
            }

            assertEquals(65_000.0, callbackRemaining, 0.01)
            val adjustment = viewModel.lastPaymentAdjustment.value
            assertNotNull(adjustment)
            assertEquals(65_000.0, adjustment!!.remainingPrincipal, 0.01)
            assertEquals(6_500.0, adjustment.adjustedMonthlyInterest, 0.01)
            assertFalse(adjustment.isPaidOff)

            val summary = viewModel.loanSummariesState.first { it.containsKey(loanId) }[loanId]
            assertNotNull(summary)
            assertEquals(65_000.0, summary!!.remainingPrincipal, 0.01)
            assertEquals(6_500.0, summary.monthlyInterestAmount, 0.01)
            assertEquals(35_000.0, summary.totalPrincipalPaid, 0.01)

            val stats = viewModel.statsState.first { it.activeLoansCount == 1 && it.activeLentOutstanding == 65_000.0 }
            assertEquals(6_500.0, stats.projectedMonthlyRevenue, 0.01)

            // Pay off remaining $65,000 principal -> remaining $0, interest $0, loan marked PAID
            viewModel.clearLastPaymentAdjustment()
            viewModel.recordPayment(
                loanId = loanId,
                amount = 65_000.0,
                type = "PRINCIPAL",
                notes = "Liquidación"
            )

            repeat(30) {
                Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
                if (viewModel.lastPaymentAdjustment.value != null) return@repeat
                delay(20)
            }

            val paidOffAdjustment = viewModel.lastPaymentAdjustment.value
            assertNotNull(paidOffAdjustment)
            assertEquals(0.0, paidOffAdjustment!!.remainingPrincipal, 0.01)
            assertEquals(0.0, paidOffAdjustment.adjustedMonthlyInterest, 0.01)
            assertTrue(paidOffAdjustment.isPaidOff)

            val storedLoan = repository.getLoanById(loanId).first()
            assertEquals("PAID", storedLoan?.status)
        } finally {
            db.close()
        }
    }
}
