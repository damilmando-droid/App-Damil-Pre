package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "clients")
data class Client(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val name: String,
    val phone: String,
    val email: String,
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "loans")
data class Loan(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val clientId: Int,
    val amount: Double,
    val interestRate: Double, // Monthly interest rate, e.g. 5.0 for 5%
    val startDate: Long,
    val nextPaymentDate: Long,
    val status: String = "ACTIVE", // "ACTIVE" or "PAID"
    val notes: String = "",
    val notificationDaysBefore: Int = 3, // Days before the nextPaymentDate to show/schedule notifications
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "payments")
data class Payment(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val loanId: Int,
    val amount: Double,
    val type: String, // "INTEREST" (monthly interest) or "PRINCIPAL" (capital reduction)
    val date: Long = System.currentTimeMillis(),
    val notes: String = ""
)

// Helper data class to represent a Loan with Client Information
data class LoanWithClient(
    val loanId: Int,
    val clientId: Int,
    val clientName: String,
    val clientPhone: String,
    val clientEmail: String = "",
    val amount: Double,
    val interestRate: Double,
    val startDate: Long,
    val nextPaymentDate: Long,
    val status: String,
    val notes: String,
    val notificationDaysBefore: Int = 3,
    val createdAt: Long
)
