package com.example

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.room.Room
import com.example.data.AccountDatabase
import com.example.data.AccountRepository
import com.example.data.Customer
import com.example.data.TransactionEntity
import com.example.ui.AccountViewModel
import com.example.ui.AccountViewModelFactory
import com.example.ui.GlobalStats
import com.example.ui.theme.*
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        // 1. Initialize Database & Repository safely
        val db = Room.databaseBuilder(
            applicationContext,
            AccountDatabase::class.java,
            "shop_accounts.db"
        ).build()
        val repository = AccountRepository(db.accountDao())
        
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                val viewModel: AccountViewModel = androidx.lifecycle.viewmodel.compose.viewModel(
                    factory = AccountViewModelFactory(repository)
                )
                AccountApp(viewModel = viewModel)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountApp(viewModel: AccountViewModel) {
    val customers by viewModel.filteredCustomers.collectAsStateWithLifecycle()
    val stats by viewModel.globalStats.collectAsStateWithLifecycle()
    val selectedCustomer by viewModel.selectedCustomer.collectAsStateWithLifecycle()
    val transactions by viewModel.selectedCustomerTransactions.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val filterStatus by viewModel.filterStatus.collectAsStateWithLifecycle()
    val sortBy by viewModel.sortBy.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current

    // Modal forms visible states
    var showAddCustomerDialog by remember { mutableStateOf(false) }
    var showAddTxDialog by remember { mutableStateOf(false) }
    var txDialogType by remember { mutableStateOf("TAKEN") } // "TAKEN" (Take balance/credit) or "PAID" (Pay balance)
    var showEditCustomerDialog by remember { mutableStateOf(false) }
    var showDeleteConfirmDialog by remember { mutableStateOf(false) }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.ShoppingCart,
                            contentDescription = "Wallet Icon",
                            tint = EmeraldPrimary,
                            modifier = Modifier.padding(end = 8.dp)
                        )
                        Text(
                            text = "My Shop Accounts",
                            fontWeight = FontWeight.Bold,
                            fontSize = 20.sp,
                            color = TextLightHigh
                        )
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                    containerColor = SlateDark
                )
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    showAddCustomerDialog = true
                },
                containerColor = EmeraldPrimary,
                contentColor = SlateDark,
                modifier = Modifier
                    .navigationBarsPadding()
                    .testTag("add_customer_fab")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Add Customer Icon")
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("New Customer", fontWeight = FontWeight.Bold)
                }
            }
        },
        containerColor = SlateDark
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp)
            ) {
                // Static Shop stats Dashboard card
                StatsDashboard(stats = stats)
                
                Spacer(modifier = Modifier.height(14.dp))

                // Search Box and Quick Filter Chips area
                SearchBarAndFilters(
                    searchQuery = searchQuery,
                    onQueryChange = { viewModel.searchQuery.value = it },
                    filterStatus = filterStatus,
                    onFilterChange = { viewModel.filterStatus.value = it },
                    sortBy = sortBy,
                    onSortChange = { viewModel.sortBy.value = it }
                )

                Spacer(modifier = Modifier.height(12.dp))

                // Customer Accounts list
                if (customers.isEmpty()) {
                    EmptyStatePlaceholder(searchQuery = searchQuery, filterStatus = filterStatus)
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .weight(1f),
                        contentPadding = PaddingValues(bottom = 88.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(customers, key = { it.id }) { customer ->
                            CustomerAccountItemCard(
                                customer = customer,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    viewModel.selectCustomer(customer.id)
                                }
                            )
                        }
                    }
                }
            }

            // Customer Details Ledger Slide Sheet
            if (selectedCustomer != null) {
                selectedCustomer?.let { customer ->
                    CustomerLedgerDetailSheet(
                        customer = customer,
                        transactions = transactions,
                        onClose = { viewModel.selectCustomer(null) },
                        onAddCredit = {
                            txDialogType = "TAKEN"
                            showAddTxDialog = true
                        },
                        onAddPayment = {
                            txDialogType = "PAID"
                            showAddTxDialog = true
                        },
                        onEditCustomer = { showEditCustomerDialog = true },
                        onDeleteCustomer = { showDeleteConfirmDialog = true },
                        onDeleteTransaction = { txId ->
                            viewModel.deleteTransaction(txId)
                            Toast.makeText(context, "Transaction deleted", Toast.LENGTH_SHORT).show()
                        },
                        viewModel = viewModel
                    )
                }
            }
        }
    }

    // Modal dialog: Create new customer Account
    if (showAddCustomerDialog) {
        AddCustomerDialog(
            onDismiss = { showAddCustomerDialog = false },
            onSubmit = { name, phone, initialDebt, debtDesc ->
                viewModel.addCustomer(name, phone, initialDebt, debtDesc)
                showAddCustomerDialog = false
                Toast.makeText(context, "Customer account created!", Toast.LENGTH_SHORT).show()
            }
        )
    }

    // Modal dialog: Create Transaction (Deposit list)
    if (showAddTxDialog) {
        selectedCustomer?.let { customer ->
            AddTransactionDialog(
                type = txDialogType,
                customerName = customer.name,
                onDismiss = { showAddTxDialog = false },
                onSubmit = { amount, description ->
                    viewModel.addTransaction(customer.id, txDialogType, amount, description)
                    showAddTxDialog = false
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    val prefixMsg = if (txDialogType == "TAKEN") "Debited ৳" else "Received ৳"
                    Toast.makeText(context, "$prefixMsg $amount from ${customer.name}", Toast.LENGTH_SHORT).show()
                }
            )
        }
    }

    // Modal dialog: Edit customer details
    if (showEditCustomerDialog) {
        selectedCustomer?.let { customer ->
            EditCustomerDialog(
                customer = customer,
                onDismiss = { showEditCustomerDialog = false },
                onSubmit = { name, phone ->
                    viewModel.updateCustomerDetails(customer.id, name, phone)
                    showEditCustomerDialog = false
                    Toast.makeText(context, "Customer info saved", Toast.LENGTH_SHORT).show()
                }
            )
        }
    }

    // Delete customer confirm warning dialog
    if (showDeleteConfirmDialog) {
        selectedCustomer?.let { customer ->
            AlertDialog(
                onDismissRequest = { showDeleteConfirmDialog = false },
                title = { Text("Delete Account?", color = CoralWarning, fontWeight = FontWeight.Bold) },
                text = { Text("All transactions and ledger data for '${customer.name}' will be permanently removed. This cannot be undone.", color = TextLightHigh) },
                confirmButton = {
                    TextButton(
                        colors = ButtonDefaults.textButtonColors(contentColor = CoralWarning),
                        onClick = {
                            viewModel.deleteCustomer(customer.id)
                            showDeleteConfirmDialog = false
                            Toast.makeText(context, "Account deleted permanently", Toast.LENGTH_SHORT).show()
                        }
                    ) {
                        Text("Delete", fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(
                        colors = ButtonDefaults.textButtonColors(contentColor = TextLightMedium),
                        onClick = { showDeleteConfirmDialog = false }
                    ) {
                        Text("Cancel")
                    }
                },
                containerColor = SlateCards
            )
        }
    }
}

// Stats Dashboard Banner Composable
@Composable
fun StatsDashboard(stats: GlobalStats) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .border(1.dp, BorderSlate.copy(alpha = 0.5f), RoundedCornerShape(16.dp)),
        colors = CardDefaults.cardColors(containerColor = SlateCards)
    ) {
        Column(
            modifier = Modifier.padding(16.dp)
        ) {
            Text(
                text = "OVERALL BUSINESS OVERVIEW",
                color = TextLightMedium,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                letterSpacing = 1.sp
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Total Outstanding Balance",
                        color = TextLightMedium,
                        fontSize = 13.sp
                    )
                    Text(
                        text = "৳ ${String.format("%,.2f", stats.totalOutstanding)}",
                        fontWeight = FontWeight.Black,
                        fontSize = 28.sp,
                        color = CoralWarning,
                        modifier = Modifier.testTag("total_outstanding_text")
                    )
                }
                
                // Active debtors pill
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(CoralWarning.copy(alpha = 0.15f))
                        .border(1.dp, CoralWarning.copy(alpha = 0.3f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(CoralWarning)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "${stats.activeDebtorsCount} Accounts Due",
                            color = CoralWarning,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 14.dp), color = BorderSlate.copy(alpha = 0.4f))

            Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                MiniStatPane(
                    title = "Total Customers",
                    value = "${stats.totalCustomers} Accounts",
                    icon = Icons.Default.Person,
                    iconTint = TealAccent
                )
                
                MiniStatPane(
                    title = "Fully Settle Book",
                    value = "${stats.settledCustomersCount} Accounts",
                    icon = Icons.Default.Check,
                    iconTint = EmeraldPrimary
                )
            }
        }
    }
}

@Composable
fun MiniStatPane(title: String, value: String, icon: androidx.compose.ui.graphics.vector.ImageVector, iconTint: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Column {
            Text(title, color = TextLightMedium, fontSize = 11.sp)
            Text(value, color = TextLightHigh, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        }
    }
}

// Search bar and Filters Area
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchBarAndFilters(
    searchQuery: String,
    onQueryChange: (String) -> Unit,
    filterStatus: String,
    onFilterChange: (String) -> Unit,
    sortBy: String,
    onSortChange: (String) -> Unit
) {
    Column {
        TextField(
            value = searchQuery,
            onValueChange = onQueryChange,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .border(1.dp, BorderSlate, RoundedCornerShape(12.dp))
                .testTag("search_bar"),
            placeholder = { Text("Search customer name or phone...", color = TextLightMedium) },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = "Search", tint = TextLightMedium) },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(Icons.Default.Clear, contentDescription = "Clear search", tint = TextLightHigh)
                    }
                }
            },
            singleLine = true,
            colors = TextFieldDefaults.colors(
                focusedContainerColor = SlateCards,
                unfocusedContainerColor = SlateCards,
                disabledContainerColor = SlateCards,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                focusedTextColor = TextLightHigh,
                unfocusedTextColor = TextLightHigh
            )
        )

        Spacer(modifier = Modifier.height(10.dp))

        // Row of quick filter options
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SingleQuickFilterChip(label = "All", active = filterStatus == "ALL", onClick = { onFilterChange("ALL") })
                SingleQuickFilterChip(label = "Have Due", active = filterStatus == "DUE", onClick = { onFilterChange("DUE") })
                SingleQuickFilterChip(label = "Settled", active = filterStatus == "SETTLED", onClick = { onFilterChange("SETTLED") })
            }

            // Simple Sort indicator dropdown trigger
            var showSortMenu by remember { mutableStateOf(false) }
            Box {
                Button(
                    onClick = { showSortMenu = true },
                    colors = ButtonDefaults.buttonColors(containerColor = SlateCards),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.height(34.dp)
                ) {
                    Icon(Icons.Default.MoreVert, contentDescription = "Sort Icon", modifier = Modifier.size(16.dp), tint = TealAccent)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = when(sortBy) {
                            "DEBT_HIGH" -> "Dues High"
                            "DEBT_LOW" -> "Dues Low"
                            "RECENT" -> "Recent"
                            else -> "Name (A-Z)"
                        },
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextLightHigh
                    )
                }

                DropdownMenu(
                    expanded = showSortMenu,
                    onDismissRequest = { showSortMenu = false },
                    modifier = Modifier.background(SlateCards)
                ) {
                    DropdownMenuItem(
                        text = { Text("Alphabetical (A-Z)", color = TextLightHigh) },
                        onClick = { onSortChange("NAME"); showSortMenu = false }
                    )
                    DropdownMenuItem(
                        text = { Text("Dues (Highest First)", color = TextLightHigh) },
                        onClick = { onSortChange("DEBT_HIGH"); showSortMenu = false }
                    )
                    DropdownMenuItem(
                        text = { Text("Dues (Lowest First)", color = TextLightHigh) },
                        onClick = { onSortChange("DEBT_LOW"); showSortMenu = false }
                    )
                    DropdownMenuItem(
                        text = { Text("Most Recently Active", color = TextLightHigh) },
                        onClick = { onSortChange("RECENT"); showSortMenu = false }
                    )
                }
            }
        }
    }
}

@Composable
fun SingleQuickFilterChip(label: String, active: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (active) EmeraldPrimary else SlateCards)
            .clickable { onClick() }
            .border(
                1.dp,
                if (active) EmeraldPrimary else BorderSlate.copy(alpha = 0.5f),
                RoundedCornerShape(8.dp)
            )
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(
            text = label,
            color = if (active) SlateDark else TextLightHigh,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

// Emptystate banner
@Composable
fun EmptyStatePlaceholder(searchQuery: String, filterStatus: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 44.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = Icons.Default.Info,
                contentDescription = null,
                tint = TextLightMedium,
                modifier = Modifier.size(56.dp)
            )
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = if (searchQuery.isNotEmpty()) "No results matching '$searchQuery'" else "No customer profiles found",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = TextLightHigh,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = if (searchQuery.isNotEmpty()) "Try searching another query or name" else "Tap 'New Customer' to record your first paperless account book entry!",
                fontSize = 12.sp,
                color = TextLightMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }
    }
}

// Single Customer Row Item
@Composable
fun CustomerAccountItemCard(customer: Customer, onClick: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .border(1.dp, BorderSlate.copy(alpha = 0.3f), RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .testTag("customer_item_${customer.id}"),
        colors = CardDefaults.cardColors(containerColor = SlateCards)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = customer.name,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = TextLightHigh,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Phone,
                        contentDescription = null,
                        tint = TextLightMedium,
                        modifier = Modifier.size(12.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = customer.phone.ifBlank { "No number listed" },
                        color = TextLightMedium,
                        fontSize = 12.sp
                    )
                }
                
                // Muted last active timestamp tracer
                Text(
                    text = "Activity: ${SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()).format(Date(customer.lastActivity))}",
                    color = TextLightMedium.copy(alpha = 0.7f),
                    fontSize = 11.sp,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            Spacer(modifier = Modifier.width(10.dp))

            // Right column displaying ledger details
            Column(horizontalAlignment = Alignment.End) {
                if (customer.balance > 0.01) {
                    Text("৳ ${String.format("%,.2f", customer.balance)}", color = CoralWarning, fontWeight = FontWeight.Black, fontSize = 16.sp)
                    Text("outstanding", color = CoralWarning.copy(alpha = 0.8f), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                } else {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(EmeraldPrimary.copy(alpha = 0.12f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text("SETTLED", color = EmeraldPrimary, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                    }
                }
            }
        }
    }
}

// Side/Bottom sliding detail view: Selected Customer Ledger Profile Sheets
@Composable
fun CustomerLedgerDetailSheet(
    customer: Customer,
    transactions: List<TransactionEntity>,
    onClose: () -> Unit,
    onAddCredit: () -> Unit,
    onAddPayment: () -> Unit,
    onEditCustomer: () -> Unit,
    onDeleteCustomer: () -> Unit,
    onDeleteTransaction: (Long) -> Unit,
    viewModel: AccountViewModel
) {
    val context = LocalContext.current
    
    // Floating Box layout which acts as a full-screen drawer overlay
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.65f))
            .clickable { onClose() } // Close when clicking the overlay outside
    ) {
        // Slide drawer container
        Card(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(0.9f)
                .align(Alignment.CenterEnd)
                .clickable(enabled = false) { /* Prevent click through drawer */ }
                .border(1.dp, BorderSlate, RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp)),
            shape = RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp),
            colors = CardDefaults.cardColors(containerColor = SlateDark)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp)
            ) {
                // Header of Drawer detail
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onClose) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Close Detail Sheet", tint = TextLightHigh)
                    }
                    
                    Row {
                        IconButton(onClick = onEditCustomer) {
                            Icon(Icons.Default.Edit, contentDescription = "Edit Customer Contact", tint = TealAccent)
                        }
                        IconButton(onClick = onDeleteCustomer) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete Account Book", tint = CoralWarning)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Profile Details header card
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = SlateCards)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(customer.name, fontSize = 20.sp, fontWeight = FontWeight.Black, color = TextLightHigh)
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = if (customer.phone.isNotBlank()) customer.phone else "No Phone Listed",
                            fontSize = 13.sp,
                            color = TextLightMedium
                        )

                        Spacer(modifier = Modifier.height(14.dp))

                        // Trigger intent actions panel for rapid business reminders
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            // Call Action Button
                            if (customer.phone.isNotBlank()) {
                                Button(
                                    onClick = {
                                        try {
                                            val dialIntent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${customer.phone}"))
                                            context.startActivity(dialIntent)
                                        } catch(e: Exception) {
                                            Toast.makeText(context, "Cannot initiate direct call", Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                    colors = ButtonDefaults.buttonColors(containerColor = SlateDark),
                                    contentPadding = PaddingValues(horizontal = 6.dp)
                                ) {
                                    Icon(Icons.Default.Call, contentDescription = "Call Customer", modifier = Modifier.size(16.dp), tint = EmeraldPrimary)
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Call Phone", color = TextLightHigh, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }

                                // Send WhatsApp Remind Action Button
                                if (customer.balance > 0.01) {
                                    Button(
                                        onClick = {
                                            try {
                                                val messageStr = viewModel.getWhatsAppReminderMessage(customer)
                                                val formattedUrl = "https://api.whatsapp.com/send?phone=${customer.phone}&text=${Uri.encode(messageStr)}"
                                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(formattedUrl))
                                                context.startActivity(intent)
                                            } catch (e: Exception) {
                                                // Fallback to general sharing options
                                                val textIntent = Intent(Intent.ACTION_SEND).apply {
                                                    type = "text/plain"
                                                    putExtra(Intent.EXTRA_TEXT, viewModel.getWhatsAppReminderMessage(customer))
                                                }
                                                context.startActivity(Intent.createChooser(textIntent, "Send due account update"))
                                            }
                                        },
                                        modifier = Modifier.weight(1f),
                                        colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary.copy(alpha = 0.15f)),
                                        contentPadding = PaddingValues(horizontal = 4.dp),
                                        border = BorderStroke(1.dp, EmeraldPrimary.copy(alpha = 0.5f))
                                    ) {
                                        Icon(Icons.Default.Share, contentDescription = "Share dues Update", modifier = Modifier.size(16.dp), tint = EmeraldPrimary)
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Remind", color = EmeraldPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Outstanding Balance visual banner (Calculations overview)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    BalancesBannerMiniBox(
                        title = "TOTAL CREDITS (TAKEN)",
                        value = "৳ ${String.format("%.2f", customer.totalTaken)}",
                        color = Color(0xFFFFE4E6), // Light red bg
                        textColor = CoralWarning,
                        modifier = Modifier.weight(1f)
                    )
                    BalancesBannerMiniBox(
                        title = "TOTAL SETTLED (PAID)",
                        value = "৳ ${String.format("%.2f", customer.totalPaid)}",
                        color = Color(0xFFD1FAE5), // Light green bg
                        textColor = EmeraldPrimary,
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Net Due display
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = if (customer.balance > 0.01) CoralWarning.copy(alpha = 0.1f) else EmeraldPrimary.copy(alpha = 0.1f)
                    ),
                    border = BorderStroke(
                        1.dp,
                        if (customer.balance > 0.01) CoralWarning.copy(alpha = 0.3f) else EmeraldPrimary.copy(alpha = 0.3f)
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = if (customer.balance > 0.01) "Remaining Due Balance" else "Ledger Settle Booked",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (customer.balance > 0.01) CoralWarning else EmeraldPrimary
                        )
                        Text(
                            text = "৳ ${String.format("%.2f", customer.balance)}",
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Black,
                            color = if (customer.balance > 0.01) CoralWarning else EmeraldPrimary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // New Transactions Actions Buttons: CREDITS (Goods Taken) / CASHBACK (Paid)
                Text("RECORD TRANSACTION", color = TextLightMedium, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onAddCredit,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("add_credit_button"),
                        colors = ButtonDefaults.buttonColors(containerColor = CoralWarning),
                        contentPadding = PaddingValues(vertical = 10.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Add taken goods", modifier = Modifier.size(16.dp), tint = SlateDark)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Took Credit", color = SlateDark, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }

                    Button(
                        onClick = onAddPayment,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("add_payment_button"),
                        colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary),
                        contentPadding = PaddingValues(vertical = 10.dp)
                    ) {
                        Icon(Icons.Default.Check, contentDescription = "Add received cashback", modifier = Modifier.size(16.dp), tint = SlateDark)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Paid Cash", color = SlateDark, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Ledger history list timeline
                Text("ACCOUNT LEDGER HISTORY", color = TextLightMedium, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(6.dp))

                if (transactions.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("No records recorded yet", color = TextLightMedium, fontSize = 13.sp)
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(transactions) { tx ->
                            TransactionLedgerItemRow(tx = tx, onDelete = { onDeleteTransaction(tx.id) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TransactionLedgerItemRow(tx: TransactionEntity, onDelete: () -> Unit) {
    val isCredit = tx.type == "TAKEN"
    val dateStr = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date(tx.timestamp))

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = SlateCards),
        border = BorderStroke(
            1.dp,
            if (isCredit) CoralWarning.copy(alpha = 0.15f) else EmeraldPrimary.copy(alpha = 0.15f)
        )
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(if (isCredit) CoralWarning else EmeraldPrimary)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isCredit) "Took Credit (Purchase)" else "Cash Paid (Received)",
                        color = if (isCredit) CoralWarning else EmeraldPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = tx.description.ifBlank { if (isCredit) "Credit purchase" else "Account payment received" },
                    color = TextLightHigh,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
                Text(dateStr, color = TextLightMedium, fontSize = 10.sp)
            }

            Spacer(modifier = Modifier.width(10.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "${if (isCredit) "+" else "-"} ৳ ${String.format("%.2f", tx.amount)}",
                    fontWeight = FontWeight.Black,
                    fontSize = 14.sp,
                    color = if (isCredit) CoralWarning else EmeraldPrimary
                )
                
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.Delete, contentDescription = "Delete Tx entry", tint = TextLightMedium.copy(alpha = 0.5f), modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

@Composable
fun BalancesBannerMiniBox(title: String, value: String, color: Color, textColor: Color, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = SlateCards),
        border = BorderStroke(1.dp, BorderSlate.copy(alpha = 0.4f))
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(title, color = TextLightMedium, fontSize = 9.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            Spacer(modifier = Modifier.height(4.dp))
            Text(value, color = textColor, fontSize = 14.sp, fontWeight = FontWeight.Black)
        }
    }
}

// Dialog Composable to Create Customers
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddCustomerDialog(
    onDismiss: () -> Unit,
    onSubmit: (name: String, phone: String, initialDebt: Double, debtDesc: String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var initialDebt by remember { mutableStateOf("") }
    var initialDesc by remember { mutableStateOf("") }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, BorderSlate, RoundedCornerShape(16.dp)),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = SlateDark)
        ) {
            Column(
                modifier = Modifier
                    .padding(18.dp)
                    .fillMaxWidth()
            ) {
                Text("Open Customer Account", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = TextLightHigh)
                Spacer(modifier = Modifier.height(14.dp))

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Customer Full Name *") },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = TextLightHigh,
                        unfocusedTextColor = TextLightHigh,
                        focusedBorderColor = EmeraldPrimary,
                        unfocusedBorderColor = BorderSlate
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("add_customer_name_input"),
                    singleLine = true
                )

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text("Phone Number") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = TextLightHigh,
                        unfocusedTextColor = TextLightHigh,
                        focusedBorderColor = EmeraldPrimary,
                        unfocusedBorderColor = BorderSlate
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("add_customer_phone_input"),
                    singleLine = true
                )

                Spacer(modifier = Modifier.height(14.dp))
                HorizontalDivider(color = BorderSlate.copy(alpha = 0.4f))
                Spacer(modifier = Modifier.height(14.dp))

                Text("Option: Current Dues / Balance", color = TealAccent, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                Spacer(modifier = Modifier.height(6.dp))

                OutlinedTextField(
                    value = initialDebt,
                    onValueChange = { initialDebt = it },
                    label = { Text("Initial Outstanding Debt (৳)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = TextLightHigh,
                        unfocusedTextColor = TextLightHigh,
                        focusedBorderColor = EmeraldPrimary,
                        unfocusedBorderColor = BorderSlate
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("add_customer_initial_debt_input"),
                    singleLine = true
                )

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = initialDesc,
                    onValueChange = { initialDesc = it },
                    label = { Text("What did they take? (Product details / Desc)") },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = TextLightHigh,
                        unfocusedTextColor = TextLightHigh,
                        focusedBorderColor = EmeraldPrimary,
                        unfocusedBorderColor = BorderSlate
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("add_customer_initial_desc_input"),
                    singleLine = true,
                    placeholder = { Text("e.g. Rice 10kg, Dal 2kg") }
                )

                Spacer(modifier = Modifier.height(18.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onDismiss, colors = ButtonDefaults.textButtonColors(contentColor = TextLightMedium)) {
                        Text("Cancel")
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            if (name.isNotBlank()) {
                                val dAmount = initialDebt.toDoubleOrNull() ?: 0.0
                                onSubmit(name, phone, dAmount, initialDesc)
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary),
                        enabled = name.isNotBlank(),
                        modifier = Modifier.testTag("submit_customer_button")
                    ) {
                        Text("Open Account", color = SlateDark, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

// Dialog Composable to Edit customer contact information
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditCustomerDialog(
    customer: Customer,
    onDismiss: () -> Unit,
    onSubmit: (name: String, phone: String) -> Unit
) {
    var name by remember { mutableStateOf(customer.name) }
    var phone by remember { mutableStateOf(customer.phone) }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, BorderSlate, RoundedCornerShape(16.dp)),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = SlateDark)
        ) {
            Column(
                modifier = Modifier
                    .padding(18.dp)
                    .fillMaxWidth()
            ) {
                Text("Edit Customer Info", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = TextLightHigh)
                Spacer(modifier = Modifier.height(14.dp))

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Customer Full Name *") },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = TextLightHigh,
                        unfocusedTextColor = TextLightHigh,
                        focusedBorderColor = EmeraldPrimary,
                        unfocusedBorderColor = BorderSlate
                    ),
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text("Phone Number") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = TextLightHigh,
                        unfocusedTextColor = TextLightHigh,
                        focusedBorderColor = EmeraldPrimary,
                        unfocusedBorderColor = BorderSlate
                    ),
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                Spacer(modifier = Modifier.height(20.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onDismiss, colors = ButtonDefaults.textButtonColors(contentColor = TextLightMedium)) {
                        Text("Cancel")
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            if (name.isNotBlank()) {
                                onSubmit(name, phone)
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary),
                        enabled = name.isNotBlank()
                    ) {
                        Text("Save Details", color = SlateDark, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

// Dialog Composable to record a Transaction (taken on credit vs cashback deposit list update)
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddTransactionDialog(
    type: String, // "TAKEN" or "PAID"
    customerName: String,
    onDismiss: () -> Unit,
    onSubmit: (amount: Double, description: String) -> Unit
) {
    val isCredit = type == "TAKEN"
    var amount by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, BorderSlate, RoundedCornerShape(16.dp)),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = SlateDark)
        ) {
            Column(
                modifier = Modifier
                    .padding(18.dp)
                    .fillMaxWidth()
            ) {
                Text(
                    text = if (isCredit) "Record Goods on Credit" else "Record Received Cashback",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isCredit) CoralWarning else EmeraldPrimary
                )
                Text(
                    text = "Customer ledger update for: $customerName",
                    fontSize = 12.sp,
                    color = TextLightMedium,
                    modifier = Modifier.padding(top = 2.dp)
                )
                
                Spacer(modifier = Modifier.height(14.dp))

                OutlinedTextField(
                    value = amount,
                    onValueChange = { amount = it },
                    label = { Text("Transaction Amount (৳) *") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = TextLightHigh,
                        unfocusedTextColor = TextLightHigh,
                        focusedBorderColor = if (isCredit) CoralWarning else EmeraldPrimary,
                        unfocusedBorderColor = BorderSlate
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("transaction_amount_input"),
                    singleLine = true
                )

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text(if (isCredit) "What did they purchase? *" else "Payment description Details") },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = TextLightHigh,
                        unfocusedTextColor = TextLightHigh,
                        focusedBorderColor = if (isCredit) CoralWarning else EmeraldPrimary,
                        unfocusedBorderColor = BorderSlate
                    ),
                    placeholder = {
                        Text(
                            text = if (isCredit) "e.g. 10 kg Sugar, Soap" else "e.g. Cash, bKash, Bank",
                            color = TextLightMedium.copy(alpha = 0.6f)
                        )
                    },
                    modifier = Modifier.fillMaxWidth().testTag("transaction_desc_input"),
                    singleLine = true
                )

                Spacer(modifier = Modifier.height(18.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onDismiss, colors = ButtonDefaults.textButtonColors(contentColor = TextLightMedium)) {
                        Text("Cancel")
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            val amtDouble = amount.toDoubleOrNull()
                            if (amtDouble != null && amtDouble > 0) {
                                onSubmit(amtDouble, description)
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isCredit) CoralWarning else EmeraldPrimary
                        ),
                        enabled = (amount.toDoubleOrNull() ?: 0.0) > 0 && (!isCredit || description.isNotBlank()),
                        modifier = Modifier.testTag("submit_transaction_button")
                    ) {
                        Text(
                            text = if (isCredit) "Save Debt" else "Save Received",
                            color = SlateDark,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

// Utility extension for sizes
fun Modifier.size(size: Int): Modifier = this.size(size.dp)
