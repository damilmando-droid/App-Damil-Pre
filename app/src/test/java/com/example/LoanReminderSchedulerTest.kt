package com.example

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.LoanWithClient
import com.example.data.notification.LoanReminderReceiver
import com.example.data.notification.LoanReminderScheduler
import com.example.data.notification.PaymentAlertUrgency
import com.example.data.preferences.PreferencesHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LoanReminderSchedulerTest {

    private lateinit var context: Context
    private lateinit var prefsHelper: PreferencesHelper
    private lateinit var notificationManager: NotificationManager

    @Before
    fun setup() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        context = app
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        prefsHelper = PreferencesHelper(context).apply {
            isNotificationsEnabled = true
            notifyOverdueLoans = true
            reminderHour = 9
            lastDailyCheckDate = ""
        }
        notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.cancelAll()
    }

    private fun dayOffsetMillis(baseMillis: Long, offsetDays: Int): Long {
        return Calendar.getInstance().apply {
            timeInMillis = baseMillis
            set(Calendar.HOUR_OF_DAY, 10)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.DAY_OF_YEAR, offsetDays)
        }.timeInMillis
    }

    private fun sampleLoan(
        loanId: Int,
        clientName: String,
        nextPaymentDate: Long,
        status: String = "ACTIVE",
        notificationDaysBefore: Int = 3,
        amount: Double = 100_000.0,
        interestRate: Double = 10.0
    ) = LoanWithClient(
        loanId = loanId,
        clientId = loanId,
        clientName = clientName,
        clientPhone = "3001234567",
        amount = amount,
        interestRate = interestRate,
        startDate = nextPaymentDate - 30L * 86_400_000L,
        nextPaymentDate = nextPaymentDate,
        status = status,
        notes = "",
        notificationDaysBefore = notificationDaysBefore,
        createdAt = nextPaymentDate - 30L * 86_400_000L
    )

    @Test
    fun evaluateAlerts_classifiesOverdueDueTodayAndUpcomingAndFiltersOthers() {
        val now = Calendar.getInstance().apply {
            set(2026, Calendar.JUNE, 15, 11, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val loans = listOf(
            sampleLoan(1, "Carlos Mora", dayOffsetMillis(now, -2), status = "ACTIVE"),
            sampleLoan(2, "Laura Hoy", dayOffsetMillis(now, 0), status = "ACTIVE"),
            sampleLoan(3, "Sofía Próxima", dayOffsetMillis(now, 2), status = "ACTIVE", notificationDaysBefore = 3),
            sampleLoan(4, "Pedro Lejano", dayOffsetMillis(now, 6), status = "ACTIVE", notificationDaysBefore = 3),
            sampleLoan(5, "Ana Pagada", dayOffsetMillis(now, -5), status = "PAID")
        )

        val alerts = LoanReminderScheduler.evaluateAlerts(loans, nowMillis = now, includeOverdue = true)

        assertEquals(3, alerts.size)
        assertEquals(PaymentAlertUrgency.OVERDUE, alerts[0].urgency)
        assertEquals(1, alerts[0].loan.loanId)
        assertEquals(-2, alerts[0].daysDiff)
        assertEquals(10_000.0, alerts[0].expectedInterest, 0.01)

        assertEquals(PaymentAlertUrgency.DUE_TODAY, alerts[1].urgency)
        assertEquals(2, alerts[1].loan.loanId)

        assertEquals(PaymentAlertUrgency.UPCOMING, alerts[2].urgency)
        assertEquals(3, alerts[2].loan.loanId)
        assertEquals(2, alerts[2].daysDiff)

        val withoutOverdue = LoanReminderScheduler.evaluateAlerts(loans, nowMillis = now, includeOverdue = false)
        assertEquals(2, withoutOverdue.size)
        assertTrue(withoutOverdue.none { it.urgency == PaymentAlertUrgency.OVERDUE })
    }

    @Test
    fun checkAndNotifyNow_postsNotificationsOncePerDayUnlessForced() {
        val now = Calendar.getInstance().apply {
            set(2026, Calendar.JUNE, 15, 11, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val loans = listOf(
            sampleLoan(10, "María Vencida", dayOffsetMillis(now, -3)),
            sampleLoan(11, "Juan Próximo", dayOffsetMillis(now, 1), notificationDaysBefore = 3)
        )

        val firstCount = LoanReminderScheduler.checkAndNotifyNow(
            context = context,
            loans = loans,
            force = false,
            nowMillis = now
        )
        assertEquals(2, firstCount)

        val shadowNm = shadowOf(notificationManager)
        // 2 individual alerts + 1 summary notification
        assertEquals(3, shadowNm.allNotifications.size)

        val overdueShadow = shadowOf(shadowNm.getNotification(10))
        assertTrue(overdueShadow.contentTitle.toString().contains("Pago Vencido"))
        assertTrue(overdueShadow.contentTitle.toString().contains("María Vencida"))

        val contentIntent = shadowNm.getNotification(10).contentIntent
        assertNotNull(contentIntent)
        val launchedIntent = shadowOf(contentIntent).savedIntent
        assertEquals(LoanReminderReceiver.TAB_LOANS, launchedIntent.getStringExtra(LoanReminderReceiver.EXTRA_OPEN_TAB))

        // Second non-forced check same day should deduplicate
        notificationManager.cancelAll()
        val secondCount = LoanReminderScheduler.checkAndNotifyNow(
            context = context,
            loans = loans,
            force = false,
            nowMillis = now
        )
        assertEquals(0, secondCount)
        assertEquals(0, shadowNm.allNotifications.size)

        // Forced manual check should fire again
        val forcedCount = LoanReminderScheduler.checkAndNotifyNow(
            context = context,
            loans = loans,
            force = true,
            nowMillis = now
        )
        assertEquals(2, forcedCount)
        assertEquals(3, shadowNm.allNotifications.size)
    }

    @Test
    fun receiver_respectsOverdueToggleAndPostsNotification() {
        val receiver = LoanReminderReceiver()
        val overdueIntent = Intent(context, LoanReminderReceiver::class.java).apply {
            action = LoanReminderScheduler.ACTION_PAYMENT_REMINDER
            putExtra(LoanReminderScheduler.EXTRA_LOAN_ID, 77)
            putExtra(LoanReminderScheduler.EXTRA_CLIENT_NAME, "Cliente Prueba")
            putExtra(LoanReminderScheduler.EXTRA_AMOUNT, 250_000.0)
            putExtra(LoanReminderScheduler.EXTRA_INTEREST_AMOUNT, 12_500.0)
            putExtra(LoanReminderScheduler.EXTRA_ALERT_TYPE, PaymentAlertUrgency.OVERDUE.name)
            putExtra(LoanReminderScheduler.EXTRA_DAYS_DIFF, -1)
        }

        // Disabled overdue preference suppresses notification
        prefsHelper.notifyOverdueLoans = false
        receiver.onReceive(context, overdueIntent)
        assertEquals(0, shadowOf(notificationManager).allNotifications.size)

        // Enabled overdue preference posts notification
        prefsHelper.notifyOverdueLoans = true
        receiver.onReceive(context, overdueIntent)
        val shadowNm = shadowOf(notificationManager)
        assertEquals(1, shadowNm.allNotifications.size)
        val posted = shadowNm.getNotification(77)
        assertNotNull(posted)
        assertTrue(shadowOf(posted).contentTitle.toString().contains("Cliente Prueba"))
    }
}
