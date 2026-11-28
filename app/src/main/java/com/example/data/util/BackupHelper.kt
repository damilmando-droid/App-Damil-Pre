package com.example.data.util

import com.example.data.model.Client
import com.example.data.model.Loan
import com.example.data.model.Payment
import com.example.data.repository.LoanRepository
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object BackupHelper {

    // --- JSON BACKUP & RESTORE ---

    suspend fun createJsonBackup(repository: LoanRepository): String {
        val clients = repository.allClients.first()
        val loans = repository.allLoans.first()
        val payments = repository.allPayments.first()

        val root = JSONObject()
        root.put("version", 2)
        root.put("exportDate", System.currentTimeMillis())

        // Clients
        val clientsArray = JSONArray()
        clients.forEach { c ->
            val obj = JSONObject()
            obj.put("id", c.id)
            obj.put("name", c.name)
            obj.put("phone", c.phone)
            obj.put("email", c.email)
            obj.put("notes", c.notes)
            obj.put("createdAt", c.createdAt)
            clientsArray.put(obj)
        }
        root.put("clients", clientsArray)

        // Loans
        val loansArray = JSONArray()
        loans.forEach { l ->
            val obj = JSONObject()
            obj.put("id", l.id)
            obj.put("clientId", l.clientId)
            obj.put("amount", l.amount)
            obj.put("interestRate", l.interestRate)
            obj.put("startDate", l.startDate)
            obj.put("nextPaymentDate", l.nextPaymentDate)
            obj.put("status", l.status)
            obj.put("notes", l.notes)
            obj.put("notificationDaysBefore", l.notificationDaysBefore)
            obj.put("createdAt", l.createdAt)
            loansArray.put(obj)
        }
        root.put("loans", loansArray)

        // Payments
        val paymentsArray = JSONArray()
        payments.forEach { p ->
            val obj = JSONObject()
            obj.put("id", p.id)
            obj.put("loanId", p.loanId)
            obj.put("amount", p.amount)
            obj.put("type", p.type)
            obj.put("date", p.date)
            obj.put("notes", p.notes)
            paymentsArray.put(obj)
        }
        root.put("payments", paymentsArray)

        return root.toString(2)
    }

    suspend fun restoreJsonBackup(jsonString: String, repository: LoanRepository): Int {
        val root = JSONObject(jsonString)
        var count = 0

        // Restore Clients
        if (root.has("clients")) {
            val clientsArray = root.getJSONArray("clients")
            for (i in 0 until clientsArray.length()) {
                val obj = clientsArray.getJSONObject(i)
                val client = Client(
                    id = obj.optInt("id", 0),
                    name = obj.optString("name", ""),
                    phone = obj.optString("phone", ""),
                    email = obj.optString("email", ""),
                    notes = obj.optString("notes", ""),
                    createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                )
                if (client.name.isNotBlank()) {
                    repository.insertClient(client)
                    count++
                }
            }
        }

        // Restore Loans
        if (root.has("loans")) {
            val loansArray = root.getJSONArray("loans")
            for (i in 0 until loansArray.length()) {
                val obj = loansArray.getJSONObject(i)
                val loan = Loan(
                    id = obj.optInt("id", 0),
                    clientId = obj.optInt("clientId", 0),
                    amount = obj.optDouble("amount", 0.0),
                    interestRate = obj.optDouble("interestRate", 0.0),
                    startDate = obj.optLong("startDate", System.currentTimeMillis()),
                    nextPaymentDate = obj.optLong("nextPaymentDate", System.currentTimeMillis()),
                    status = obj.optString("status", "ACTIVE"),
                    notes = obj.optString("notes", ""),
                    notificationDaysBefore = obj.optInt("notificationDaysBefore", 3),
                    createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                )
                if (loan.clientId > 0) {
                    repository.insertLoan(loan)
                    count++
                }
            }
        }

        // Restore Payments
        if (root.has("payments")) {
            val paymentsArray = root.getJSONArray("payments")
            for (i in 0 until paymentsArray.length()) {
                val obj = paymentsArray.getJSONObject(i)
                val payment = Payment(
                    id = obj.optInt("id", 0),
                    loanId = obj.optInt("loanId", 0),
                    amount = obj.optDouble("amount", 0.0),
                    type = obj.optString("type", "INTEREST"),
                    date = obj.optLong("date", System.currentTimeMillis()),
                    notes = obj.optString("notes", "")
                )
                if (payment.loanId > 0 && payment.amount > 0.0) {
                    repository.insertPayment(payment)
                    count++
                }
            }
        }

        return count
    }

    // --- CSV / EXCEL BACKUP & RESTORE ---

    suspend fun createCsvExcelExport(repository: LoanRepository): String {
        val clients = repository.allClients.first()
        val allLoans = repository.allLoans.first()
        val payments = repository.allPayments.first()
        val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())

        val sb = StringBuilder()
        // UTF-8 BOM so Excel opens special characters correctly
        sb.append("\uFEFF")

        sb.append("[CLIENTES]\n")
        sb.append("ID,Nombre,Telefono,Email,Notas\n")
        clients.forEach { c ->
            sb.append("${c.id},\"${escapeCsv(c.name)}\",\"${escapeCsv(c.phone)}\",\"${escapeCsv(c.email)}\",\"${escapeCsv(c.notes)}\"\n")
        }

        sb.append("\n[PRESTAMOS]\n")
        sb.append("ID,ID_Cliente,Monto,Tasa_Interes_Pct,Fecha_Inicio,Proximo_Pago,Estado,Notificacion_Dias,Notas\n")
        allLoans.forEach { l ->
            val startDateStr = dateFormat.format(Date(l.startDate))
            val nextPaymentDateStr = dateFormat.format(Date(l.nextPaymentDate))
            sb.append("${l.id},${l.clientId},${l.amount},${l.interestRate},\"$startDateStr\",\"$nextPaymentDateStr\",${l.status},${l.notificationDaysBefore},\"${escapeCsv(l.notes)}\"\n")
        }

        sb.append("\n[PAGOS]\n")
        sb.append("ID,ID_Prestamo,Tipo,Monto,Fecha,Notas\n")
        payments.forEach { p ->
            val dateStr = dateFormat.format(Date(p.date))
            sb.append("${p.id},${p.loanId},${p.type},${p.amount},\"$dateStr\",\"${escapeCsv(p.notes)}\"\n")
        }

        return sb.toString()
    }

    suspend fun restoreCsvExcelImport(csvString: String, repository: LoanRepository): Int {
        var count = 0
        val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
        val lines = csvString.lines()

        var currentSection = ""

        for (line in lines) {
            val trimmed = line.trim().removePrefix("\uFEFF")
            if (trimmed.isEmpty()) continue

            if (trimmed.startsWith("[CLIENTES]")) {
                currentSection = "CLIENTES"
                continue
            } else if (trimmed.startsWith("[PRESTAMOS]")) {
                currentSection = "PRESTAMOS"
                continue
            } else if (trimmed.startsWith("[PAGOS]")) {
                currentSection = "PAGOS"
                continue
            }

            // Skip CSV header rows
            if (trimmed.startsWith("ID,")) continue

            val parts = parseCsvLine(trimmed)
            try {
                when (currentSection) {
                    "CLIENTES" -> {
                        if (parts.size >= 5) {
                            val id = parts[0].toIntOrNull() ?: 0
                            val name = parts[1]
                            val phone = parts[2]
                            val email = parts[3]
                            val notes = parts[4]
                            if (name.isNotBlank()) {
                                repository.insertClient(
                                    Client(id = id, name = name, phone = phone, email = email, notes = notes)
                                )
                                count++
                            }
                        }
                    }
                    "PRESTAMOS" -> {
                        if (parts.size >= 9) {
                            val id = parts[0].toIntOrNull() ?: 0
                            val clientId = parts[1].toIntOrNull() ?: 0
                            val amount = parts[2].toDoubleOrNull() ?: 0.0
                            val interestRate = parts[3].toDoubleOrNull() ?: 0.0
                            val startDate = parseDateOrMillis(parts[4], dateFormat)
                            val nextPaymentDate = parseDateOrMillis(parts[5], dateFormat)
                            val status = if (parts[6].isBlank()) "ACTIVE" else parts[6]
                            val notifDays = parts[7].toIntOrNull() ?: 3
                            val notes = parts[8]

                            if (clientId > 0 && amount > 0.0) {
                                repository.insertLoan(
                                    Loan(
                                        id = id,
                                        clientId = clientId,
                                        amount = amount,
                                        interestRate = interestRate,
                                        startDate = startDate,
                                        nextPaymentDate = nextPaymentDate,
                                        status = status,
                                        notificationDaysBefore = notifDays,
                                        notes = notes
                                    )
                                )
                                count++
                            }
                        }
                    }
                    "PAGOS" -> {
                        if (parts.size >= 6) {
                            val id = parts[0].toIntOrNull() ?: 0
                            val loanId = parts[1].toIntOrNull() ?: 0
                            val type = parts[2]
                            val amount = parts[3].toDoubleOrNull() ?: 0.0
                            val date = parseDateOrMillis(parts[4], dateFormat)
                            val notes = parts[5]

                            if (loanId > 0 && amount > 0.0) {
                                repository.insertPayment(
                                    Payment(
                                        id = id,
                                        loanId = loanId,
                                        type = type,
                                        amount = amount,
                                        date = date,
                                        notes = notes
                                    )
                                )
                                count++
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }

        return count
    }

    private fun escapeCsv(value: String): String {
        return value.replace("\"", "\"\"")
    }

    private fun parseDateOrMillis(text: String, dateFormat: SimpleDateFormat): Long {
        val millis = text.toLongOrNull()
        if (millis != null) return millis
        return try {
            dateFormat.parse(text)?.time ?: System.currentTimeMillis()
        } catch (e: Exception) {
            System.currentTimeMillis()
        }
    }

    private fun parseCsvLine(line: String): List<String> {
        val result = mutableListOf<String>()
        val sb = StringBuilder()
        var inQuotes = false
        for (i in line.indices) {
            val c = line[i]
            if (c == '"') {
                inQuotes = !inQuotes
            } else if (c == ',' && !inQuotes) {
                result.add(sb.toString().trim())
                sb.clear()
            } else {
                sb.append(c)
            }
        }
        result.add(sb.toString().trim())
        return result.map { it.removePrefix("\"").removeSuffix("\"").replace("\"\"", "\"") }
    }
}
