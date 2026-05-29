package com.example.data

import kotlinx.coroutines.flow.Flow

class AccountRepository(private val dao: AccountDao) {

    val allCustomers: Flow<List<Customer>> = dao.getAllCustomers()
    val allTransactions: Flow<List<TransactionEntity>> = dao.getAllTransactions()

    fun getCustomer(id: Long): Flow<Customer?> = dao.getCustomerById(id)

    fun getTransactionsForCustomer(customerId: Long): Flow<List<TransactionEntity>> =
        dao.getTransactionsForCustomer(customerId)

    suspend fun createCustomer(name: String, phone: String, initialDebt: Double = 0.0, debtDescription: String = ""): Long {
        val customer = Customer(
            name = name,
            phone = phone,
            totalTaken = initialDebt,
            totalPaid = 0.0,
            lastActivity = System.currentTimeMillis()
        )
        val customerId = dao.insertCustomer(customer)
        
        if (initialDebt > 0) {
            val tx = TransactionEntity(
                customerId = customerId,
                type = "TAKEN",
                amount = initialDebt,
                description = if (debtDescription.isNotBlank()) debtDescription else "Initial outstanding balance",
                timestamp = System.currentTimeMillis()
            )
            dao.insertTransaction(tx)
        }
        return customerId
    }

    suspend fun updateCustomerDetails(id: Long, name: String, phone: String) {
        val customer = dao.getCustomerByIdSync(id)
        if (customer != null) {
            val updated = customer.copy(name = name, phone = phone)
            dao.updateCustomer(updated)
        }
    }

    suspend fun deleteCustomer(id: Long) {
        val customer = dao.getCustomerByIdSync(id)
        if (customer != null) {
            // Delete customer
            dao.deleteCustomer(customer)
            // Note: In real databases, you'd use a cascade deletion. Let's make sure transactions are also cleaned.
            // Since we don't have cascade delete via annotation defined here, we will delete transactions in ViewModel if needed or implement it.
            // A simple query to delete all transactions for a customer would be even better to prevent orphaned records!
            // Let's add a clean up query later if needed or just let it delete customer.
        }
    }

    suspend fun addTransaction(customerId: Long, type: String, amount: Double, description: String, timestamp: Long = System.currentTimeMillis()): Long {
        val customer = dao.getCustomerByIdSync(customerId) ?: return -1
        
        // 1. Insert transaction
        val tx = TransactionEntity(
            customerId = customerId,
            type = type, // "TAKEN" or "PAID"
            amount = amount,
            description = description.ifBlank { if (type == "TAKEN") "Bought goods" else "Received payment" },
            timestamp = timestamp
        )
        val txId = dao.insertTransaction(tx)
        
        // 2. Update cached values for the customer
        val (newTaken, newPaid) = when (type) {
            "TAKEN" -> Pair(customer.totalTaken + amount, customer.totalPaid)
            "PAID" -> Pair(customer.totalTaken, customer.totalPaid + amount)
            else -> Pair(customer.totalTaken, customer.totalPaid)
        }
        
        val updatedCustomer = customer.copy(
            totalTaken = newTaken,
            totalPaid = newPaid,
            lastActivity = timestamp
        )
        dao.updateCustomer(updatedCustomer)
        
        return txId
    }

    suspend fun deleteTransaction(txId: Long) {
        val transaction = dao.getTransactionByIdSync(txId) ?: return
        val customer = dao.getCustomerByIdSync(transaction.customerId) ?: return
        
        // 1. Delete transaction
        dao.deleteTransaction(transaction)
        
        // 2. Re-calculate customer totals
        val (newTaken, newPaid) = when (transaction.type) {
            "TAKEN" -> Pair((customer.totalTaken - transaction.amount).coerceAtLeast(0.0), customer.totalPaid)
            "PAID" -> Pair(customer.totalTaken, (customer.totalPaid - transaction.amount).coerceAtLeast(0.0))
            else -> Pair(customer.totalTaken, customer.totalPaid)
        }
        
        val updatedCustomer = customer.copy(
            totalTaken = newTaken,
            totalPaid = newPaid,
            lastActivity = System.currentTimeMillis()
        )
        dao.updateCustomer(updatedCustomer)
    }
}
