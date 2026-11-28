package com.example.data.util

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import com.example.data.model.LoanWithClient
import com.example.data.model.Payment
import com.example.data.preferences.PreferencesHelper
import java.io.File
import java.io.FileOutputStream
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object PdfReportGenerator {

    fun calculateRemainingPrincipalAfterPayment(
        loanAmount: Double,
        allPayments: List<Payment>,
        targetPayment: Payment
    ): Double {
        if (allPayments.isEmpty()) {
            val paid = if (targetPayment.type == "PRINCIPAL") targetPayment.amount else 0.0
            return (loanAmount - paid).coerceAtLeast(0.0)
        }

        val sorted = allPayments.sortedWith(compareBy<Payment> { it.date }.thenBy { it.id })
        val targetIndex = if (targetPayment.id > 0) {
            sorted.indexOfFirst { it.id == targetPayment.id }
        } else {
            sorted.indexOfLast {
                it.date == targetPayment.date &&
                    it.amount == targetPayment.amount &&
                    it.type == targetPayment.type
            }
        }

        val relevantPayments = if (targetIndex >= 0) {
            sorted.subList(0, targetIndex + 1)
        } else {
            // Payment not yet reflected in snapshot: include it manually
            sorted + targetPayment
        }

        val principalPaid = relevantPayments
            .filter { it.type == "PRINCIPAL" }
            .sumOf { it.amount }
        return (loanAmount - principalPaid).coerceAtLeast(0.0)
    }

    fun generateAndSharePaymentReceiptPdf(
        context: Context,
        loan: LoanWithClient,
        payment: Payment,
        remainingPrincipal: Double,
        formatMoney: NumberFormat
    ) {
        try {
            val file = createPaymentReceiptPdfFile(
                context = context,
                loan = loan,
                payment = payment,
                remainingPrincipal = remainingPrincipal,
                formatMoney = formatMoney
            )

            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )

            val conceptLabel = resolvePaymentConcept(loan, payment, remainingPrincipal)
            val safeRemaining = remainingPrincipal.coerceAtLeast(0.0)

            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "Comprobante de Pago - ${loan.clientName}")
                putExtra(
                    Intent.EXTRA_TEXT,
                    "Adjunto comprobante de pago por ${formatMoney.format(payment.amount)} ($conceptLabel). Saldo restante del préstamo: ${formatMoney.format(safeRemaining)}."
                )
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }

            val chooser = Intent.createChooser(shareIntent, "Compartir Comprobante de Pago PDF")
            chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(chooser)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun createPaymentReceiptPdfFile(
        context: Context,
        loan: LoanWithClient,
        payment: Payment,
        remainingPrincipal: Double,
        formatMoney: NumberFormat
    ): File {
        val prefsHelper = PreferencesHelper(context)
        val companyTitle = prefsHelper.companyName.trim().ifBlank { "Damil Pre" }
        val companyNit = prefsHelper.companyNit.trim()
        val logoPath = prefsHelper.companyLogoPath.trim()
        val logoBitmap = loadLogoBitmap(logoPath)

        val pdfDocument = PdfDocument()
        val pageWidth = 595 // A4 width in pt
        val pageHeight = 842 // A4 height in pt

        val localeCo = Locale("es", "CO")
        val dateFormat = SimpleDateFormat("dd/MM/yyyy", localeCo)
        val paymentTimeFormat = SimpleDateFormat("dd/MM/yyyy hh:mm a", localeCo)

        val safeRemaining = remainingPrincipal.coerceAtLeast(0.0)
        val isPaidOff = safeRemaining <= 0.0
        val conceptText = resolvePaymentConcept(loan, payment, safeRemaining)

        val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 1).create()
        val safeTimestamp = payment.date
        val file = File(context.cacheDir, "Comprobante_Pago_${loan.loanId}_${payment.id}_$safeTimestamp.pdf")

        try {
            val page = pdfDocument.startPage(pageInfo)
            drawPaymentReceiptPage(
                canvas = page.canvas,
                pageWidth = pageWidth,
                pageHeight = pageHeight,
                context = context,
                loan = loan,
                payment = payment,
                remainingPrincipal = remainingPrincipal,
                formatMoney = formatMoney
            )
            pdfDocument.finishPage(page)

            FileOutputStream(file).use { outputStream ->
                pdfDocument.writeTo(outputStream)
            }
        } finally {
            pdfDocument.close()
        }
        return file
    }

    internal fun drawPaymentReceiptPage(
        canvas: Canvas,
        pageWidth: Int,
        pageHeight: Int,
        context: Context,
        loan: LoanWithClient,
        payment: Payment,
        remainingPrincipal: Double,
        formatMoney: NumberFormat
    ) {
        val prefsHelper = PreferencesHelper(context)
        val companyTitle = prefsHelper.companyName.trim().ifBlank { "Damil Pre" }
        val companyNit = prefsHelper.companyNit.trim()
        val logoPath = prefsHelper.companyLogoPath.trim()
        val logoBitmap = loadLogoBitmap(logoPath)

        val localeCo = Locale("es", "CO")
        val dateFormat = SimpleDateFormat("dd/MM/yyyy", localeCo)
        val paymentTimeFormat = SimpleDateFormat("dd/MM/yyyy hh:mm a", localeCo)

        val safeRemaining = remainingPrincipal.coerceAtLeast(0.0)
        val isPaidOff = safeRemaining <= 0.0
        val conceptText = resolvePaymentConcept(loan, payment, safeRemaining)

        val primaryColor = Color.rgb(21, 101, 192)
        val emeraldColor = Color.rgb(46, 125, 50)
        val tealColor = Color.rgb(0, 137, 123)
        val darkTextColor = Color.rgb(33, 33, 33)
        val lightGrayColor = Color.rgb(245, 247, 250)
        val borderColor = Color.rgb(220, 224, 230)

        val titlePaint = Paint().apply {
            color = primaryColor
            textSize = 17f
            isFakeBoldText = true
            isAntiAlias = true
        }

        val docTypePaint = Paint().apply {
            color = darkTextColor
            textSize = 11.5f
            isFakeBoldText = true
            isAntiAlias = true
        }

        val sectionTitlePaint = Paint().apply {
            color = primaryColor
            textSize = 11f
            isFakeBoldText = true
            isAntiAlias = true
        }

        val boldPaint = Paint().apply {
            color = darkTextColor
            textSize = 10.5f
            isFakeBoldText = true
            isAntiAlias = true
        }

        val regularPaint = Paint().apply {
            color = darkTextColor
            textSize = 10.5f
            isAntiAlias = true
        }

        val grayLabelPaint = Paint().apply {
            color = Color.rgb(110, 115, 125)
            textSize = 9.5f
            isAntiAlias = true
        }

        val fillPaint = Paint().apply {
            style = Paint.Style.FILL
            isAntiAlias = true
        }

        val strokePaint = Paint().apply {
            style = Paint.Style.STROKE
            strokeWidth = 1f
            color = borderColor
            isAntiAlias = true
        }

        var y = 32f

        // --- 1. COMPANY HEADER BANNER ---
        val headerHeight = if (companyNit.isNotBlank()) 82f else 68f
        fillPaint.color = Color.rgb(235, 243, 255)
        canvas.drawRoundRect(RectF(28f, y, pageWidth - 28f, y + headerHeight), 12f, 12f, fillPaint)

        var textStartX = 44f
        if (logoBitmap != null) {
            drawAspectFitLogo(
                canvas = canvas,
                bitmap = logoBitmap,
                boxLeft = 40f,
                boxTop = y + (headerHeight - 52f) / 2f,
                boxSize = 52f
            )
            textStartX = 104f
        }

        canvas.drawText(companyTitle.uppercase(Locale.getDefault()), textStartX, y + 26f, titlePaint)
        canvas.drawText("COMPROBANTE DE PAGO", textStartX, y + 44f, docTypePaint)
        if (companyNit.isNotBlank()) {
            canvas.drawText("NIT / ID: $companyNit", textStartX, y + 60f, grayLabelPaint)
        }

        val receiptCode = if (payment.id > 0) {
            "Recibo N° #${payment.id.toString().padStart(5, '0')}"
        } else {
            "Recibo N° #${(payment.date % 100000).toString().padStart(5, '0')}"
        }
        val receiptWidth = boldPaint.measureText(receiptCode)
        canvas.drawText(receiptCode, pageWidth - 44f - receiptWidth, y + 26f, boldPaint)

        val issuedText = "Expedido: ${paymentTimeFormat.format(Date())}"
        val issuedWidth = grayLabelPaint.measureText(issuedText)
        canvas.drawText(issuedText, pageWidth - 44f - issuedWidth, y + 43f, grayLabelPaint)

        val statusLabel = if (isPaidOff) "PRÉSTAMO SALDADO" else "ABONO REGISTRADO"
        val statusPaint = Paint().apply {
            color = if (isPaidOff) emeraldColor else primaryColor
            textSize = 9.5f
            isFakeBoldText = true
            isAntiAlias = true
        }
        val statusWidth = statusPaint.measureText(statusLabel)
        canvas.drawText(statusLabel, pageWidth - 44f - statusWidth, y + 60f, statusPaint)

        y += headerHeight + 18f

        // --- 2. HIGHLIGHTED PAYMENT AMOUNT CARD ---
        val amountCardColor = if (payment.type == "INTEREST") {
            Color.rgb(232, 245, 244)
        } else {
            Color.rgb(235, 248, 239)
        }
        val accentColor = if (payment.type == "INTEREST") tealColor else emeraldColor

        fillPaint.color = amountCardColor
        canvas.drawRoundRect(RectF(28f, y, pageWidth - 28f, y + 84f), 12f, 12f, fillPaint)
        val accentStroke = Paint(strokePaint).apply {
            color = accentColor
            strokeWidth = 1.2f
        }
        canvas.drawRoundRect(RectF(28f, y, pageWidth - 28f, y + 84f), 12f, 12f, accentStroke)

        val amountLabelPaint = Paint().apply {
            color = accentColor
            textSize = 10f
            isFakeBoldText = true
            isAntiAlias = true
        }
        val bigAmountPaint = Paint().apply {
            color = darkTextColor
            textSize = 26f
            isFakeBoldText = true
            isAntiAlias = true
        }
        val badgeText = when {
            payment.type == "INTEREST" -> "INTERÉS"
            isPaidOff -> "PAZ Y SALVO"
            else -> "CAPITAL"
        }

        canvas.drawText("MONTO RECIBIDO", 46f, y + 24f, amountLabelPaint)
        canvas.drawText(formatMoney.format(payment.amount), 46f, y + 58f, bigAmountPaint)

        val badgePaint = Paint().apply {
            color = accentColor
            textSize = 10f
            isFakeBoldText = true
            isAntiAlias = true
        }
        val badgeTextWidth = badgePaint.measureText(badgeText)
        val badgePadX = 12f
        val badgeRight = pageWidth - 46f
        val badgeLeft = badgeRight - badgeTextWidth - badgePadX * 2
        fillPaint.color = Color.WHITE
        canvas.drawRoundRect(RectF(badgeLeft, y + 28f, badgeRight, y + 54f), 13f, 13f, fillPaint)
        canvas.drawRoundRect(RectF(badgeLeft, y + 28f, badgeRight, y + 54f), 13f, 13f, accentStroke)
        canvas.drawText(badgeText, badgeLeft + badgePadX, y + 45f, badgePaint)

        y += 102f

        // --- 3. PAYMENT DETAILS & CLIENT INFORMATION ---
        val notesText = payment.notes.trim().ifBlank { "Sin observaciones adicionales" }
        val maxNotesWidth = pageWidth - 210f
        val noteLines = wrapText(notesText, regularPaint, maxNotesWidth)
        val detailsBoxHeight = 148f + ((noteLines.size - 1).coerceAtLeast(0) * 15f)

        fillPaint.color = lightGrayColor
        canvas.drawRoundRect(RectF(28f, y, pageWidth - 28f, y + detailsBoxHeight), 10f, 10f, fillPaint)
        canvas.drawRoundRect(RectF(28f, y, pageWidth - 28f, y + detailsBoxHeight), 10f, 10f, strokePaint)

        canvas.drawText("DETALLE DEL COMPROBANTE", 44f, y + 24f, sectionTitlePaint)
        canvas.drawLine(44f, y + 32f, pageWidth - 44f, y + 32f, strokePaint)

        val labelX = 44f
        val valueX = 185f
        var rowY = y + 52f

        canvas.drawText("Cliente:", labelX, rowY, grayLabelPaint)
        canvas.drawText(loan.clientName, valueX, rowY, boldPaint)
        rowY += 20f

        if (loan.clientPhone.isNotBlank()) {
            canvas.drawText("Teléfono:", labelX, rowY, grayLabelPaint)
            canvas.drawText(loan.clientPhone, valueX, rowY, regularPaint)
            rowY += 20f
        } else {
            canvas.drawText("Préstamo N°:", labelX, rowY, grayLabelPaint)
            canvas.drawText("#${loan.loanId}", valueX, rowY, regularPaint)
            rowY += 20f
        }

        canvas.drawText("Fecha del Pago:", labelX, rowY, grayLabelPaint)
        canvas.drawText(paymentTimeFormat.format(Date(payment.date)), valueX, rowY, boldPaint)
        rowY += 20f

        canvas.drawText("Concepto del Abono:", labelX, rowY, grayLabelPaint)
        canvas.drawText(conceptText, valueX, rowY, boldPaint)
        rowY += 20f

        canvas.drawText("Observaciones:", labelX, rowY, grayLabelPaint)
        noteLines.forEachIndexed { idx, line ->
            canvas.drawText(line, valueX, rowY + (idx * 15f), regularPaint)
        }

        y += detailsBoxHeight + 18f

        // --- 4. REMAINING LOAN BALANCE SUMMARY CARD ---
        val balanceBoxHeight = if (isPaidOff) 118f else 98f
        fillPaint.color = if (isPaidOff) Color.rgb(235, 248, 239) else Color.WHITE
        canvas.drawRoundRect(RectF(28f, y, pageWidth - 28f, y + balanceBoxHeight), 10f, 10f, fillPaint)
        val balanceStroke = Paint(strokePaint).apply {
            color = if (isPaidOff) emeraldColor else primaryColor
            strokeWidth = 1.2f
        }
        canvas.drawRoundRect(RectF(28f, y, pageWidth - 28f, y + balanceBoxHeight), 10f, 10f, balanceStroke)

        canvas.drawText("ESTADO ACTUAL DEL PRÉSTAMO #${loan.loanId}", 44f, y + 24f, sectionTitlePaint)
        canvas.drawLine(44f, y + 32f, pageWidth - 44f, y + 32f, strokePaint)

        val colHalf = (pageWidth - 88f) / 2f
        canvas.drawText("Monto Original:", 44f, y + 52f, grayLabelPaint)
        canvas.drawText(formatMoney.format(loan.amount), 44f, y + 68f, boldPaint)

        canvas.drawText("Saldo Restante del Préstamo:", 44f + colHalf, y + 52f, grayLabelPaint)
        val remainingPaint = Paint().apply {
            color = if (isPaidOff) emeraldColor else primaryColor
            textSize = 15f
            isFakeBoldText = true
            isAntiAlias = true
        }
        val remainingLabel = if (isPaidOff) {
            "${formatMoney.format(0.0)} (SALDADO)"
        } else {
            formatMoney.format(safeRemaining)
        }
        canvas.drawText(remainingLabel, 44f + colHalf, y + 70f, remainingPaint)

        if (isPaidOff) {
            val pazPaint = Paint().apply {
                color = emeraldColor
                textSize = 10f
                isFakeBoldText = true
                isAntiAlias = true
            }
            canvas.drawText(
                "PAZ Y SALVO: El capital de este préstamo ha sido pagado en su totalidad.",
                44f,
                y + 98f,
                pazPaint
            )
        } else {
            canvas.drawText(
                "Próxima fecha de cobro: ${dateFormat.format(Date(loan.nextPaymentDate))}  •  Tasa: ${loan.interestRate}% mensual",
                44f,
                y + 88f,
                grayLabelPaint
            )
        }

        y += balanceBoxHeight + 36f

        // --- 5. SIGNATURE / VERIFICATION AREA ---
        val sigLineWidth = 200f
        val leftSigX = 56f
        val rightSigX = pageWidth - 56f - sigLineWidth
        canvas.drawLine(leftSigX, y, leftSigX + sigLineWidth, y, strokePaint)
        canvas.drawLine(rightSigX, y, rightSigX + sigLineWidth, y, strokePaint)

        val sigLabelLeft = "Firma / Sello ($companyTitle)"
        val sigLabelRight = "Recibido por (${loan.clientName})"
        canvas.drawText(sigLabelLeft, leftSigX, y + 14f, grayLabelPaint)
        canvas.drawText(sigLabelRight, rightSigX, y + 14f, grayLabelPaint)

        // Footer
        drawFooter(canvas, pageWidth, pageHeight, 1, companyTitle, grayLabelPaint)
    }

    private fun resolvePaymentConcept(
        loan: LoanWithClient,
        payment: Payment,
        remainingPrincipal: Double
    ): String {
        return when {
            payment.type == "INTEREST" -> "Cobro de interés mensual (${loan.interestRate}%)"
            remainingPrincipal <= 0.0 -> "Cancelación total de capital (Préstamo saldado)"
            else -> "Abono parcial a capital del préstamo"
        }
    }

    fun generateAndShareInvoicePdf(
        context: Context,
        loan: LoanWithClient,
        payments: List<Payment>,
        formatMoney: NumberFormat
    ) {
        val prefsHelper = PreferencesHelper(context)
        val companyTitle = prefsHelper.companyName.trim().ifBlank { "Damil Pre" }
        val companyNit = prefsHelper.companyNit.trim()
        val logoPath = prefsHelper.companyLogoPath.trim()
        val logoBitmap = loadLogoBitmap(logoPath)

        val pdfDocument = PdfDocument()
        val pageWidth = 595 // A4 width in pt
        val pageHeight = 842 // A4 height in pt

        val dateFormat = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
        val timeFormat = SimpleDateFormat("dd/MM/yyyy hh:mm a", Locale.getDefault())

        val totalInterestPaid = payments.filter { it.type == "INTEREST" }.sumOf { it.amount }
        val totalPrincipalPaid = payments.filter { it.type == "PRINCIPAL" }.sumOf { it.amount }
        val remainingPrincipal = (loan.amount - totalPrincipalPaid).coerceAtLeast(0.0)

        var pageNumber = 1
        var pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
        var page = pdfDocument.startPage(pageInfo)
        var canvas = page.canvas

        val primaryColor = Color.rgb(21, 101, 192) // #1565C0
        val darkTextColor = Color.rgb(33, 33, 33)
        val lightGrayColor = Color.rgb(245, 247, 250)
        val borderColor = Color.rgb(220, 224, 230)

        val titlePaint = Paint().apply {
            color = primaryColor
            textSize = 16f
            isFakeBoldText = true
            isAntiAlias = true
        }

        val sectionTitlePaint = Paint().apply {
            color = primaryColor
            textSize = 12f
            isFakeBoldText = true
            isAntiAlias = true
        }

        val boldPaint = Paint().apply {
            color = darkTextColor
            textSize = 10f
            isFakeBoldText = true
            isAntiAlias = true
        }

        val regularPaint = Paint().apply {
            color = darkTextColor
            textSize = 10f
            isAntiAlias = true
        }

        val grayLabelPaint = Paint().apply {
            color = Color.rgb(120, 120, 120)
            textSize = 9f
            isAntiAlias = true
        }

        val fillPaint = Paint().apply {
            style = Paint.Style.FILL
            isAntiAlias = true
        }

        val strokePaint = Paint().apply {
            style = Paint.Style.STROKE
            strokeWidth = 1f
            color = borderColor
            isAntiAlias = true
        }

        var y = 30f

        // --- HEADER ---
        val headerHeight = if (companyNit.isNotBlank()) 72f else 65f
        fillPaint.color = Color.rgb(235, 243, 255)
        canvas.drawRoundRect(RectF(25f, y, pageWidth - 25f, y + headerHeight), 10f, 10f, fillPaint)

        var textStartX = 40f
        if (logoBitmap != null) {
            drawAspectFitLogo(
                canvas = canvas,
                bitmap = logoBitmap,
                boxLeft = 35f,
                boxTop = y + (headerHeight - 48f) / 2f,
                boxSize = 48f
            )
            textStartX = 92f
        }

        canvas.drawText(companyTitle.uppercase(Locale.getDefault()), textStartX, y + 24f, titlePaint)
        canvas.drawText("FACTURA Y ESTADO DE CUENTA", textStartX, y + 40f, boldPaint)
        if (companyNit.isNotBlank()) {
            canvas.drawText("NIT / ID: $companyNit", textStartX, y + 55f, grayLabelPaint)
        }

        val dateText = "Expedido: ${timeFormat.format(Date())}"
        val dateWidth = regularPaint.measureText(dateText)
        canvas.drawText(dateText, pageWidth - 40f - dateWidth, y + 25f, grayLabelPaint)

        val statusText = if (loan.status == "ACTIVE") "ESTADO: ACTIVO" else "ESTADO: SALDADO"
        val statusPaint = Paint().apply {
            color = if (loan.status == "ACTIVE") primaryColor else Color.rgb(46, 125, 50)
            textSize = 10f
            isFakeBoldText = true
            isAntiAlias = true
        }
        val statusWidth = statusPaint.measureText(statusText)
        canvas.drawText(statusText, pageWidth - 40f - statusWidth, y + 45f, statusPaint)

        y += (headerHeight + 15f)

        // --- TWO COLUMN BOXES: CLIENT & LOAN SUMMARY ---
        val colWidth = (pageWidth - 60f) / 2f

        // Left Box: Cliente
        fillPaint.color = lightGrayColor
        canvas.drawRoundRect(RectF(25f, y, 25f + colWidth, y + 105f), 8f, 8f, fillPaint)
        canvas.drawRoundRect(RectF(25f, y, 25f + colWidth, y + 105f), 8f, 8f, strokePaint)

        canvas.drawText("INFORMACIÓN DEL CLIENTE", 35f, y + 20f, sectionTitlePaint)
        canvas.drawText("Nombre:", 35f, y + 40f, grayLabelPaint)
        canvas.drawText(loan.clientName, 35f, y + 54f, boldPaint)

        canvas.drawText("Teléfono:", 35f, y + 70f, grayLabelPaint)
        canvas.drawText(loan.clientPhone.ifBlank { "No registrado" }, 35f, y + 84f, regularPaint)

        if (loan.clientEmail.isNotBlank()) {
            canvas.drawText("Email: ${loan.clientEmail}", 35f, y + 98f, grayLabelPaint)
        }

        // Right Box: Resumen Préstamo
        val rightX = 35f + colWidth
        canvas.drawRoundRect(RectF(rightX - 10f, y, pageWidth - 25f, y + 105f), 8f, 8f, fillPaint)
        canvas.drawRoundRect(RectF(rightX - 10f, y, pageWidth - 25f, y + 105f), 8f, 8f, strokePaint)

        canvas.drawText("RESUMEN DEL PRÉSTAMO", rightX, y + 20f, sectionTitlePaint)

        canvas.drawText("Monto Original:", rightX, y + 40f, grayLabelPaint)
        canvas.drawText(formatMoney.format(loan.amount), rightX + 90f, y + 40f, boldPaint)

        canvas.drawText("Tasa Interés:", rightX, y + 56f, grayLabelPaint)
        canvas.drawText("${loan.interestRate}% Mensual", rightX + 90f, y + 56f, regularPaint)

        canvas.drawText("Capital Saldo:", rightX, y + 72f, grayLabelPaint)
        canvas.drawText(formatMoney.format(remainingPrincipal), rightX + 90f, y + 72f, boldPaint)

        canvas.drawText("Abonos Capital:", rightX, y + 88f, grayLabelPaint)
        canvas.drawText(formatMoney.format(totalPrincipalPaid), rightX + 90f, y + 88f, regularPaint)

        y += 120f

        // --- SECOND ROW: DATES & INTEREST TOTALS ---
        fillPaint.color = lightGrayColor
        canvas.drawRoundRect(RectF(25f, y, pageWidth - 25f, y + 50f), 8f, 8f, fillPaint)
        canvas.drawRoundRect(RectF(25f, y, pageWidth - 25f, y + 50f), 8f, 8f, strokePaint)

        val col3Width = (pageWidth - 50f) / 3f
        canvas.drawText("Fecha Inicio:", 35f, y + 20f, grayLabelPaint)
        canvas.drawText(dateFormat.format(Date(loan.startDate)), 35f, y + 36f, boldPaint)

        canvas.drawText("Próximo Cobro:", 35f + col3Width, y + 20f, grayLabelPaint)
        canvas.drawText(dateFormat.format(Date(loan.nextPaymentDate)), 35f + col3Width, y + 36f, boldPaint)

        canvas.drawText("Total Intereses Pagados:", 35f + col3Width * 2, y + 20f, grayLabelPaint)
        canvas.drawText(formatMoney.format(totalInterestPaid), 35f + col3Width * 2, y + 36f, boldPaint)

        y += 65f

        // --- PAYMENT HISTORY TABLE HEADER ---
        canvas.drawText("HISTORIAL DE ABONOS Y COBROS (${payments.size})", 25f, y, sectionTitlePaint)
        y += 10f

        fillPaint.color = primaryColor
        canvas.drawRoundRect(RectF(25f, y, pageWidth - 25f, y + 24f), 4f, 4f, fillPaint)

        val tableHeaderPaint = Paint().apply {
            color = Color.WHITE
            textSize = 9.5f
            isFakeBoldText = true
            isAntiAlias = true
        }

        canvas.drawText("FECHA / HORA", 35f, y + 16f, tableHeaderPaint)
        canvas.drawText("TIPO CONCEPTO", 160f, y + 16f, tableHeaderPaint)
        canvas.drawText("VALOR RECAUDADO", 280f, y + 16f, tableHeaderPaint)
        canvas.drawText("NOTAS / OBSERVACIÓN", 410f, y + 16f, tableHeaderPaint)

        y += 28f

        if (payments.isEmpty()) {
            canvas.drawText("No hay cobros ni abonos registrados para este préstamo.", 35f, y + 18f, regularPaint)
            y += 30f
        } else {
            val paymentDateFormat = SimpleDateFormat("dd/MM/yyyy hh:mm a", Locale.getDefault())
            payments.forEachIndexed { index, p ->
                if (y > pageHeight - 60f) {
                    // Footer on old page
                    drawFooter(canvas, pageWidth, pageHeight, pageNumber, companyTitle, grayLabelPaint)
                    pdfDocument.finishPage(page)

                    pageNumber++
                    pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
                    page = pdfDocument.startPage(pageInfo)
                    canvas = page.canvas
                    y = 30f

                    // Repeat table header on new page
                    fillPaint.color = primaryColor
                    canvas.drawRoundRect(RectF(25f, y, pageWidth - 25f, y + 24f), 4f, 4f, fillPaint)
                    canvas.drawText("FECHA / HORA", 35f, y + 16f, tableHeaderPaint)
                    canvas.drawText("TIPO CONCEPTO", 160f, y + 16f, tableHeaderPaint)
                    canvas.drawText("VALOR RECAUDADO", 280f, y + 16f, tableHeaderPaint)
                    canvas.drawText("NOTAS / OBSERVACIÓN", 410f, y + 16f, tableHeaderPaint)
                    y += 28f
                }

                fillPaint.color = if (index % 2 == 0) Color.WHITE else Color.rgb(248, 250, 252)
                canvas.drawRect(RectF(25f, y - 4f, pageWidth - 25f, y + 20f), fillPaint)

                val conceptType = if (p.type == "INTEREST") "Cobro Interés" else "Abono Capital"
                val conceptColor = if (p.type == "INTEREST") Color.rgb(0, 137, 123) else Color.rgb(46, 125, 50)
                val typePaint = Paint().apply {
                    color = conceptColor
                    textSize = 9.5f
                    isFakeBoldText = true
                    isAntiAlias = true
                }

                canvas.drawText(paymentDateFormat.format(Date(p.date)), 35f, y + 12f, regularPaint)
                canvas.drawText(conceptType, 160f, y + 12f, typePaint)
                canvas.drawText(formatMoney.format(p.amount), 280f, y + 12f, boldPaint)

                val noteTruncated = if (p.notes.length > 28) p.notes.take(25) + "..." else p.notes
                canvas.drawText(noteTruncated.ifBlank { "-" }, 410f, y + 12f, regularPaint)

                canvas.drawLine(25f, y + 20f, pageWidth - 25f, y + 20f, strokePaint)
                y += 24f
            }
        }

        // Footer on last page
        drawFooter(canvas, pageWidth, pageHeight, pageNumber, companyTitle, grayLabelPaint)
        pdfDocument.finishPage(page)

        // Save PDF to cache and share via Intent
        try {
            val file = File(context.cacheDir, "Factura_Prestamo_${loan.loanId}.pdf")
            val outputStream = FileOutputStream(file)
            pdfDocument.writeTo(outputStream)
            pdfDocument.close()
            outputStream.close()

            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )

            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "Factura y Estado de Cuenta - ${loan.clientName}")
                putExtra(Intent.EXTRA_TEXT, "Adjunto la factura y estado de cuenta del préstamo correspondiente a ${loan.clientName}.")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }

            val chooser = Intent.createChooser(shareIntent, "Compartir Factura PDF")
            chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(chooser)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun loadLogoBitmap(logoPath: String): Bitmap? {
        if (logoPath.isBlank()) return null
        val logoFile = File(logoPath)
        if (!logoFile.exists()) return null
        return try {
            BitmapFactory.decodeFile(logoPath)
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    private fun drawAspectFitLogo(
        canvas: Canvas,
        bitmap: Bitmap,
        boxLeft: Float,
        boxTop: Float,
        boxSize: Float
    ) {
        val bw = bitmap.width.toFloat().coerceAtLeast(1f)
        val bh = bitmap.height.toFloat().coerceAtLeast(1f)
        val scale = minOf(boxSize / bw, boxSize / bh)
        val drawWidth = bw * scale
        val drawHeight = bh * scale
        val left = boxLeft + (boxSize - drawWidth) / 2f
        val top = boxTop + (boxSize - drawHeight) / 2f
        val dest = RectF(left, top, left + drawWidth, top + drawHeight)
        canvas.drawBitmap(bitmap, null, dest, Paint(Paint.FILTER_BITMAP_FLAG))
    }

    private fun wrapText(text: String, paint: Paint, maxWidth: Float): List<String> {
        if (text.isBlank()) return listOf("-")
        val words = text.split(" ")
        val lines = mutableListOf<String>()
        var currentLine = StringBuilder()

        for (word in words) {
            val candidate = if (currentLine.isEmpty()) word else "$currentLine $word"
            if (paint.measureText(candidate) <= maxWidth) {
                currentLine = StringBuilder(candidate)
            } else {
                if (currentLine.isNotEmpty()) {
                    lines.add(currentLine.toString())
                }
                currentLine = StringBuilder(word)
            }
        }
        if (currentLine.isNotEmpty()) {
            lines.add(currentLine.toString())
        }
        return lines.ifEmpty { listOf(text) }
    }

    private fun drawFooter(
        canvas: Canvas,
        pageWidth: Int,
        pageHeight: Int,
        pageNumber: Int,
        companyTitle: String,
        paint: Paint
    ) {
        val footerText = "$companyTitle • Comprobante interno de crédito • Página $pageNumber"
        val footerWidth = paint.measureText(footerText)
        canvas.drawText(footerText, (pageWidth - footerWidth) / 2f, pageHeight - 20f, paint)
    }
}
