package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.AccountRepository
import com.example.data.Customer
import com.example.data.TransactionEntity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class GlobalStats(
    val totalOutstanding: Double = 0.0,
    val activeDebtorsCount: Int = 0,
    val settledCustomersCount: Int = 0,
    val totalCustomers: Int = 0
)

@OptIn(ExperimentalCoroutinesApi::class)
class AccountViewModel(private val repository: AccountRepository) : ViewModel() {

    val searchQuery = MutableStateFlow("")
    val filterStatus = MutableStateFlow("ALL") // "ALL", "DUE", "SETTLED"
    val sortBy = MutableStateFlow("NAME") // "NAME", "DEBT_HIGH", "DEBT_LOW", "RECENT"

    val filteredCustomers: StateFlow<List<Customer>> = combine(
        repository.allCustomers,
        searchQuery,
        filterStatus,
        sortBy
    ) { customers, query, filter, sort ->
        var result = customers.filter { customer ->
            customer.name.contains(query, ignoreCase = true) ||
            customer.phone.contains(query, ignoreCase = true)
        }

        result = when (filter) {
            "DUE" -> result.filter { it.balance > 0.01 }
            "SETTLED" -> result.filter { it.balance <= 0.01 }
            else -> result
        }

        result = when (sort) {
            "DEBT_HIGH" -> result.sortedByDescending { it.balance }
            "DEBT_LOW" -> result.sortedBy { it.balance }
            "RECENT" -> result.sortedByDescending { it.lastActivity }
            else -> result.sortedBy { it.name.lowercase() }
        }

        result
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val globalStats: StateFlow<GlobalStats> = repository.allCustomers.map { customers ->
        val totalDue = customers.filter { it.balance > 0 }.sumOf { it.balance }
        val activeDebtors = customers.count { it.balance > 0.01 }
        val settledCount = customers.count { it.balance <= 0.01 && (it.totalTaken > 0 || it.totalPaid > 0) }
        GlobalStats(
            totalOutstanding = totalDue,
            activeDebtorsCount = activeDebtors,
            settledCustomersCount = settledCount,
            totalCustomers = customers.size
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = GlobalStats()
    )

    val selectedCustomerId = MutableStateFlow<Long?>(null)

    val selectedCustomer: StateFlow<Customer?> = selectedCustomerId.flatMapLatest { id ->
        if (id == null) flowOf(null)
        else repository.getCustomer(id)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = null
    )

    val selectedCustomerTransactions: StateFlow<List<TransactionEntity>> = selectedCustomerId.flatMapLatest { id ->
        if (id == null) flowOf(emptyList())
        else repository.getTransactionsForCustomer(id)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    fun selectCustomer(id: Long?) {
        selectedCustomerId.value = id
    }

    fun addCustomer(name: String, phone: String, initialDebt: Double = 0.0, debtDescription: String = "") {
        viewModelScope.launch {
            repository.createCustomer(name, phone, initialDebt, debtDescription)
        }
    }

    fun updateCustomerDetails(id: Long, name: String, phone: String) {
        viewModelScope.launch {
            repository.updateCustomerDetails(id, name, phone)
        }
    }

    fun deleteCustomer(id: Long) {
        viewModelScope.launch {
            repository.deleteCustomer(id)
            if (selectedCustomerId.value == id) {
                selectedCustomerId.value = null
            }
        }
    }

    fun addTransaction(customerId: Long, type: String, amount: Double, description: String) {
        viewModelScope.launch {
            repository.addTransaction(customerId, type, amount, description)
        }
    }

    fun deleteTransaction(txId: Long) {
        viewModelScope.launch {
            repository.deleteTransaction(txId)
        }
    }

    fun getWhatsAppReminderMessage(customer: Customer): String {
        return "Hello ${customer.name},\n\nThis is a kind payment reminder from our shop. Your current outstanding balance is *৳ ${String.format("%.2f", customer.balance)}*.\n\nPlease clear it at your earliest convenience.\n\nThank you for choosing our business!"
    }
}

class AccountViewModelFactory(private val repository: AccountRepository) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(AccountViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return AccountViewModel(repository) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}
