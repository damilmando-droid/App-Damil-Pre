package com.example.data.dao

import androidx.room.*
import com.example.data.model.Client
import com.example.data.model.Loan
import com.example.data.model.LoanWithClient
import com.example.data.model.Payment
import kotlinx.coroutines.flow.Flow

@Dao
interface ClientDao {
    @Query("SELECT * FROM clients ORDER BY name ASC")
    fun getAllClients(): Flow<List<Client>>

    @Query("SELECT * FROM clients WHERE id = :id")
    fun getClientById(id: Int): Flow<Client?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertClient(client: Client): Long

    @Update
    suspend fun updateClient(client: Client)

    @Delete
    suspend fun deleteClient(client: Client)
}

@Dao
interface LoanDao {
    @Query("SELECT * FROM loans ORDER BY createdAt DESC")
    fun getAllLoans(): Flow<List<Loan>>

    @Query("""
        SELECT 
            l.id as loanId,
            l.clientId as clientId,
            c.name as clientName,
            c.phone as clientPhone,
            c.email as clientEmail,
            l.amount as amount,
            l.interestRate as interestRate,
            l.startDate as startDate,
            l.nextPaymentDate as nextPaymentDate,
            l.status as status,
            l.notes as notes,
            l.notificationDaysBefore as notificationDaysBefore,
            l.createdAt as createdAt
        FROM loans l
        LEFT JOIN clients c ON l.clientId = c.id
        ORDER BY l.createdAt DESC
    """)
    fun getLoansWithClient(): Flow<List<LoanWithClient>>

    @Query("""
        SELECT 
            l.id as loanId,
            l.clientId as clientId,
            c.name as clientName,
            c.phone as clientPhone,
            c.email as clientEmail,
            l.amount as amount,
            l.interestRate as interestRate,
            l.startDate as startDate,
            l.nextPaymentDate as nextPaymentDate,
            l.status as status,
            l.notes as notes,
            l.notificationDaysBefore as notificationDaysBefore,
            l.createdAt as createdAt
        FROM loans l
        LEFT JOIN clients c ON l.clientId = c.id
        WHERE l.id = :id
    """)
    fun getLoanWithClientById(id: Int): Flow<LoanWithClient?>

    @Query("SELECT * FROM loans WHERE clientId = :clientId ORDER BY createdAt DESC")
    fun getLoansByClientId(clientId: Int): Flow<List<Loan>>

    @Query("SELECT * FROM loans WHERE id = :id")
    fun getLoanById(id: Int): Flow<Loan?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLoan(loan: Loan): Long

    @Update
    suspend fun updateLoan(loan: Loan)

    @Delete
    suspend fun deleteLoan(loan: Loan)
}

@Dao
interface PaymentDao {
    @Query("SELECT * FROM payments ORDER BY date DESC")
    fun getAllPayments(): Flow<List<Payment>>

    @Query("SELECT * FROM payments WHERE loanId = :loanId ORDER BY date DESC")
    fun getPaymentsForLoan(loanId: Int): Flow<List<Payment>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPayment(payment: Payment): Long

    @Delete
    suspend fun deletePayment(payment: Payment)
}
