package com.example.data.repository

import com.example.data.dao.ClientDao
import com.example.data.dao.LoanDao
import com.example.data.dao.PaymentDao
import com.example.data.model.Client
import com.example.data.model.Loan
import com.example.data.model.LoanWithClient
import com.example.data.model.Payment
import kotlinx.coroutines.flow.Flow

class LoanRepository(
    private val clientDao: ClientDao,
    private val loanDao: LoanDao,
    private val paymentDao: PaymentDao
) {
    val allClients: Flow<List<Client>> = clientDao.getAllClients()
    val allLoans: Flow<List<Loan>> = loanDao.getAllLoans()
    val loansWithClient: Flow<List<LoanWithClient>> = loanDao.getLoansWithClient()
    val allPayments: Flow<List<Payment>> = paymentDao.getAllPayments()

    fun getClientById(id: Int): Flow<Client?> = clientDao.getClientById(id)

    fun getLoanWithClientById(id: Int): Flow<LoanWithClient?> = loanDao.getLoanWithClientById(id)

    fun getLoanById(id: Int): Flow<Loan?> = loanDao.getLoanById(id)

    fun getLoansByClientId(clientId: Int): Flow<List<Loan>> = loanDao.getLoansByClientId(clientId)

    fun getPaymentsForLoan(loanId: Int): Flow<List<Payment>> = paymentDao.getPaymentsForLoan(loanId)

    suspend fun insertClient(client: Client): Long = clientDao.insertClient(client)

    suspend fun updateClient(client: Client) = clientDao.updateClient(client)

    suspend fun deleteClient(client: Client) = clientDao.deleteClient(client)

    suspend fun insertLoan(loan: Loan): Long = loanDao.insertLoan(loan)

    suspend fun updateLoan(loan: Loan) = loanDao.updateLoan(loan)

    suspend fun deleteLoan(loan: Loan) = loanDao.deleteLoan(loan)

    suspend fun insertPayment(payment: Payment): Long = paymentDao.insertPayment(payment)

    suspend fun deletePayment(payment: Payment) = paymentDao.deletePayment(payment)
}
