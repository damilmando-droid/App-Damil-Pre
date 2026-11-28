package com.example.data.notification

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.example.data.model.LoanWithClient
import com.example.data.model.Payment
import com.example.data.preferences.PreferencesHelper
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

enum class PaymentAlertUrgency {
    OVERDUE,
    DUE_TODAY,
    UPCOMING
}

data class PaymentAlertItem(
    val loan: LoanWithClient,
    val urgency: PaymentAlertUrgency,
    val daysDiff: Int,
    val expectedInterest: Double
)

object LoanReminderScheduler {
    const val ACTION_PAYMENT_REMINDER = "com.example.ACTION_PAYMENT_REMINDER"
    const val ACTION_DAILY_PAYMENT_CHECK = "com.example.ACTION_DAILY_PAYMENT_CHECK"

    const val EXTRA_LOAN_ID = "loanId"
    const val EXTRA_CLIENT_NAME = "clientName"
    const val EXTRA_AMOUNT = "amount"
    const val EXTRA_INTEREST_AMOUNT = "interestAmount"
    const val EXTRA_ALERT_TYPE = "alertType"
    const val EXTRA_DAYS_DIFF = "daysDiff"

    private const val DAILY_CHECK_REQUEST_CODE = 900_001
    private const val REQUEST_CODE_OFFSET_DUE_TODAY = 100_000
    private const val REQUEST_CODE_OFFSET_OVERDUE = 200_000
    private const val MILLIS_PER_DAY = 86_400_000.0
    private const val MAX_INDIVIDUAL_NOTIFICATIONS = 5

    fun evaluateAlerts(
        loans: List<LoanWithClient>,
        payments: List<Payment> = emptyList(),
        nowMillis: Long = System.currentTimeMillis(),
        includeOverdue: Boolean = true
    ): List<PaymentAlertItem> {
        val todayStart = startOfDayMillis(nowMillis)
        val principalPaidByLoan = computePrincipalPaidByLoan(payments)

        return loans
            .asSequence()
            .filter { it.status == "ACTIVE" }
            .mapNotNull { loan ->
                val dueDayStart = startOfDayMillis(loan.nextPaymentDate)
                val daysDiff = Math.round((dueDayStart - todayStart) / MILLIS_PER_DAY).toInt()
                val urgency = when {
                    daysDiff < 0 -> if (includeOverdue) PaymentAlertUrgency.OVERDUE else null
                    daysDiff == 0 -> PaymentAlertUrgency.DUE_TODAY
                    daysDiff in 1..loan.notificationDaysBefore.coerceAtLeast(0) -> PaymentAlertUrgency.UPCOMING
                    else -> null
                } ?: return@mapNotNull null

                val remainingPrincipal = (loan.amount - (principalPaidByLoan[loan.loanId] ?: 0.0)).coerceAtLeast(0.0)
                val expectedInterest = remainingPrincipal * (loan.interestRate / 100.0)
                PaymentAlertItem(
                    loan = loan,
                    urgency = urgency,
                    daysDiff = daysDiff,
                    expectedInterest = expectedInterest
                )
            }
            .sortedWith(
                compareBy<PaymentAlertItem> { it.urgency.ordinal }
                    .thenBy { it.daysDiff }
                    .thenBy { it.loan.clientName.lowercase(Locale.getDefault()) }
            )
            .toList()
    }

    fun scheduleReminder(
        context: Context,
        loan: LoanWithClient,
        principalPaid: Double = 0.0
    ) {
        val prefs = PreferencesHelper(context)
        cancelReminder(context, loan.loanId)

        if (!prefs.isNotificationsEnabled || loan.status != "ACTIVE") {
            return
        }

        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val now = System.currentTimeMillis()
        val reminderHour = prefs.reminderHour
        val remainingPrincipal = (loan.amount - principalPaid).coerceAtLeast(0.0)
        val expectedInterest = remainingPrincipal * (loan.interestRate / 100.0)

        // 1. Upcoming reminder (nextPaymentDate - notificationDaysBefore)
        if (loan.notificationDaysBefore > 0) {
            val upcomingCal = buildAlarmCalendar(
                baseDateMillis = loan.nextPaymentDate,
                dayOffset = -loan.notificationDaysBefore,
                hourOfDay = reminderHour
            )
            if (upcomingCal.timeInMillis > now) {
                scheduleSingleAlarm(
                    context = context,
                    alarmManager = alarmManager,
                    requestCode = loan.loanId,
                    triggerAtMillis = upcomingCal.timeInMillis,
                    loan = loan,
                    remainingPrincipal = remainingPrincipal,
                    expectedInterest = expectedInterest,
                    urgency = PaymentAlertUrgency.UPCOMING,
                    daysDiff = loan.notificationDaysBefore
                )
            }
        }

        // 2. Due-today reminder (on nextPaymentDate)
        val dueTodayCal = buildAlarmCalendar(
            baseDateMillis = loan.nextPaymentDate,
            dayOffset = 0,
            hourOfDay = reminderHour
        )
        if (dueTodayCal.timeInMillis > now) {
            scheduleSingleAlarm(
                context = context,
                alarmManager = alarmManager,
                requestCode = REQUEST_CODE_OFFSET_DUE_TODAY + loan.loanId,
                triggerAtMillis = dueTodayCal.timeInMillis,
                loan = loan,
                remainingPrincipal = remainingPrincipal,
                expectedInterest = expectedInterest,
                urgency = PaymentAlertUrgency.DUE_TODAY,
                daysDiff = 0
            )
        }

        // 3. First overdue reminder (nextPaymentDate + 1 day)
        if (prefs.notifyOverdueLoans) {
            val overdueCal = buildAlarmCalendar(
                baseDateMillis = loan.nextPaymentDate,
                dayOffset = 1,
                hourOfDay = reminderHour
            )
            if (overdueCal.timeInMillis > now) {
                scheduleSingleAlarm(
                    context = context,
                    alarmManager = alarmManager,
                    requestCode = REQUEST_CODE_OFFSET_OVERDUE + loan.loanId,
                    triggerAtMillis = overdueCal.timeInMillis,
                    loan = loan,
                    remainingPrincipal = remainingPrincipal,
                    expectedInterest = expectedInterest,
                    urgency = PaymentAlertUrgency.OVERDUE,
                    daysDiff = -1
                )
            }
        }
    }

    fun cancelReminder(context: Context, loanId: Int) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val requestCodes = listOf(
            loanId,
            REQUEST_CODE_OFFSET_DUE_TODAY + loanId,
            REQUEST_CODE_OFFSET_OVERDUE + loanId
        )
        requestCodes.forEach { code ->
            val intent = Intent(context, LoanReminderReceiver::class.java).apply {
                action = ACTION_PAYMENT_REMINDER
            }
            val pendingIntent = PendingIntent.getBroadcast(
                context,
                code,
                intent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            )
            if (pendingIntent != null) {
                alarmManager.cancel(pendingIntent)
                pendingIntent.cancel()
            }
        }
    }

    fun scheduleDailyPortfolioCheck(context: Context) {
        val prefs = PreferencesHelper(context)
        if (!prefs.isNotificationsEnabled) {
            cancelDailyPortfolioCheck(context)
            return
        }

        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(context, LoanReminderReceiver::class.java).apply {
            action = ACTION_DAILY_PAYMENT_CHECK
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            DAILY_CHECK_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, prefs.reminderHour)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }

        try {
            alarmManager.setInexactRepeating(
                AlarmManager.RTC_WAKEUP,
                cal.timeInMillis,
                AlarmManager.INTERVAL_DAY,
                pendingIntent
            )
        } catch (_: SecurityException) {
        }
    }

    fun cancelDailyPortfolioCheck(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(context, LoanReminderReceiver::class.java).apply {
            action = ACTION_DAILY_PAYMENT_CHECK
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            DAILY_CHECK_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pendingIntent != null) {
            alarmManager.cancel(pendingIntent)
            pendingIntent.cancel()
        }
    }

    fun syncAllReminders(
        context: Context,
        loans: List<LoanWithClient>,
        payments: List<Payment> = emptyList()
    ) {
        val prefs = PreferencesHelper(context)
        if (!prefs.isNotificationsEnabled) {
            loans.forEach { cancelReminder(context, it.loanId) }
            cancelDailyPortfolioCheck(context)
            return
        }

        val principalPaidByLoan = computePrincipalPaidByLoan(payments)
        loans.forEach { loan ->
            if (loan.status == "ACTIVE") {
                scheduleReminder(context, loan, principalPaidByLoan[loan.loanId] ?: 0.0)
            } else {
                cancelReminder(context, loan.loanId)
            }
        }
        scheduleDailyPortfolioCheck(context)
    }

    fun checkAndNotifyNow(
        context: Context,
        loans: List<LoanWithClient>,
        payments: List<Payment> = emptyList(),
        force: Boolean = false,
        nowMillis: Long = System.currentTimeMillis()
    ): Int {
        val prefs = PreferencesHelper(context)
        if (!force && !prefs.isNotificationsEnabled) {
            return 0
        }

        val todayKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(nowMillis))
        if (!force && prefs.lastDailyCheckDate == todayKey) {
            return 0
        }

        val principalPaidByLoan = computePrincipalPaidByLoan(payments)
        val alerts = evaluateAlerts(
            loans = loans,
            payments = payments,
            nowMillis = nowMillis,
            includeOverdue = prefs.notifyOverdueLoans
        )

        if (!force) {
            prefs.lastDailyCheckDate = todayKey
        }

        if (alerts.isEmpty()) {
            return 0
        }

        alerts.take(MAX_INDIVIDUAL_NOTIFICATIONS).forEach { alert ->
            val remainingPrincipal = (alert.loan.amount - (principalPaidByLoan[alert.loan.loanId] ?: 0.0)).coerceAtLeast(0.0)
            LoanReminderReceiver.showPaymentAlertNotification(
                context = context,
                loanId = alert.loan.loanId,
                clientName = alert.loan.clientName,
                amount = remainingPrincipal,
                expectedInterest = alert.expectedInterest,
                urgency = alert.urgency,
                daysDiff = alert.daysDiff
            )
        }

        if (alerts.size > 1) {
            LoanReminderReceiver.showSummaryNotification(context, alerts)
        }

        return alerts.size
    }

    private fun computePrincipalPaidByLoan(payments: List<Payment>): Map<Int, Double> {
        return payments
            .filter { it.type == "PRINCIPAL" }
            .groupBy { it.loanId }
            .mapValues { (_, list) -> list.sumOf { it.amount } }
    }

    private fun scheduleSingleAlarm(
        context: Context,
        alarmManager: AlarmManager,
        requestCode: Int,
        triggerAtMillis: Long,
        loan: LoanWithClient,
        remainingPrincipal: Double,
        expectedInterest: Double,
        urgency: PaymentAlertUrgency,
        daysDiff: Int
    ) {
        val intent = Intent(context, LoanReminderReceiver::class.java).apply {
            action = ACTION_PAYMENT_REMINDER
            putExtra(EXTRA_LOAN_ID, loan.loanId)
            putExtra(EXTRA_CLIENT_NAME, loan.clientName)
            putExtra(EXTRA_AMOUNT, remainingPrincipal)
            putExtra(EXTRA_INTEREST_AMOUNT, expectedInterest)
            putExtra(EXTRA_ALERT_TYPE, urgency.name)
            putExtra(EXTRA_DAYS_DIFF, daysDiff)
        }

        val pendingIntent = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        try {
            alarmManager.set(
                AlarmManager.RTC_WAKEUP,
                triggerAtMillis,
                pendingIntent
            )
        } catch (_: SecurityException) {
        }
    }

    private fun buildAlarmCalendar(
        baseDateMillis: Long,
        dayOffset: Int,
        hourOfDay: Int
    ): Calendar {
        return Calendar.getInstance().apply {
            timeInMillis = baseDateMillis
            add(Calendar.DAY_OF_YEAR, dayOffset)
            set(Calendar.HOUR_OF_DAY, hourOfDay.coerceIn(0, 23))
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
    }

    private fun startOfDayMillis(timeMillis: Long): Long {
        return Calendar.getInstance().apply {
            timeInMillis = timeMillis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }
}
