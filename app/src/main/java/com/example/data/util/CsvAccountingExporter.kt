package com.example.data.util

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.example.data.model.Client
import com.example.data.model.LoanWithClient
import com.example.data.model.Payment
import com.example.data.preferences.PreferencesHelper
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object CsvAccountingExporter {

    fun buildAccountingCsv(
        clients: List<Client>,
        loans: List<LoanWithClient>,
        payments: List<Payment>,
        companyName: String = "",
        companyNit: String = "",
        exportedAtMillis: Long = System.currentTimeMillis()
    ): String {
        val localeCo = Locale.Builder().setLanguage("es").setRegion("CO").build()
        val dateFormat = SimpleDateFormat("yyyy-MM-dd", localeCo)
        val dateTimeFormat = SimpleDateFormat("yyyy-MM-dd HH:mm", localeCo)

        val paymentsByLoan = payments.groupBy { it.loanId }
        val loansByClient = loans.groupBy { it.clientId }

        val sb = StringBuilder()
        // UTF-8 BOM for proper accent handling in Excel and Google Sheets
        sb.append("\uFEFF")

        // Header metadata
        val orgName = companyName.trim().ifBlank { "Damil Pre" }
        sb.append("REPORTE CONTABLE DE PRÉSTAMOS Y CLIENTES\n")
        sb.append("Empresa,${csvField(orgName)}\n")
        if (companyNit.isNotBlank()) {
            sb.append("NIT,${csvField(companyNit.trim())}\n")
        }
        sb.append("Fecha_Exportacion,${csvField(dateTimeFormat.format(Date(exportedAtMillis)))}\n")
        sb.append("\n")

        // Section 1: Complete Loan & Client Accounting Ledger
        sb.append("[HISTORIAL DE PRESTAMOS]\n")
        sb.append(
            listOf(
                "ID_Prestamo",
                "ID_Cliente",
                "Cliente",
                "Telefono",
                "Email",
                "Monto_Original",
                "Tasa_Interes_Mensual_Pct",
                "Capital_Abonado",
                "Saldo_Capital_Restante",
                "Intereses_Pagados",
                "Total_Recaudado",
                "Fecha_Inicio",
                "Proximo_Pago",
                "Estado",
                "Notas_Prestamo"
            ).joinToString(",")
        ).append("\n")

        loans.forEach { loan ->
            val loanPayments = paymentsByLoan[loan.loanId].orEmpty()
            val principalPaid = loanPayments.filter { it.type == "PRINCIPAL" }.sumOf { it.amount }
            val interestPaid = loanPayments.filter { it.type == "INTEREST" }.sumOf { it.amount }
            val remainingPrincipal = (loan.amount - principalPaid).coerceAtLeast(0.0)
            val totalCollected = principalPaid + interestPaid
            val statusLabel = if (loan.status == "PAID") "SALDADO" else "ACTIVO"

            sb.append(
                listOf(
                    loan.loanId.toString(),
                    loan.clientId.toString(),
                    csvField(loan.clientName),
                    csvField(loan.clientPhone),
                    csvField(loan.clientEmail),
                    formatDecimal(loan.amount),
                    formatDecimal(loan.interestRate),
                    formatDecimal(principalPaid),
                    formatDecimal(remainingPrincipal),
                    formatDecimal(interestPaid),
                    formatDecimal(totalCollected),
                    csvField(dateFormat.format(Date(loan.startDate))),
                    csvField(dateFormat.format(Date(loan.nextPaymentDate))),
                    csvField(statusLabel),
                    csvField(loan.notes)
                ).joinToString(",")
            ).append("\n")
        }

        sb.append("\n")

        // Section 2: Complete Client Directory & Portfolio Totals
        sb.append("[DIRECTORIO DE CLIENTES]\n")
        sb.append(
            listOf(
                "ID_Cliente",
                "Nombre",
                "Telefono",
                "Email",
                "Prestamos_Totales",
                "Prestamos_Activos",
                "Capital_Prestado_Historico",
                "Saldo_Capital_Activo",
                "Intereses_Pagados",
                "Notas_Cliente",
                "Fecha_Registro"
            ).joinToString(",")
        ).append("\n")

        clients.forEach { client ->
            val clientLoans = loansByClient[client.id].orEmpty()
            val activeLoans = clientLoans.filter { it.status == "ACTIVE" }
            val historicalLent = clientLoans.sumOf { it.amount }
            val activeRemaining = activeLoans.sumOf { loan ->
                val paid = paymentsByLoan[loan.loanId].orEmpty()
                    .filter { it.type == "PRINCIPAL" }
                    .sumOf { it.amount }
                (loan.amount - paid).coerceAtLeast(0.0)
            }
            val totalClientInterest = clientLoans.sumOf { loan ->
                paymentsByLoan[loan.loanId].orEmpty()
                    .filter { it.type == "INTEREST" }
                    .sumOf { it.amount }
            }

            sb.append(
                listOf(
                    client.id.toString(),
                    csvField(client.name),
                    csvField(client.phone),
                    csvField(client.email),
                    clientLoans.size.toString(),
                    activeLoans.size.toString(),
                    formatDecimal(historicalLent),
                    formatDecimal(activeRemaining),
                    formatDecimal(totalClientInterest),
                    csvField(client.notes),
                    csvField(dateFormat.format(Date(client.createdAt)))
                ).joinToString(",")
            ).append("\n")
        }

        sb.append("\n")

        // Section 3: Detailed Payment & Interest Ledger
        sb.append("[HISTORIAL DE PAGOS Y ABONOS]\n")
        sb.append(
            listOf(
                "ID_Pago",
                "Fecha_Hora",
                "ID_Prestamo",
                "ID_Cliente",
                "Cliente",
                "Concepto",
                "Monto",
                "Notas"
            ).joinToString(",")
        ).append("\n")

        val loansById = loans.associateBy { it.loanId }
        payments.forEach { payment ->
            val loan = loansById[payment.loanId]
            val clientIdStr = loan?.clientId?.toString() ?: ""
            val clientName = loan?.clientName ?: ""
            val concept = if (payment.type == "INTEREST") "Cobro de Interes" else "Abono a Capital"

            sb.append(
                listOf(
                    payment.id.toString(),
                    csvField(dateTimeFormat.format(Date(payment.date))),
                    payment.loanId.toString(),
                    clientIdStr,
                    csvField(clientName),
                    csvField(concept),
                    formatDecimal(payment.amount),
                    csvField(payment.notes)
                ).joinToString(",")
            ).append("\n")
        }

        return sb.toString()
    }

    fun shareAccountingCsv(
        context: Context,
        clients: List<Client>,
        loans: List<LoanWithClient>,
        payments: List<Payment>
    ) {
        val prefs = PreferencesHelper(context)
        val csvContent = buildAccountingCsv(
            clients = clients,
            loans = loans,
            payments = payments,
            companyName = prefs.companyName,
            companyNit = prefs.companyNit
        )

        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.getDefault()).format(Date())
        val file = File(context.cacheDir, "DamilPre_Contabilidad_$stamp.csv")
        FileOutputStream(file).use { out ->
            out.write(csvContent.toByteArray(Charsets.UTF_8))
        }

        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )

        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Historial Contable de Préstamos y Clientes (CSV)")
            putExtra(
                Intent.EXTRA_TEXT,
                "Adjunto el archivo CSV con el historial completo de préstamos, clientes y pagos para registro contable."
            )
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

        val chooser = Intent.createChooser(shareIntent, "Compartir Historial Contable CSV")
        chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(chooser)
    }

    private fun csvField(raw: String): String {
        val sanitized = raw
            .replace("\r\n", " ")
            .replace("\n", " ")
            .replace("\r", " ")
            .replace("\"", "\"\"")
        return "\"$sanitized\""
    }

    private fun formatDecimal(value: Double): String {
        return if (value % 1.0 == 0.0) {
            value.toLong().toString()
        } else {
            String.format(Locale.US, "%.2f", value)
        }
    }
}
