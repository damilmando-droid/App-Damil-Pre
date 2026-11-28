package com.example.data.preferences

import android.content.Context
import android.content.SharedPreferences

class PreferencesHelper(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("damil_pre_prefs", Context.MODE_PRIVATE)

    companion object {
        private const val KEY_PIN = "pin_code"
        private const val KEY_AUTH_ENABLED = "auth_enabled"
        private const val DEFAULT_PIN = "1234"
        private const val KEY_COMPANY_NAME = "company_name"
        private const val KEY_COMPANY_NIT = "company_nit"
        private const val KEY_COMPANY_LOGO_PATH = "company_logo_path"
        private const val KEY_NOTIFICATIONS_ENABLED = "notifications_enabled"
        private const val KEY_NOTIFY_OVERDUE = "notify_overdue_loans"
        private const val KEY_REMINDER_HOUR = "reminder_hour"
        private const val KEY_LAST_DAILY_CHECK_DATE = "last_daily_check_date"
    }

    var pinCode: String
        get() = prefs.getString(KEY_PIN, DEFAULT_PIN) ?: DEFAULT_PIN
        set(value) {
            prefs.edit().putString(KEY_PIN, value).apply()
        }

    var isAuthEnabled: Boolean
        get() = prefs.getBoolean(KEY_AUTH_ENABLED, true)
        set(value) {
            prefs.edit().putBoolean(KEY_AUTH_ENABLED, value).apply()
        }

    var companyName: String
        get() = prefs.getString(KEY_COMPANY_NAME, "") ?: ""
        set(value) {
            prefs.edit().putString(KEY_COMPANY_NAME, value).apply()
        }

    var companyNit: String
        get() = prefs.getString(KEY_COMPANY_NIT, "") ?: ""
        set(value) {
            prefs.edit().putString(KEY_COMPANY_NIT, value).apply()
        }

    var companyLogoPath: String
        get() = prefs.getString(KEY_COMPANY_LOGO_PATH, "") ?: ""
        set(value) {
            prefs.edit().putString(KEY_COMPANY_LOGO_PATH, value).apply()
        }

    var isNotificationsEnabled: Boolean
        get() = prefs.getBoolean(KEY_NOTIFICATIONS_ENABLED, true)
        set(value) {
            prefs.edit().putBoolean(KEY_NOTIFICATIONS_ENABLED, value).apply()
        }

    var notifyOverdueLoans: Boolean
        get() = prefs.getBoolean(KEY_NOTIFY_OVERDUE, true)
        set(value) {
            prefs.edit().putBoolean(KEY_NOTIFY_OVERDUE, value).apply()
        }

    var reminderHour: Int
        get() = prefs.getInt(KEY_REMINDER_HOUR, 9)
        set(value) {
            prefs.edit().putInt(KEY_REMINDER_HOUR, value.coerceIn(0, 23)).apply()
        }

    var lastDailyCheckDate: String
        get() = prefs.getString(KEY_LAST_DAILY_CHECK_DATE, "") ?: ""
        set(value) {
            prefs.edit().putString(KEY_LAST_DAILY_CHECK_DATE, value).apply()
        }
}
