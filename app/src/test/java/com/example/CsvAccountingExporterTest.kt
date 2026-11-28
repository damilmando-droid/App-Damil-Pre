package com.example

import com.example.data.model.Client
import com.example.data.model.LoanWithClient
import com.example.data.model.Payment
import com.example.data.util.CsvAccountingExporter
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CsvAccountingExporterTest {

    @Test
    fun buildAccountingCsv_includesLoansClientsPaymentsBalancesAndEscapesSpecialCharacters() {
        val clients = listOf(
            Client(
                id = 1,
                name = "María, \"La Contadora\"",
                phone = "3001112233",
                email = "maria@example.com",
                notes = "Cliente VIP\nPago puntual",
                createdAt = 1_700_000_000_000L
            ),
            Client(
                id = 2,
                name = "Carlos Sin Préstamo",
                phone = "3114445566",
                email = "",
                notes = "",
                createdAt = 1_700_100_000_000L
            )
        )

        val loans = listOf(
            LoanWithClient(
                loanId = 101,
                clientId = 1,
                clientName = "María, \"La Contadora\"",
                clientPhone = "3001112233",
                clientEmail = "maria@example.com",
                amount = 1_000_000.0,
                interestRate = 5.0,
                startDate = 1_700_000_000_000L,
                nextPaymentDate = 1_702_592_000_000L,
                status = "ACTIVE",
                notes = "Capital trabajo, giro 1",
                createdAt = 1_700_000_000_000L
            )
        )

        val payments = listOf(
            Payment(
                id = 501,
                loanId = 101,
                amount = 50_000.0,
                type = "INTEREST",
                date = 1_701_000_000_000L,
                notes = "Interés mes 1"
            ),
            Payment(
                id = 502,
                loanId = 101,
                amount = 300_000.0,
                type = "PRINCIPAL",
                date = 1_701_500_000_000L,
                notes = "Abono capital"
            )
        )

        val csv = CsvAccountingExporter.buildAccountingCsv(
            clients = clients,
            loans = loans,
            payments = payments,
            companyName = "Inversiones Trébol",
            companyNit = "900.888.777-1",
            exportedAtMillis = 1_702_000_000_000L
        )

        // Starts with UTF-8 BOM
        assertTrue(csv.startsWith("\uFEFF"))
        // Metadata
        assertTrue(csv.contains("\"Inversiones Trébol\""))
        assertTrue(csv.contains("\"900.888.777-1\""))
        // All 3 accounting sections present
        assertTrue(csv.contains("[HISTORIAL DE PRESTAMOS]"))
        assertTrue(csv.contains("[DIRECTORIO DE CLIENTES]"))
        assertTrue(csv.contains("[HISTORIAL DE PAGOS Y ABONOS]"))
        // Loan row with calculated principal paid (300000), remaining (700000), interest paid (50000), total collected (350000)
        assertTrue(csv.contains("101,1,\"María, \"\"La Contadora\"\"\",\"3001112233\",\"maria@example.com\",1000000,5,300000,700000,50000,350000"))
        // Client without loans still exported
        assertTrue(csv.contains("2,\"Carlos Sin Préstamo\",\"3114445566\",\"\",0,0,0,0,0"))
        // Embedded newline in notes normalized so row stays intact
        assertFalse(csv.contains("Cliente VIP\nPago puntual"))
        assertTrue(csv.contains("\"Cliente VIP Pago puntual\""))
        // Payment ledger rows
        assertTrue(csv.contains("Cobro de Interes"))
        assertTrue(csv.contains("Abono a Capital"))
    }
}
