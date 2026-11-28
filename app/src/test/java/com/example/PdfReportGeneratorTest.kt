package com.example

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import com.example.data.model.LoanWithClient
import com.example.data.model.Payment
import com.example.data.preferences.PreferencesHelper
import com.example.data.util.PdfReportGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class PdfReportGeneratorTest {

    private val localeCo = Locale.Builder().setLanguage("es").setRegion("CO").build()
    private val formatMoney = NumberFormat.getCurrencyInstance(localeCo).apply {
        maximumFractionDigits = 0
    }

    private class RecordingCanvas(bitmap: Bitmap) : Canvas(bitmap) {
        val drawnTexts = mutableListOf<String>()
        var drawnBitmapsCount = 0

        override fun drawText(text: String, x: Float, y: Float, paint: Paint) {
            drawnTexts.add(text)
            super.drawText(text, x, y, paint)
        }

        override fun drawBitmap(bitmap: Bitmap, src: Rect?, dst: RectF, paint: Paint?) {
            drawnBitmapsCount++
            super.drawBitmap(bitmap, src, dst, paint)
        }
    }

    private fun sampleLoan(status: String = "ACTIVE") = LoanWithClient(
        loanId = 42,
        clientId = 7,
        clientName = "María Camila Restrepo",
        clientPhone = "3001234567",
        clientEmail = "camila@email.com",
        amount = 1_000_000.0,
        interestRate = 5.0,
        startDate = 1_700_000_000_000L,
        nextPaymentDate = 1_702_592_000_000L,
        status = status,
        notes = "Préstamo comercial",
        notificationDaysBefore = 3,
        createdAt = 1_700_000_000_000L
    )

    @Test
    fun calculateRemainingPrincipalAfterPayment_tracksBalanceChronologically() {
        val p1 = Payment(id = 1, loanId = 42, amount = 50_000.0, type = "INTEREST", date = 1_000L)
        val p2 = Payment(id = 2, loanId = 42, amount = 300_000.0, type = "PRINCIPAL", date = 2_000L)
        val p3 = Payment(id = 3, loanId = 42, amount = 35_000.0, type = "INTEREST", date = 3_000L)
        val p4 = Payment(id = 4, loanId = 42, amount = 700_000.0, type = "PRINCIPAL", date = 4_000L)

        // DAO returns DESC order
        val allPaymentsDesc = listOf(p4, p3, p2, p1)

        assertEquals(
            1_000_000.0,
            PdfReportGenerator.calculateRemainingPrincipalAfterPayment(1_000_000.0, allPaymentsDesc, p1),
            0.01
        )
        assertEquals(
            700_000.0,
            PdfReportGenerator.calculateRemainingPrincipalAfterPayment(1_000_000.0, allPaymentsDesc, p2),
            0.01
        )
        assertEquals(
            700_000.0,
            PdfReportGenerator.calculateRemainingPrincipalAfterPayment(1_000_000.0, allPaymentsDesc, p3),
            0.01
        )
        assertEquals(
            0.0,
            PdfReportGenerator.calculateRemainingPrincipalAfterPayment(1_000_000.0, allPaymentsDesc, p4),
            0.01
        )
    }

    @Test
    fun drawPaymentReceiptPage_rendersCompanyLogoNitAmountDateConceptAndRemainingBalance() {
        val context = RuntimeEnvironment.getApplication()
        val prefs = PreferencesHelper(context)

        val logoFile = File(context.filesDir, "test_company_logo.png")
        val logoBitmap = Bitmap.createBitmap(120, 60, Bitmap.Config.ARGB_8888)
        FileOutputStream(logoFile).use { out ->
            logoBitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }

        prefs.companyName = "Inversiones El Trébol S.A.S."
        prefs.companyNit = "900.123.456-7"
        prefs.companyLogoPath = logoFile.absolutePath

        val paymentDate = 1_710_000_000_000L
        val expectedDate = SimpleDateFormat("dd/MM/yyyy hh:mm a", localeCo).format(Date(paymentDate))
        val payment = Payment(
            id = 15,
            loanId = 42,
            amount = 250_000.0,
            type = "PRINCIPAL",
            date = paymentDate,
            notes = "Abono parcial en efectivo por ventanilla"
        )

        val surfaceBitmap = Bitmap.createBitmap(595, 842, Bitmap.Config.ARGB_8888)
        val canvas = RecordingCanvas(surfaceBitmap)

        PdfReportGenerator.drawPaymentReceiptPage(
            canvas = canvas,
            pageWidth = 595,
            pageHeight = 842,
            context = context,
            loan = sampleLoan(),
            payment = payment,
            remainingPrincipal = 750_000.0,
            formatMoney = formatMoney
        )

        val allText = canvas.drawnTexts.joinToString("\n")
        assertTrue("Expected logo to be drawn", canvas.drawnBitmapsCount == 1)
        assertTrue(allText.contains("INVERSIONES EL TRÉBOL S.A.S."))
        assertTrue(allText.contains("NIT / ID: 900.123.456-7"))
        assertTrue(allText.contains("COMPROBANTE DE PAGO"))
        assertTrue(allText.contains(formatMoney.format(250_000.0)))
        assertTrue(allText.contains(expectedDate))
        assertTrue(allText.contains("Abono parcial a capital del préstamo"))
        assertTrue(allText.contains(formatMoney.format(750_000.0)))

        logoFile.delete()
    }

    @Test
    fun drawPaymentReceiptPage_rendersFallbackNameWithoutNitOrLogoAndMarksPaidOff() {
        val context = RuntimeEnvironment.getApplication()
        val prefs = PreferencesHelper(context)
        prefs.companyName = ""
        prefs.companyNit = ""
        prefs.companyLogoPath = ""

        val payment = Payment(
            id = 20,
            loanId = 42,
            amount = 1_000_000.0,
            type = "PRINCIPAL",
            date = 1_715_000_000_000L,
            notes = "Liquidación total"
        )

        val surfaceBitmap = Bitmap.createBitmap(595, 842, Bitmap.Config.ARGB_8888)
        val canvas = RecordingCanvas(surfaceBitmap)

        PdfReportGenerator.drawPaymentReceiptPage(
            canvas = canvas,
            pageWidth = 595,
            pageHeight = 842,
            context = context,
            loan = sampleLoan(status = "PAID"),
            payment = payment,
            remainingPrincipal = 0.0,
            formatMoney = formatMoney
        )

        val allText = canvas.drawnTexts.joinToString("\n")
        assertEquals(0, canvas.drawnBitmapsCount)
        assertFalse(allText.contains("NIT / ID:"))
        assertTrue(allText.contains("DAMIL PRE"))
        assertTrue(allText.contains("Cancelación total de capital (Préstamo saldado)"))
        assertTrue(allText.contains("SALDADO"))
        assertTrue(allText.contains("PAZ Y SALVO"))
    }
}
