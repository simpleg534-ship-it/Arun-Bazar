package com.example.ui.delivery

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.UiState
import com.example.model.DeliveryPartner
import com.example.model.Order
import com.example.model.PaymentMethod
import com.example.model.PaymentStatus
import com.example.model.UserProfile
import com.example.ui.auth.CustomerAuthValidator
import com.example.ui.components.EmptyStateView
import com.example.ui.components.ErrorBanner
import com.example.ui.components.FullScreenOrderDetailScreen
import com.example.ui.components.LoadingView
import com.example.ui.components.NotificationBellButton
import com.example.ui.components.NotificationsSheet
import com.example.ui.components.OrderItemsList
import com.example.ui.components.PressAgainToExitBackHandler
import com.example.ui.components.StatusPill
import com.example.ui.components.formatInr
import com.example.ui.customer.OrderPaymentSummaryCard
import com.example.ui.customer.resolvedOrderPaymentStatus
import com.example.ui.theme.StatusClosedRed
import com.example.ui.theme.StatusOpenGreen
import com.example.ui.theme.StatusWarningAmber

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeliveryDashboardScreen(
    profile: UserProfile,
    viewModel: DeliveryViewModel,
    onSignOut: () -> Unit,
) {
    val partnerState by viewModel.partnerState.collectAsStateWithLifecycle()
    val ordersState by viewModel.assignedOrders.collectAsStateWithLifecycle()
    val notifications by viewModel.notifications.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var showNotifications by remember { mutableStateOf(false) }
    var inspectingOrder by remember { mutableStateOf<Order?>(null) }

    val hasActiveOverlay = inspectingOrder != null || showNotifications
    val isVerifiedActive = (partnerState as? UiState.Success)?.data?.let {
        it.verificationStatus == "VERIFIED" && it.accountStatus == "ACTIVE"
    } == true

    PressAgainToExitBackHandler(
        enabled = !hasActiveOverlay,
        isOnRootDestination = !isVerifiedActive || selectedTab == 0,
        onNavigateToRoot = { selectedTab = 0 },
    )

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(statusMessage) {
        statusMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearMessage()
        }
    }

    inspectingOrder?.let { ord ->
        val liveOrder = (ordersState as? UiState.Success)?.data?.firstOrNull {
            it.orderId == ord.orderId
        } ?: ord
        val isActiveOrder = liveOrder.orderStatus !in listOf("DELIVERED", "CANCELLED")
        FullScreenOrderDetailScreen(
            order = liveOrder,
            onBack = { inspectingOrder = null },
            bottomActionContent = if (isActiveOrder) {
                {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (liveOrder.orderStatus != "OUT_FOR_DELIVERY") {
                            OutlinedButton(
                                onClick = { viewModel.updateOrderStatus(liveOrder.orderId, "OUT_FOR_DELIVERY") },
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                            ) {
                                Text("Out for Delivery")
                            }
                        }
                        Button(
                            onClick = {
                                viewModel.updateOrderStatus(liveOrder.orderId, "DELIVERED")
                                inspectingOrder = null
                            },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        ) {
                            Text("Mark Delivered")
                        }
                    }
                }
            } else {
                null
            },
        )
        return
    }

    when (val pState = partnerState) {
        is UiState.Loading -> Scaffold { LoadingView("Loading delivery partner status...", Modifier.padding(it)) }
        is UiState.Error -> Scaffold { Box(Modifier.padding(it).padding(20.dp)) { ErrorBanner(pState.message) } }
        is UiState.Success -> {
            val partner = pState.data
            if (partner == null || partner.verificationStatus != "VERIFIED" || partner.accountStatus != "ACTIVE") {
                DeliveryStatusGateScreen(
                    partner = partner,
                    profile = profile,
                    onSignOut = onSignOut,
                )
                return
            }

            val assignedShopId = CustomerAuthValidator.normalizeShopId(partner.linkedShopId)
            Scaffold(
                topBar = {
                    TopAppBar(
                        title = {
                            Column {
                                Text("Delivery Dashboard", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                Text(
                                    text = when {
                                        partner.linkedShopName.isNotBlank() && assignedShopId.isNotBlank() ->
                                            "${partner.linkedShopName} • Shop ID: $assignedShopId"
                                        assignedShopId.isNotBlank() ->
                                            "Assigned Shop ID: $assignedShopId"
                                        else ->
                                            "${partner.fullName} • ${partner.vehicleType}"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.testTag("delivery_topbar_shop_id"),
                                )
                            }
                        },
                        actions = {
                            NotificationBellButton(notifications.count { !it.read }, onClick = { showNotifications = true })
                            IconButton(onClick = onSignOut, modifier = Modifier.testTag("delivery_logout_button")) {
                                Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = "Logout")
                            }
                        },
                    )
                },
                snackbarHost = { SnackbarHost(snackbarHostState) },
                bottomBar = {
                    NavigationBar(modifier = Modifier.navigationBarsPadding()) {
                        NavigationBarItem(
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 },
                            icon = { Icon(Icons.Filled.LocalShipping, contentDescription = "Active") },
                            label = { Text("Assigned") },
                        )
                        NavigationBarItem(
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            icon = { Icon(Icons.Filled.CheckCircle, contentDescription = "Completed") },
                            label = { Text("Completed") },
                        )
                        NavigationBarItem(
                            selected = selectedTab == 2,
                            onClick = { selectedTab = 2 },
                            icon = { Icon(Icons.Filled.Person, contentDescription = "Profile") },
                            label = { Text("Profile") },
                        )
                    }
                },
            ) { innerPadding ->
                Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                    when (selectedTab) {
                        0, 1 -> {
                            Column(modifier = Modifier.fillMaxSize()) {
                                if (assignedShopId.isNotBlank()) {
                                    Card(
                                        shape = RoundedCornerShape(14.dp),
                                        colors = CardDefaults.cardColors(
                                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 10.dp)
                                            .testTag("delivery_dashboard_assigned_shop_id"),
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 14.dp, vertical = 12.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "Assigned Shop ID: $assignedShopId",
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                )
                                                if (partner.linkedShopName.isNotBlank()) {
                                                    Text(
                                                        text = partner.linkedShopName,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                    )
                                                }
                                            }
                                            StatusPill(
                                                text = "LINKED",
                                                backgroundColor = StatusOpenGreen.copy(alpha = 0.16f),
                                                contentColor = StatusOpenGreen,
                                            )
                                        }
                                    }
                                }
                                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                    when (val state = ordersState) {
                                        is UiState.Loading -> LoadingView("Loading assigned deliveries...")
                                        is UiState.Error -> Box(Modifier.padding(16.dp)) { ErrorBanner(state.message) }
                                        is UiState.Success -> {
                                            val filtered = if (selectedTab == 0) {
                                                state.data.filter { it.orderStatus !in listOf("DELIVERED", "CANCELLED") }
                                            } else {
                                                state.data.filter { it.orderStatus == "DELIVERED" }
                                            }
                                            if (filtered.isEmpty()) {
                                                EmptyStateView(
                                                    title = if (selectedTab == 0) "No active deliveries" else "No completed deliveries",
                                                    subtitle = "Orders assigned to you by your linked verified shop appear here.",
                                                    showIllustration = false,
                                                )
                                            } else {
                                                DeliveryOrdersList(
                                                    orders = filtered,
                                                    isCompletedTab = selectedTab == 1,
                                                    onOrderClick = { inspectingOrder = it },
                                                    onMarkOutForDelivery = { viewModel.updateOrderStatus(it, "OUT_FOR_DELIVERY") },
                                                    onMarkDelivered = { viewModel.updateOrderStatus(it, "DELIVERED") },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        2 -> DeliveryProfileTab(
                            profile = profile,
                            partner = partner,
                            onSignOut = onSignOut,
                        )
                    }
                }
            }
        }
    }

    if (showNotifications) {
        NotificationsSheet(
            notifications = notifications,
            onMarkRead = viewModel::markNotificationRead,
            onDismiss = { showNotifications = false },
        )
    }
}

@Composable
private fun DeliveryStatusGateScreen(
    partner: DeliveryPartner?,
    profile: UserProfile,
    onSignOut: () -> Unit,
) {
    val verificationStatus = partner?.verificationStatus ?: "PENDING_APPROVAL"
    val isRejected = verificationStatus == "REJECTED"
    val isSuspended = partner?.accountStatus == "SUSPENDED"

    Scaffold { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = if (isRejected || isSuspended) Icons.Filled.Cancel else Icons.Filled.HourglassTop,
                contentDescription = verificationStatus,
                tint = if (isRejected || isSuspended) StatusClosedRed else StatusWarningAmber,
                modifier = Modifier.size(64.dp),
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = when {
                    isSuspended -> "Delivery Account Suspended"
                    isRejected -> "Registration Rejected"
                    else -> "Approval Pending"
                },
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = when {
                    isSuspended -> "Your delivery partner account has been suspended by Admin. Assigned deliveries are currently disabled."
                    isRejected -> "Reason: ${partner?.rejectionReason?.ifBlank { "Does not meet verification guidelines." }}"
                    else -> "Your delivery partner registration has been submitted.\n\nYour account is currently pending admin approval. Assigned deliveries will unlock after verification."
                },
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(20.dp))
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Partner Details", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("Name: ${partner?.fullName ?: profile.fullName}")
                    Text("Phone: ${partner?.phone ?: profile.phone}")
                    if (partner != null && partner.address.isNotBlank()) {
                        Text("Address: ${partner.address}")
                    }
                    if (partner != null && partner.vehicleType.isNotBlank()) {
                        Text("Vehicle Type: ${partner.vehicleType}")
                    }
                    val gateShopId = partner?.let { CustomerAuthValidator.normalizeShopId(it.linkedShopId) }.orEmpty()
                    if (gateShopId.isNotBlank()) {
                        Text(
                            text = "Assigned Shop ID: $gateShopId",
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.testTag("delivery_gate_assigned_shop_id"),
                        )
                    }
                    if (partner != null && partner.linkedShopName.isNotBlank()) {
                        Text("Linked Shop: ${partner.linkedShopName}")
                    }
                    StatusPill(
                        text = if (isSuspended) "SUSPENDED" else verificationStatus,
                        backgroundColor = if (isRejected || isSuspended) StatusClosedRed.copy(alpha = 0.14f) else StatusWarningAmber.copy(alpha = 0.14f),
                        contentColor = if (isRejected || isSuspended) StatusClosedRed else StatusWarningAmber,
                    )
                }
            }
            Spacer(modifier = Modifier.height(24.dp))
            OutlinedButton(
                onClick = onSignOut,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("delivery_gate_logout_button"),
            ) {
                Text("Logout")
            }
        }
    }
}

@Composable
private fun DeliveryOrdersList(
    orders: List<Order>,
    isCompletedTab: Boolean,
    onOrderClick: (Order) -> Unit,
    onMarkOutForDelivery: (String) -> Unit,
    onMarkDelivered: (String) -> Unit,
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(orders, key = { it.orderId }) { order ->
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOrderClick(order) }
                    .testTag("delivery_order_card_${order.orderId}"),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Order #${order.orderId.take(8)}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        StatusPill(
                            text = order.orderStatus,
                            backgroundColor = if (order.orderStatus == "DELIVERED") StatusOpenGreen.copy(alpha = 0.14f) else MaterialTheme.colorScheme.primaryContainer,
                            contentColor = if (order.orderStatus == "DELIVERED") StatusOpenGreen else MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                    Text("Pickup Shop: ${order.shopName} (${order.shopId})")
                    Text("Customer: ${order.customerName}")
                    Text("Contact: ${order.customerPhone}")
                    Text("Delivery Address: ${order.deliveryAddress}")
                    Text("Amount: ${formatInr(order.resolvedOrderAmount)}", fontWeight = FontWeight.Bold)
                    val paymentMethod = PaymentMethod.fromRaw(order.paymentMethod)
                    val paymentStatus = resolvedOrderPaymentStatus(order)
                    OrderPaymentSummaryCard(order = order)
                    if (!isCompletedTab && paymentMethod == PaymentMethod.COD && paymentStatus != PaymentStatus.PAID) {
                        Text(
                            text = "Collect Cash on Delivery: ${formatInr(order.resolvedOrderAmount)}",
                            style = MaterialTheme.typography.labelLarge,
                            color = StatusWarningAmber,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.testTag("delivery_collect_cash_${order.orderId}"),
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    OrderItemsList(order = order)

                    if (!isCompletedTab) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (order.orderStatus != "OUT_FOR_DELIVERY") {
                                OutlinedButton(onClick = { onMarkOutForDelivery(order.orderId) }) {
                                    Text("Out for Delivery")
                                }
                            }
                            Button(onClick = { onMarkDelivered(order.orderId) }) {
                                Text(
                                    if (paymentMethod == PaymentMethod.COD && paymentStatus != PaymentStatus.PAID) {
                                        "Collected & Delivered"
                                    } else {
                                        "Mark Delivered"
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DeliveryProfileTab(
    profile: UserProfile,
    partner: DeliveryPartner,
    onSignOut: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("delivery_profile_header_card"),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .testTag("delivery_profile_default_avatar"),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Person,
                        contentDescription = "Profile icon",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(36.dp),
                    )
                }
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = partner.fullName.ifBlank { profile.fullName }.ifBlank { "Delivery Partner" },
                        style = MaterialTheme.typography.titleLarge,
                    )
                    val emailLabel = profile.email.ifBlank { partner.email }
                    if (emailLabel.isNotBlank()) {
                        Text(
                            text = emailLabel,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(partner.fullName.ifBlank { profile.fullName }, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text("Phone: ${partner.phone.ifBlank { profile.phone }}")
                if (partner.address.isNotBlank()) {
                    Text("Address: ${partner.address}")
                }
                val profileShopId = CustomerAuthValidator.normalizeShopId(partner.linkedShopId)
                Text(
                    text = "Assigned Shop ID: ${profileShopId.ifBlank { "Not Assigned" }}",
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.testTag("delivery_profile_assigned_shop_id"),
                )
                if (partner.linkedShopName.isNotBlank()) {
                    Text("Linked Shop: ${partner.linkedShopName}")
                }
                val vehicleLine = listOf(partner.vehicleType, partner.vehicleNumber)
                    .filter { it.isNotBlank() }
                    .joinToString(" • ")
                Text("Vehicle: ${vehicleLine.ifBlank { "-" }}")
                Text("Verification: ${partner.verificationStatus}")
                Text("Account Status: ${partner.accountStatus}")
            }
        }
        OutlinedButton(onClick = onSignOut, modifier = Modifier.fillMaxWidth().height(50.dp)) {
            Text("Logout")
        }
    }
}
