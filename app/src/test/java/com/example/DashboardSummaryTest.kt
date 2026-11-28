package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.data.model.Client
import com.example.data.model.LoanWithClient
import com.example.data.model.Payment
import com.example.ui.components.DashboardSummaryPanel
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.LoanViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.text.NumberFormat
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DashboardSummaryTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val localeCo = Locale.Builder().setLanguage("es").setRegion("CO").build()
    private val formatMoney = NumberFormat.getCurrencyInstance(localeCo).apply {
        maximumFractionDigits = 0
    }

    @Test
    fun computeFinancialStats_calculatesActiveLentExpectedInterestAndDistinctOverdueClients() {
        val now = 1_700_000_000_000L
        val clients = listOf(
            Client(id = 1, name = "Ana", phone = "111", email = ""),
            Client(id = 2, name = "Luis", phone = "222", email = ""),
            Client(id = 3, name = "Sofía", phone = "333", email = "")
        )

        val loans = listOf(
            // Client 1: 2 overdue active loans ($10,000 @ 5% and $5,000 @ 10%)
            LoanWithClient(
                loanId = 10, clientId = 1, clientName = "Ana", clientPhone = "111",
                amount = 10_000.0, interestRate = 5.0,
                startDate = now - 50_000L, nextPaymentDate = now - 1_000L,
                status = "ACTIVE", notes = "", createdAt = now - 50_000L
            ),
            LoanWithClient(
                loanId = 11, clientId = 1, clientName = "Ana", clientPhone = "111",
                amount = 5_000.0, interestRate = 10.0,
                startDate = now - 40_000L, nextPaymentDate = now - 500L,
                status = "ACTIVE", notes = "", createdAt = now - 40_000L
            ),
            // Client 2: 1 active non-overdue loan ($20,000 @ 4%)
            LoanWithClient(
                loanId = 12, clientId = 2, clientName = "Luis", clientPhone = "222",
                amount = 20_000.0, interestRate = 4.0,
                startDate = now - 10_000L, nextPaymentDate = now + 86_400_000L,
                status = "ACTIVE", notes = "", createdAt = now - 10_000L
            ),
            // Client 3: 1 PAID loan with past nextPaymentDate (must NOT count as active or overdue)
            LoanWithClient(
                loanId = 13, clientId = 3, clientName = "Sofía", clientPhone = "333",
                amount = 50_000.0, interestRate = 6.0,
                startDate = now - 90_000L, nextPaymentDate = now - 5_000L,
                status = "PAID", notes = "", createdAt = now - 90_000L
            )
        )

        val payments = listOf(
            // $3,000 principal paid on active loan 10
            Payment(id = 1, loanId = 10, amount = 3_000.0, type = "PRINCIPAL", date = now - 5_000L),
            // $50,000 principal paid on PAID loan 13 (should NOT reduce active lent balance of loans 10/11/12)
            Payment(id = 2, loanId = 13, amount = 50_000.0, type = "PRINCIPAL", date = now - 4_000L)
        )

        val stats = LoanViewModel.computeFinancialStats(
            clients = clients,
            loans = loans,
            payments = payments,
            nowMillis = now
        )

        // Active lent outstanding: (10,000 - 3,000) + 5,000 + 20,000 = 32,000
        assertEquals(32_000.0, stats.activeLentOutstanding, 0.01)
        // Expected monthly interests on remaining principal: (7,000 * 5%) + (5,000 * 10%) + (20,000 * 4%) = 350 + 500 + 800 = 1,650
        assertEquals(1_650.0, stats.projectedMonthlyRevenue, 0.01)
        // Client 1 has 2 overdue loans -> 1 distinct overdue client, 2 overdue loans
        assertEquals(1, stats.overdueClientsCount)
        assertEquals(2, stats.overdueLoansCount)
        assertEquals(3, stats.activeLoansCount)
    }

    @Test
    fun dashboardSummaryPanel_displaysAllSummaryCardsAndHandlesClick() {
        val stats = LoanViewModel.computeFinancialStats(
            clients = listOf(Client(id = 1, name = "Ana", phone = "111", email = "")),
            loans = listOf(
                LoanWithClient(
                    loanId = 1, clientId = 1, clientName = "Ana", clientPhone = "111",
                    amount = 1_000_000.0, interestRate = 5.0,
                    startDate = 1_000L, nextPaymentDate = 2_000L,
                    status = "ACTIVE", notes = "", createdAt = 1_000L
                )
            ),
            payments = emptyList(),
            nowMillis = 10_000L
        )

        var overdueClicked = false
        composeTestRule.setContent {
            MyApplicationTheme {
                DashboardSummaryPanel(
                    stats = stats,
                    formatMoney = formatMoney,
                    onOverdueClientsClick = { overdueClicked = true }
                )
            }
        }

        composeTestRule.onNodeWithTag("dashboard_summary_panel").assertIsDisplayed()
        composeTestRule.onNodeWithTag("dashboard_active_lent_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("dashboard_expected_interest_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("dashboard_overdue_clients_card").assertIsDisplayed()

        composeTestRule.onNodeWithText("Dinero Prestado Activo").assertIsDisplayed()
        composeTestRule.onNodeWithText(formatMoney.format(1_000_000.0)).assertIsDisplayed()
        composeTestRule.onNodeWithText("Intereses Esperados").assertIsDisplayed()
        composeTestRule.onNodeWithText(formatMoney.format(50_000.0)).assertIsDisplayed()
        composeTestRule.onNodeWithText("Clientes Vencidos").assertIsDisplayed()
        composeTestRule.onNodeWithText("1").assertIsDisplayed()

        composeTestRule.onNodeWithTag("dashboard_overdue_clients_card").performClick()
        assertTrue(overdueClicked)
    }
}
