package com.example.data.notification

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.data.database.AppDatabase
import com.example.data.preferences.PreferencesHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs

class LoanReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action == Intent.ACTION_BOOT_COMPLETED ||
            action == LoanReminderScheduler.ACTION_DAILY_PAYMENT_CHECK
        ) {
            val pendingResult = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val db = AppDatabase.getDatabase(context)
                    val loans = db.loanDao().getLoansWithClient().first()
                    val payments = db.paymentDao().getAllPayments().first()
                    LoanReminderScheduler.syncAllReminders(context, loans, payments)
                    if (PreferencesHelper(context).isNotificationsEnabled && canPostNotifications(context)) {
                        LoanReminderScheduler.checkAndNotifyNow(
                            context = context,
                            loans = loans,
                            payments = payments,
                            force = false
                        )
                    }
                } finally {
                    pendingResult.finish()
                }
            }
            return
        }

        val prefs = PreferencesHelper(context)
        if (!prefs.isNotificationsEnabled || !canPostNotifications(context)) {
            return
        }

        val loanId = intent.getIntExtra(LoanReminderScheduler.EXTRA_LOAN_ID, -1)
        if (loanId < 0) return

        val clientName = intent.getStringExtra(LoanReminderScheduler.EXTRA_CLIENT_NAME) ?: "Cliente"
        val amount = intent.getDoubleExtra(LoanReminderScheduler.EXTRA_AMOUNT, 0.0)
        val interestAmount = intent.getDoubleExtra(LoanReminderScheduler.EXTRA_INTEREST_AMOUNT, 0.0)
        val daysDiff = intent.getIntExtra(LoanReminderScheduler.EXTRA_DAYS_DIFF, 0)
        val alertTypeName = intent.getStringExtra(LoanReminderScheduler.EXTRA_ALERT_TYPE)
        val urgency = runCatching {
            if (alertTypeName != null) PaymentAlertUrgency.valueOf(alertTypeName) else PaymentAlertUrgency.UPCOMING
        }.getOrDefault(PaymentAlertUrgency.UPCOMING)

        if (urgency == PaymentAlertUrgency.OVERDUE && !prefs.notifyOverdueLoans) {
            return
        }

        showPaymentAlertNotification(
            context = context,
            loanId = loanId,
            clientName = clientName,
            amount = amount,
            expectedInterest = interestAmount,
            urgency = urgency,
            daysDiff = daysDiff
        )
    }

    companion object {
        const val CHANNEL_UPCOMING = "loan_reminders"
        const val CHANNEL_OVERDUE = "loan_overdue_alerts"
        const val SUMMARY_NOTIFICATION_ID = 999_001
        const val EXTRA_OPEN_TAB = "open_tab"
        const val TAB_LOANS = "loans"

        private val localeCo: Locale = Locale.Builder().setLanguage("es").setRegion("CO").build()

        private fun formatCurrency(value: Double): String {
            return NumberFormat.getCurrencyInstance(localeCo).apply {
                maximumFractionDigits = 0
            }.format(value)
        }

        fun canPostNotifications(context: Context): Boolean {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
            } else {
                true
            }
        }

        fun showPaymentAlertNotification(context: Context, alert: PaymentAlertItem) {
            showPaymentAlertNotification(
                context = context,
                loanId = alert.loan.loanId,
                clientName = alert.loan.clientName,
                amount = alert.loan.amount,
                expectedInterest = alert.expectedInterest,
                urgency = alert.urgency,
                daysDiff = alert.daysDiff
            )
        }

        fun showPaymentAlertNotification(
            context: Context,
            loanId: Int,
            clientName: String,
            amount: Double,
            expectedInterest: Double,
            urgency: PaymentAlertUrgency,
            daysDiff: Int
        ) {
            createNotificationChannels(context)

            val amountStr = formatCurrency(amount)
            val interestStr = formatCurrency(expectedInterest)
            val absDays = abs(daysDiff)

            val (channelId, title, shortText, bigText) = when (urgency) {
                PaymentAlertUrgency.OVERDUE -> {
                    val dayWord = if (absDays == 1) "día" else "días"
                    Quad(
                        CHANNEL_OVERDUE,
                        "Pago Vencido: $clientName",
                        "Vencido hace $absDays $dayWord • Interés: $interestStr",
                        "El préstamo de $clientName por $amountStr tiene un pago vencido hace $absDays $dayWord. Interés esperado del periodo: $interestStr."
                    )
                }
                PaymentAlertUrgency.DUE_TODAY -> Quad(
                    CHANNEL_UPCOMING,
                    "Cobro Hoy: $clientName",
                    "Hoy vence el cobro • Interés: $interestStr",
                    "Hoy es la fecha de cobro de $clientName (capital: $amountStr). Interés esperado del periodo: $interestStr."
                )
                PaymentAlertUrgency.UPCOMING -> {
                    val dayWord = if (absDays == 1) "día" else "días"
                    Quad(
                        CHANNEL_UPCOMING,
                        "Próximo Cobro: $clientName",
                        "Vence en $absDays $dayWord • Interés: $interestStr",
                        "El cobro de $clientName vence en $absDays $dayWord. Capital del préstamo: $amountStr • Interés esperado: $interestStr."
                    )
                }
            }

            val notificationIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(EXTRA_OPEN_TAB, TAB_LOANS)
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                loanId,
                notificationIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val smallIcon = if (urgency == PaymentAlertUrgency.OVERDUE) {
                android.R.drawable.stat_notify_error
            } else {
                android.R.drawable.ic_dialog_info
            }

            val notification = NotificationCompat.Builder(context, channelId)
                .setSmallIcon(smallIcon)
                .setContentTitle(title)
                .setContentText(shortText)
                .setStyle(NotificationCompat.BigTextStyle().bigText(bigText))
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(pendingIntent)
                .setAutoCancel(true)
                .build()

            try {
                val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                notificationManager.notify(loanId, notification)
            } catch (_: SecurityException) {
            }
        }

        fun showSummaryNotification(context: Context, alerts: List<PaymentAlertItem>) {
            if (alerts.isEmpty()) return
            createNotificationChannels(context)

            val overdueCount = alerts.count { it.urgency == PaymentAlertUrgency.OVERDUE }
            val dueTodayCount = alerts.count { it.urgency == PaymentAlertUrgency.DUE_TODAY }
            val upcomingCount = alerts.count { it.urgency == PaymentAlertUrgency.UPCOMING }

            val parts = buildList {
                if (overdueCount > 0) add("$overdueCount vencido(s)")
                if (dueTodayCount > 0) add("$dueTodayCount para hoy")
                if (upcomingCount > 0) add("$upcomingCount próximo(s)")
            }

            val summaryText = "Tienes ${alerts.size} alertas de cobro: ${parts.joinToString(", ")}."
            val channelId = if (overdueCount > 0) CHANNEL_OVERDUE else CHANNEL_UPCOMING

            val notificationIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(EXTRA_OPEN_TAB, TAB_LOANS)
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                SUMMARY_NOTIFICATION_ID,
                notificationIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val notification = NotificationCompat.Builder(context, channelId)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("Resumen de Cobros Pendientes")
                .setContentText(summaryText)
                .setStyle(NotificationCompat.BigTextStyle().bigText(summaryText))
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(pendingIntent)
                .setAutoCancel(true)
                .build()

            try {
                val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                notificationManager.notify(SUMMARY_NOTIFICATION_ID, notification)
            } catch (_: SecurityException) {
            }
        }

        fun createNotificationChannels(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val notificationManager =
                    context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

                val upcomingChannel = NotificationChannel(
                    CHANNEL_UPCOMING,
                    "Recordatorios de Préstamos",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Notificaciones para alertar sobre próximos cobros y cobros del día"
                }

                val overdueChannel = NotificationChannel(
                    CHANNEL_OVERDUE,
                    "Alertas de Pagos Vencidos",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Alertas prioritarias para préstamos con fechas de pago vencidas"
                }

                notificationManager.createNotificationChannel(upcomingChannel)
                notificationManager.createNotificationChannel(overdueChannel)
            }
        }

        private data class Quad(
            val first: String,
            val second: String,
            val third: String,
            val fourth: String
        )
    }
}
