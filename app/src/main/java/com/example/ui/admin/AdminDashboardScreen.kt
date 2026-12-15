package com.example.ui.admin

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ShopScheduleUtils
import com.example.core.UiState
import com.example.model.Category
import com.example.model.DeliveryPartner
import com.example.model.Order
import com.example.model.PaymentMethod
import com.example.model.Product
import com.example.model.Shop
import com.example.model.UserProfile
import com.example.ui.customer.resolvedOrderPaymentStatus
import com.example.ui.auth.CustomerAuthValidator
import com.example.ui.components.EmptyStateView
import com.example.ui.components.ErrorBanner
import com.example.ui.components.FullScreenOrderDetailScreen
import com.example.ui.components.NotificationBellButton
import com.example.ui.components.NotificationsSheet
import com.example.ui.components.OptimizedCloudinaryImage
import com.example.ui.components.PressAgainToExitBackHandler
import com.example.ui.components.ProductImageGallery
import com.example.ui.components.ShopMetadataCard
import com.example.ui.components.StatusPill
import com.example.ui.components.VerifiedShopBadge
import com.example.ui.components.formatInr
import com.example.ui.theme.StatusClosedRed
import com.example.ui.theme.StatusOpenGreen
import com.example.ui.theme.StatusWarningAmber

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminDashboardScreen(
    profile: UserProfile,
    viewModel: AdminViewModel,
    onSignOut: () -> Unit,
) {
    val users by viewModel.users.collectAsStateWithLifecycle()
    val shops by viewModel.shops.collectAsStateWithLifecycle()
    val products by viewModel.products.collectAsStateWithLifecycle()
    val partners by viewModel.partners.collectAsStateWithLifecycle()
    val orders by viewModel.orders.collectAsStateWithLifecycle()
    val categoriesState by viewModel.categoriesState.collectAsStateWithLifecycle()
    val ordersState by viewModel.ordersState.collectAsStateWithLifecycle()
    val notifications by viewModel.notifications.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var showNotifications by remember { mutableStateOf(false) }
    var rejectingShop by remember { mutableStateOf<Shop?>(null) }
    var rejectingPartner by remember { mutableStateOf<DeliveryPartner?>(null) }
    var inspectingShop by remember { mutableStateOf<Shop?>(null) }
    var inspectingProduct by remember { mutableStateOf<Product?>(null) }
    var inspectingOrder by remember { mutableStateOf<Order?>(null) }

    val hasActiveOverlay = rejectingShop != null ||
        rejectingPartner != null ||
        inspectingShop != null ||
        inspectingProduct != null ||
        inspectingOrder != null ||
        showNotifications
    PressAgainToExitBackHandler(
        enabled = !hasActiveOverlay,
        isOnRootDestination = selectedTab == 0,
        onNavigateToRoot = { selectedTab = 0 },
    )

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(statusMessage) {
        statusMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearMessage()
        }
    }

    inspectingShop?.let { shop ->
        val targetDocId = shop.shopDocId.ifBlank { shop.ownerId }
        val liveShop = shops.firstOrNull { it.shopDocId.ifBlank { it.ownerId } == targetDocId } ?: shop
        val liveShopDocId = liveShop.shopDocId.ifBlank { liveShop.ownerId }
        AdminShopDetailScreen(
            shop = liveShop,
            isBusy = isBusy,
            onApprove = {
                viewModel.approveShop(liveShopDocId)
                inspectingShop = null
            },
            onReject = { rejectingShop = liveShop },
            onToggleSuspend = {
                val next = if (liveShop.shopStatus == "ACTIVE") "SUSPENDED" else "ACTIVE"
                viewModel.setShopStatus(liveShopDocId, next)
            },
            onBack = { inspectingShop = null },
        )
        return
    }

    inspectingProduct?.let { prod ->
        val liveProd = products.firstOrNull { it.productId == prod.productId } ?: prod
        AdminProductDetailScreen(
            product = liveProd,
            onSetStatus = { status -> viewModel.setProductStatus(liveProd.productId, status) },
            onBack = { inspectingProduct = null },
        )
        return
    }

    inspectingOrder?.let { ord ->
        val liveOrder = orders.firstOrNull { it.orderId == ord.orderId } ?: ord
        val orderShopId = CustomerAuthValidator.normalizeShopId(liveOrder.shopId)
        val eligiblePartners = remember(partners, orderShopId) {
            partners.filter { partner ->
                partner.verificationStatus == "VERIFIED" &&
                    partner.accountStatus == "ACTIVE" &&
                    orderShopId.isNotBlank() &&
                    CustomerAuthValidator.normalizeShopId(partner.linkedShopId) == orderShopId
            }
        }
        val assignedPartner = remember(partners, liveOrder.deliveryPartnerId) {
            partners.firstOrNull { it.partnerId == liveOrder.deliveryPartnerId }
        }
        FullScreenOrderDetailScreen(
            order = liveOrder,
            onBack = { inspectingOrder = null },
            bottomActionContent = if (liveOrder.orderStatus !in listOf("DELIVERED", "CANCELLED")) {
                {
                    var selectedPartnerId by remember(
                        liveOrder.orderId,
                        liveOrder.deliveryPartnerId,
                        eligiblePartners,
                    ) {
                        mutableStateOf(
                            liveOrder.deliveryPartnerId.takeIf { id ->
                                eligiblePartners.any { it.partnerId == id }
                            } ?: eligiblePartners.firstOrNull()?.partnerId.orEmpty()
                        )
                    }

                    if (liveOrder.deliveryPartnerId.isNotBlank()) {
                        Text(
                            text = "Assigned Partner: ${assignedPartner?.fullName?.ifBlank { liveOrder.deliveryPartnerId } ?: liveOrder.deliveryPartnerId}",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.testTag("admin_assigned_partner_label"),
                        )
                    }

                    if (eligiblePartners.isEmpty()) {
                        Text(
                            text = "No verified active delivery partners linked to ${orderShopId.ifBlank { "this shop" }} yet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("admin_no_eligible_partners_text"),
                        )
                    } else {
                        Text(
                            text = "Assign Delivery Partner (${orderShopId}):",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(eligiblePartners, key = { it.partnerId }) { partner ->
                                FilterChip(
                                    selected = selectedPartnerId == partner.partnerId,
                                    onClick = { selectedPartnerId = partner.partnerId },
                                    label = { Text(partner.fullName.ifBlank { partner.partnerId }) },
                                    modifier = Modifier.testTag("admin_order_partner_chip_${partner.partnerId}"),
                                )
                            }
                        }
                        Button(
                            onClick = { viewModel.assignOrderToDeliveryPartner(liveOrder.orderId, selectedPartnerId) },
                            enabled = !isBusy &&
                                selectedPartnerId.isNotBlank() &&
                                selectedPartnerId != liveOrder.deliveryPartnerId,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("admin_assign_partner_button"),
                        ) {
                            Text(
                                text = if (liveOrder.deliveryPartnerId.isBlank()) {
                                    "Assign Delivery Partner"
                                } else {
                                    "Reassign Delivery Partner"
                                }
                            )
                        }
                    }
                }
            } else {
                null
            },
        )
        return
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Admin Control Center", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(
                            text = profile.email.ifBlank { profile.phone },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    NotificationBellButton(notifications.count { !it.read }, onClick = { showNotifications = true })
                    IconButton(onClick = onSignOut, modifier = Modifier.testTag("admin_logout_button")) {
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
                    icon = { Icon(Icons.Filled.Dashboard, contentDescription = "Overview") },
                    label = { Text("Overview") },
                    modifier = Modifier.testTag("nav_admin_overview"),
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Filled.Storefront, contentDescription = "Shops") },
                    label = { Text("Shops") },
                    modifier = Modifier.testTag("nav_admin_shops"),
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Filled.Group, contentDescription = "Users") },
                    label = { Text("Users") },
                    modifier = Modifier.testTag("nav_admin_users"),
                )
                NavigationBarItem(
                    selected = selectedTab == 3,
                    onClick = { selectedTab = 3 },
                    icon = { Icon(Icons.Filled.Inventory2, contentDescription = "Products") },
                    label = { Text("Products") },
                    modifier = Modifier.testTag("nav_admin_products"),
                )
                NavigationBarItem(
                    selected = selectedTab == 4,
                    onClick = { selectedTab = 4 },
                    icon = { Icon(Icons.Filled.Category, contentDescription = "More") },
                    label = { Text("More") },
                    modifier = Modifier.testTag("nav_admin_more"),
                )
            }
        },
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            when (selectedTab) {
                0 -> AdminOverviewTab(users, shops, products, partners, orders)
                1 -> AdminShopsTab(
                    shops = shops,
                    isBusy = isBusy,
                    onShopClick = { inspectingShop = it },
                    onApprove = viewModel::approveShop,
                    onReject = { rejectingShop = it },
                    onToggleSuspend = { shop ->
                        val next = if (shop.shopStatus == "ACTIVE") "SUSPENDED" else "ACTIVE"
                        viewModel.setShopStatus(shop.shopDocId.ifBlank { shop.ownerId }, next)
                    },
                )
                2 -> AdminUsersAndPartnersTab(
                    users = users,
                    partners = partners,
                    shops = shops,
                    isBusy = isBusy,
                    onApprovePartner = viewModel::approveDeliveryPartner,
                    onRejectPartner = { rejectingPartner = it },
                    onUpdatePartnerShopId = viewModel::updateDeliveryPartnerShopId,
                    onToggleAccount = { uid, current ->
                        val next = if (current == "ACTIVE") "SUSPENDED" else "ACTIVE"
                        viewModel.setAccountStatus(uid, next)
                    },
                )
                3 -> AdminProductsTab(
                    products = products,
                    onProductClick = { inspectingProduct = it },
                    onSetStatus = viewModel::setProductStatus,
                )
                4 -> AdminCategoriesAndOrdersTab(
                    categoriesState = categoriesState,
                    ordersState = ordersState,
                    partners = partners,
                    isBusy = isBusy,
                    onOrderClick = { inspectingOrder = it },
                    onAddCategory = viewModel::addCategory,
                    onEditCategory = viewModel::updateCategory,
                    onDeleteCategory = viewModel::deleteCategory,
                    onToggleCategory = viewModel::toggleCategory,
                    onRetry = viewModel::retryMoreData,
                )
                else -> AdminOverviewTab(users, shops, products, partners, orders)
            }
        }
    }

    rejectingShop?.let { shop ->
        var reason by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { rejectingShop = null },
            title = { Text("Reject ${shop.shopName}") },
            text = {
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = { Text("Rejection Reason *") },
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.rejectShop(shop.shopDocId.ifBlank { shop.ownerId }, reason)
                    rejectingShop = null
                }) { Text("Reject") }
            },
            dismissButton = {
                TextButton(onClick = { rejectingShop = null }) { Text("Cancel") }
            },
        )
    }

    rejectingPartner?.let { partner ->
        var reason by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { rejectingPartner = null },
            title = { Text("Reject ${partner.fullName}") },
            text = {
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = { Text("Rejection Reason *") },
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.rejectDeliveryPartner(partner.partnerId, reason)
                    rejectingPartner = null
                }) { Text("Reject") }
            },
            dismissButton = {
                TextButton(onClick = { rejectingPartner = null }) { Text("Cancel") }
            },
        )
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
private fun AdminOverviewTab(
    users: List<UserProfile>,
    shops: List<Shop>,
    products: List<Product>,
    partners: List<DeliveryPartner>,
    orders: List<Order>,
) {
    val pendingShops = shops.count { it.verificationStatus == "PENDING_APPROVAL" }
    val verifiedShops = shops.count { it.verificationStatus == "VERIFIED" && it.shopStatus == "ACTIVE" }
    val pendingPartners = partners.count { it.verificationStatus == "PENDING_APPROVAL" }
    val revenue = orders.filter { it.orderStatus != "CANCELLED" }.sumOf { it.totalAmount }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Marketplace Overview", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AdminMetricCard("Pending Shops", pendingShops.toString(), Modifier.weight(1f))
            AdminMetricCard("Verified Shops", verifiedShops.toString(), Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AdminMetricCard("Pending Partners", pendingPartners.toString(), Modifier.weight(1f))
            AdminMetricCard("Delivery Partners", partners.size.toString(), Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AdminMetricCard("Total Users", users.size.toString(), Modifier.weight(1f))
            AdminMetricCard("Total Products", products.size.toString(), Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AdminMetricCard("Total Orders", "${orders.size} (${formatInr(revenue)})", Modifier.weight(1f))
        }
    }
}

@Composable
private fun AdminMetricCard(title: String, value: String, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(modifier = Modifier.height(6.dp))
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun AdminShopsTab(
    shops: List<Shop>,
    isBusy: Boolean,
    onShopClick: (Shop) -> Unit,
    onApprove: (String) -> Unit,
    onReject: (Shop) -> Unit,
    onToggleSuspend: (Shop) -> Unit,
) {
    var filter by rememberSaveable { mutableStateOf("PENDING_APPROVAL") }
    val filters = listOf("PENDING_APPROVAL", "VERIFIED", "REJECTED", "SUSPENDED", "ALL")

    val filtered = shops.filter { s ->
        when (filter) {
            "PENDING_APPROVAL" -> s.verificationStatus == "PENDING_APPROVAL"
            "VERIFIED" -> s.verificationStatus == "VERIFIED" && s.shopStatus == "ACTIVE"
            "REJECTED" -> s.verificationStatus == "REJECTED"
            "SUSPENDED" -> s.shopStatus == "SUSPENDED"
            else -> true
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(filters) { f ->
                FilterChip(
                    selected = filter == f,
                    onClick = { filter = f },
                    label = { Text(f.replace("_", " ")) },
                )
            }
        }

        if (filtered.isEmpty()) {
            EmptyStateView("No shops in this filter", "Pending and verified shops will appear here.", showIllustration = false)
        } else {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                itemsIndexed(
                    filtered,
                    key = { idx, it -> "shop_${it.shopDocId.ifBlank { it.ownerId }.ifBlank { "blank" }}_$idx" },
                ) { _, shop ->
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onShopClick(shop) }
                            .testTag("admin_shop_card_${shop.ownerId}"),
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(shop.shopName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                StatusPill(
                                    text = if (shop.shopStatus == "SUSPENDED") "SUSPENDED" else shop.verificationStatus,
                                    backgroundColor = when {
                                        shop.shopStatus == "SUSPENDED" || shop.verificationStatus == "REJECTED" -> StatusClosedRed.copy(alpha = 0.14f)
                                        shop.verificationStatus == "VERIFIED" -> StatusOpenGreen.copy(alpha = 0.14f)
                                        else -> StatusWarningAmber.copy(alpha = 0.14f)
                                    },
                                    contentColor = when {
                                        shop.shopStatus == "SUSPENDED" || shop.verificationStatus == "REJECTED" -> StatusClosedRed
                                        shop.verificationStatus == "VERIFIED" -> StatusOpenGreen
                                        else -> StatusWarningAmber
                                    },
                                )
                            }
                            if (shop.shopId.isNotBlank()) {
                                VerifiedShopBadge(shopId = shop.shopId)
                            }
                            Text("Category: ${shop.category} • Phone: ${shop.phone}")
                            Text("Address: ${shop.shopAddress}")
                            if (shop.rejectionReason.isNotBlank()) {
                                Text("Rejection Reason: ${shop.rejectionReason}", color = StatusClosedRed)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (shop.verificationStatus == "PENDING_APPROVAL") {
                                    Button(
                                        onClick = { onApprove(shop.shopDocId.ifBlank { shop.ownerId }) },
                                        enabled = !isBusy,
                                        modifier = Modifier.testTag("approve_shop_${shop.ownerId}"),
                                    ) { Text("Approve") }
                                    OutlinedButton(
                                        onClick = { onReject(shop) },
                                        enabled = !isBusy,
                                    ) { Text("Reject") }
                                } else if (shop.verificationStatus == "VERIFIED") {
                                    OutlinedButton(
                                        onClick = { onToggleSuspend(shop) },
                                        enabled = !isBusy,
                                    ) {
                                        Text(if (shop.shopStatus == "ACTIVE") "Suspend Shop" else "Reactivate Shop")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AdminUsersAndPartnersTab(
    users: List<UserProfile>,
    partners: List<DeliveryPartner>,
    isBusy: Boolean,
    onApprovePartner: (String) -> Unit,
    onRejectPartner: (DeliveryPartner) -> Unit,
    onToggleAccount: (String, String) -> Unit,
    shops: List<Shop> = emptyList(),
    onUpdatePartnerShopId: (String, String) -> Unit = { _, _ -> },
) {
    var showPartners by rememberSaveable { mutableStateOf(false) }
    var editingShopPartner by remember { mutableStateOf<DeliveryPartner?>(null) }
    val usersByUid = remember(users) {
        users.associateBy { it.uid.trim() }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(selected = !showPartners, onClick = { showPartners = false }, label = { Text("All Users (${users.size})") })
            FilterChip(selected = showPartners, onClick = { showPartners = true }, label = { Text("Delivery Partners (${partners.size})") })
        }

        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (!showPartners) {
                itemsIndexed(users, key = { idx, it -> "user_${it.uid.ifBlank { "blank" }}_$idx" }) { _, user ->
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(user.fullName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text("${user.role} • ${user.phone}")
                                Text(user.accountStatus, color = if (user.accountStatus == "ACTIVE") StatusOpenGreen else StatusClosedRed)
                            }
                            if (user.role != "ADMIN") {
                                OutlinedButton(
                                    onClick = { onToggleAccount(user.uid, user.accountStatus) },
                                    enabled = !isBusy,
                                ) {
                                    Text(if (user.accountStatus == "ACTIVE") "Suspend" else "Reactivate")
                                }
                            }
                        }
                    }
                }
            } else {
                itemsIndexed(partners, key = { idx, it -> "partner_${it.partnerId.ifBlank { "blank" }}_$idx" }) { _, p ->
                    val normalizedPartnerShopId = CustomerAuthValidator.normalizeShopId(p.linkedShopId)
                    val matchedShop = shops.firstOrNull {
                        normalizedPartnerShopId.isNotBlank() &&
                            CustomerAuthValidator.normalizeShopId(it.shopId) == normalizedPartnerShopId
                    } ?: if (normalizedPartnerShopId.isBlank() && p.linkedShopDocId.isNotBlank()) {
                        shops.firstOrNull { it.shopDocId == p.linkedShopDocId }
                    } else {
                        null
                    }
                    val candidateOwnerIds = listOfNotNull(
                        matchedShop?.ownerId?.trim()?.takeIf { it.isNotBlank() },
                        matchedShop?.shopDocId?.trim()?.takeIf { it.isNotBlank() },
                        p.shopOwnerId.trim().takeIf { matchedShop == null && it.isNotBlank() },
                        p.linkedShopDocId.trim().takeIf { matchedShop == null && it.isNotBlank() },
                    )
                    val resolvedOwnerName = candidateOwnerIds
                        .firstNotNullOfOrNull { ownerUid ->
                            usersByUid[ownerUid]?.fullName?.trim()?.takeIf { it.isNotBlank() }
                        }
                        .orEmpty()
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(p.fullName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                StatusPill(
                                    text = if (p.accountStatus == "SUSPENDED") "SUSPENDED" else p.verificationStatus,
                                    backgroundColor = when {
                                        p.accountStatus == "SUSPENDED" || p.verificationStatus == "REJECTED" -> StatusClosedRed.copy(alpha = 0.14f)
                                        p.verificationStatus == "VERIFIED" -> StatusOpenGreen.copy(alpha = 0.14f)
                                        else -> StatusWarningAmber.copy(alpha = 0.14f)
                                    },
                                    contentColor = when {
                                        p.accountStatus == "SUSPENDED" || p.verificationStatus == "REJECTED" -> StatusClosedRed
                                        p.verificationStatus == "VERIFIED" -> StatusOpenGreen
                                        else -> StatusWarningAmber
                                    },
                                )
                            }
                            Text("Phone: ${p.phone} • Vehicle: ${p.vehicleType}")
                            if (p.address.isNotBlank()) {
                                Text("Address: ${p.address}")
                            }
                            Text(
                                text = "Assigned Shop ID: ${normalizedPartnerShopId.ifBlank { "Not Assigned" }}",
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.testTag("partner_shop_id_${p.partnerId}"),
                            )
                            Text(
                                text = "Shop Owner Name: ${resolvedOwnerName.ifBlank { "Not available" }}",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (resolvedOwnerName.isNotBlank()) FontWeight.Medium else FontWeight.Normal,
                                color = if (resolvedOwnerName.isNotBlank()) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.testTag("partner_shop_owner_name_${p.partnerId}"),
                            )
                            val shopNameLabel = matchedShop?.shopName?.ifBlank { p.linkedShopName } ?: p.linkedShopName
                            if (shopNameLabel.isNotBlank() || matchedShop != null) {
                                val shopStatusTag = matchedShop?.let {
                                    " (${it.verificationStatus} / ${it.shopStatus})"
                                }.orEmpty()
                                Text(
                                    text = "Linked Shop: $shopNameLabel$shopStatusTag",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (matchedShop == null || (matchedShop.verificationStatus == "VERIFIED" && matchedShop.shopStatus == "ACTIVE")) {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    } else {
                                        StatusClosedRed
                                    },
                                )
                            }
                            if (p.rejectionReason.isNotBlank()) {
                                Text("Rejection Reason: ${p.rejectionReason}", color = StatusClosedRed)
                            }
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (p.verificationStatus == "PENDING_APPROVAL") {
                                    Button(
                                        onClick = { onApprovePartner(p.partnerId) },
                                        enabled = !isBusy,
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("approve_partner_${p.partnerId}"),
                                    ) {
                                        Text(
                                            text = "Approve",
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                    }
                                    OutlinedButton(
                                        onClick = { onRejectPartner(p) },
                                        enabled = !isBusy,
                                        modifier = Modifier.heightIn(min = 48.dp),
                                    ) {
                                        Text(
                                            text = "Reject",
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                    }
                                } else if (p.verificationStatus == "VERIFIED") {
                                    OutlinedButton(
                                        onClick = { onToggleAccount(p.partnerId, p.accountStatus) },
                                        enabled = !isBusy,
                                        modifier = Modifier.heightIn(min = 48.dp),
                                    ) {
                                        Text(
                                            text = if (p.accountStatus == "ACTIVE") "Suspend" else "Reactivate",
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                    }
                                }
                                OutlinedButton(
                                    onClick = { editingShopPartner = p },
                                    enabled = !isBusy,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("edit_partner_shop_id_${p.partnerId}"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Edit,
                                        contentDescription = "Edit Shop ID",
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Edit Shop ID",
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    editingShopPartner?.let { partner ->
        var shopIdInput by remember(partner.partnerId, partner.linkedShopId) {
            mutableStateOf(CustomerAuthValidator.normalizeShopId(partner.linkedShopId))
        }
        var localError by remember(partner.partnerId) { mutableStateOf<String?>(null) }
        val verifiedShops = remember(shops) {
            shops.filter {
                it.verificationStatus == "VERIFIED" &&
                    it.shopStatus == "ACTIVE" &&
                    CustomerAuthValidator.validateShopOwnerUniqueId(it.shopId) == null
            }
        }

        AlertDialog(
            onDismissRequest = { editingShopPartner = null },
            title = { Text("Manage Partner Shop ID") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Partner: ${partner.fullName}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    OutlinedTextField(
                        value = shopIdInput,
                        onValueChange = { raw ->
                            shopIdInput = raw.uppercase()
                            if (localError != null) localError = null
                        },
                        label = { Text("Assigned Shop ID *") },
                        placeholder = { Text("ABZ-SHOP-10001") },
                        isError = localError != null,
                        supportingText = {
                            Text(localError ?: "Format: ABZ-SHOP-10001")
                        },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("admin_edit_partner_shop_id_input"),
                    )
                    if (verifiedShops.isNotEmpty()) {
                        Text(
                            text = "Select Verified Active Shop:",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(verifiedShops, key = { it.shopId }) { s ->
                                val normalized = CustomerAuthValidator.normalizeShopId(s.shopId)
                                FilterChip(
                                    selected = CustomerAuthValidator.normalizeShopId(shopIdInput) == normalized,
                                    onClick = {
                                        shopIdInput = normalized
                                        localError = null
                                    },
                                    label = { Text("${s.shopName} ($normalized)") },
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val normalized = CustomerAuthValidator.normalizeShopId(shopIdInput)
                        val err = CustomerAuthValidator.validateShopOwnerUniqueId(normalized)
                        if (err != null) {
                            localError = err
                        } else {
                            onUpdatePartnerShopId(partner.partnerId, normalized)
                            editingShopPartner = null
                        }
                    },
                    modifier = Modifier.testTag("admin_save_partner_shop_id_button"),
                ) {
                    Text("Save Shop ID")
                }
            },
            dismissButton = {
                TextButton(onClick = { editingShopPartner = null }) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun AdminProductsTab(
    products: List<Product>,
    onProductClick: (Product) -> Unit,
    onSetStatus: (String, String) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val filtered = products.filter {
        query.isBlank() || it.productName.contains(query, ignoreCase = true) || it.shopName.contains(query, ignoreCase = true)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("Search products or shops...") },
            modifier = Modifier.fillMaxWidth().padding(16.dp),
        )
        LazyColumn(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            itemsIndexed(filtered, key = { idx, it -> "prod_${it.productId.ifBlank { "blank" }}_$idx" }) { _, p ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onProductClick(p) }
                        .testTag("admin_product_card_${p.productId}"),
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OptimizedCloudinaryImage(
                                imageUrl = p.imageUrls.firstOrNull(),
                                contentDescription = p.productName,
                                maxWidthPx = 240,
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(RoundedCornerShape(12.dp)),
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(p.productName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                    StatusPill(
                                        text = p.productStatus,
                                        backgroundColor = if (p.productStatus == "ACTIVE") StatusOpenGreen.copy(alpha = 0.14f) else StatusClosedRed.copy(alpha = 0.14f),
                                        contentColor = if (p.productStatus == "ACTIVE") StatusOpenGreen else StatusClosedRed,
                                    )
                                }
                                Text("${p.shopName} (${p.shopId}) • ${formatInr(p.discountedPrice)}")
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (p.productStatus != "ACTIVE") {
                                OutlinedButton(onClick = { onSetStatus(p.productId, "ACTIVE") }) { Text("Restore") }
                            } else {
                                OutlinedButton(onClick = { onSetStatus(p.productId, "DISABLED") }) { Text("Disable") }
                            }
                            if (p.productStatus != "DELETED") {
                                OutlinedButton(onClick = { onSetStatus(p.productId, "DELETED") }) { Text("Delete") }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminCategoriesAndOrdersTab(
    categoriesState: UiState<List<Category>>,
    ordersState: UiState<List<Order>>,
    partners: List<DeliveryPartner>,
    isBusy: Boolean,
    onOrderClick: (Order) -> Unit,
    onAddCategory: (String) -> Unit,
    onEditCategory: (String, String) -> Unit,
    onDeleteCategory: (String) -> Unit,
    onToggleCategory: (String, String) -> Unit,
    onRetry: () -> Unit,
) {
    var newCategory by rememberSaveable { mutableStateOf("") }
    var editingCategory by remember { mutableStateOf<Category?>(null) }
    var deletingCategory by remember { mutableStateOf<Category?>(null) }
    val ordersCount = (ordersState as? UiState.Success)?.data?.size ?: 0

    editingCategory?.let { cat ->
        var editedName by remember(cat.categoryId) { mutableStateOf(cat.categoryName) }
        AlertDialog(
            onDismissRequest = { if (!isBusy) editingCategory = null },
            title = { Text("Edit Category", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = editedName,
                    onValueChange = { editedName = it },
                    label = { Text("Category Name") },
                    singleLine = true,
                    enabled = !isBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("admin_edit_category_input"),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val trimmed = editedName.trim()
                        if (trimmed.length >= 2) {
                            onEditCategory(cat.categoryId, trimmed)
                            editingCategory = null
                        }
                    },
                    enabled = !isBusy && editedName.trim().length in 2..60,
                    modifier = Modifier.testTag("admin_save_category_edit_button"),
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(
                    onClick = { editingCategory = null },
                    enabled = !isBusy,
                ) { Text("Cancel") }
            },
        )
    }

    deletingCategory?.let { cat ->
        AlertDialog(
            onDismissRequest = { if (!isBusy) deletingCategory = null },
            title = { Text("Delete Category?", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Remove \"${cat.categoryName}\" from available categories? Existing products already using this category will remain intact and continue displaying safely.",
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteCategory(cat.categoryId)
                        deletingCategory = null
                    },
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = StatusClosedRed),
                    modifier = Modifier.testTag("admin_confirm_delete_category_button"),
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(
                    onClick = { deletingCategory = null },
                    enabled = !isBusy,
                ) { Text("Cancel") }
            },
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("admin_more_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "categories_header") {
            Text("Manage Categories", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = newCategory,
                    onValueChange = { newCategory = it },
                    label = { Text("New Category Name") },
                    singleLine = true,
                    enabled = !isBusy,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("admin_new_category_input"),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = {
                        val trimmed = newCategory.trim()
                        onAddCategory(trimmed)
                        if (trimmed.length >= 2) {
                            newCategory = ""
                        }
                    },
                    enabled = !isBusy,
                    modifier = Modifier
                        .height(54.dp)
                        .testTag("admin_add_category_button"),
                ) { Text("Add") }
            }
        }

        when (categoriesState) {
            is UiState.Loading -> {
                item(key = "categories_loading") {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        Text("Loading categories...", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            is UiState.Error -> {
                item(key = "categories_error") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ErrorBanner(message = categoriesState.message)
                        OutlinedButton(onClick = onRetry, modifier = Modifier.testTag("admin_categories_retry_button")) {
                            Text("Retry")
                        }
                    }
                }
            }

            is UiState.Success -> {
                val categories = categoriesState.data
                if (categories.isEmpty()) {
                    item(key = "categories_empty") {
                        EmptyStateView(
                            title = "No categories yet",
                            subtitle = "Add your first marketplace category above.",
                            showIllustration = false,
                        )
                    }
                } else {
                    itemsIndexed(
                        items = categories,
                        key = { idx, cat -> "cat_${cat.categoryId.ifBlank { "blank" }}_$idx" },
                    ) { _, cat ->
                        val status = cat.categoryStatus.ifBlank { "ACTIVE" }
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = cat.categoryName.ifBlank { "Category" },
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Medium,
                                    )
                                    StatusPill(
                                        text = status,
                                        backgroundColor = if (status == "ACTIVE") StatusOpenGreen.copy(alpha = 0.14f) else StatusClosedRed.copy(alpha = 0.14f),
                                        contentColor = if (status == "ACTIVE") StatusOpenGreen else StatusClosedRed,
                                    )
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    IconButton(
                                        onClick = { editingCategory = cat },
                                        enabled = !isBusy && cat.categoryId.isNotBlank(),
                                        modifier = Modifier.testTag("admin_edit_category_${cat.categoryId}"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Edit,
                                            contentDescription = "Edit ${cat.categoryName}",
                                        )
                                    }
                                    IconButton(
                                        onClick = { deletingCategory = cat },
                                        enabled = !isBusy && cat.categoryId.isNotBlank(),
                                        modifier = Modifier.testTag("admin_delete_category_${cat.categoryId}"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Delete,
                                            contentDescription = "Delete ${cat.categoryName}",
                                            tint = StatusClosedRed,
                                        )
                                    }
                                    OutlinedButton(
                                        onClick = { onToggleCategory(cat.categoryId, status) },
                                        enabled = !isBusy && cat.categoryId.isNotBlank(),
                                    ) {
                                        Text(if (status == "ACTIVE") "Disable" else "Enable")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        item(key = "orders_header") {
            Spacer(modifier = Modifier.height(10.dp))
            Text("Recent Marketplace Orders ($ordersCount)", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }

        when (ordersState) {
            is UiState.Loading -> {
                item(key = "orders_loading") {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        Text("Loading recent orders...", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            is UiState.Error -> {
                item(key = "orders_error") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ErrorBanner(message = ordersState.message)
                        OutlinedButton(onClick = onRetry, modifier = Modifier.testTag("admin_orders_retry_button")) {
                            Text("Retry")
                        }
                    }
                }
            }

            is UiState.Success -> {
                val recentOrders = ordersState.data.take(25)
                if (recentOrders.isEmpty()) {
                    item(key = "orders_empty") {
                        EmptyStateView(
                            title = "No marketplace orders yet",
                            subtitle = "Customer orders across all shops will appear here.",
                            showIllustration = false,
                        )
                    }
                } else {
                    itemsIndexed(
                        items = recentOrders,
                        key = { idx, order -> "order_${order.orderId.ifBlank { "blank" }}_$idx" },
                    ) { _, order ->
                        val displayOrderId = order.orderId.ifBlank { "ORDER" }.take(8)
                        val displayShop = order.shopName.ifBlank { "Shop" }
                        val displayCustomer = order.customerName.ifBlank { "Customer" }
                        val displayStatus = order.orderStatus.ifBlank { "PLACED" }
                        val assignedPartnerName = if (order.deliveryPartnerId.isNotBlank()) {
                            partners.firstOrNull { it.partnerId == order.deliveryPartnerId }?.fullName
                                ?.ifBlank { order.deliveryPartnerId }
                                ?: order.deliveryPartnerId
                        } else {
                            ""
                        }
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOrderClick(order) }
                                .testTag("admin_order_card_${order.orderId}"),
                        ) {
                            Column(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
                                Text("#$displayOrderId • $displayShop", fontWeight = FontWeight.Bold)
                                Text("$displayCustomer • ${formatInr(order.resolvedOrderAmount)} • $displayStatus")
                                val payMethod = PaymentMethod.fromRaw(order.paymentMethod)
                                val payStatus = resolvedOrderPaymentStatus(order)
                                Text(
                                    text = "${payMethod.label} • Payment: ${payStatus.name}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (assignedPartnerName.isNotBlank()) {
                                    Text(
                                        text = "Partner: $assignedPartnerName",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AdminShopDetailScreen(
    shop: Shop,
    isBusy: Boolean,
    onApprove: () -> Unit,
    onReject: () -> Unit,
    onToggleSuspend: () -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val isOpen = ShopScheduleUtils.isShopOpenNow(shop)

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .testTag("admin_shop_detail_screen"),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(shop.shopName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("detail_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
        bottomBar = {
            if (shop.verificationStatus == "PENDING_APPROVAL" || shop.verificationStatus == "VERIFIED") {
                Surface(
                    tonalElevation = 3.dp,
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding(),
                ) {
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Row(
                            modifier = Modifier
                                .widthIn(max = 760.dp)
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (shop.verificationStatus == "PENDING_APPROVAL") {
                                OutlinedButton(
                                    onClick = onReject,
                                    enabled = !isBusy,
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                ) { Text("Reject") }
                                Button(
                                    onClick = onApprove,
                                    enabled = !isBusy,
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                ) { Text("Approve") }
                            } else if (shop.verificationStatus == "VERIFIED") {
                                OutlinedButton(
                                    onClick = onToggleSuspend,
                                    enabled = !isBusy,
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                ) {
                                    Text(if (shop.shopStatus == "ACTIVE") "Suspend Shop" else "Reactivate Shop")
                                }
                            }
                        }
                    }
                }
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 840.dp)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ShopMetadataCard(shop = shop, isShopOpen = isOpen)
                if (shop.rejectionReason.isNotBlank()) {
                    Text("Rejection Reason: ${shop.rejectionReason}", color = StatusClosedRed)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AdminProductDetailScreen(
    product: Product,
    onSetStatus: (String) -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .testTag("admin_product_detail_screen"),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(product.productName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(
                            text = "${product.shopName} (${product.shopId})",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("detail_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
        bottomBar = {
            Surface(
                tonalElevation = 3.dp,
                shadowElevation = 6.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding(),
            ) {
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Row(
                        modifier = Modifier
                            .widthIn(max = 760.dp)
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (product.productStatus != "ACTIVE") {
                            Button(
                                onClick = { onSetStatus("ACTIVE") },
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                            ) { Text("Restore") }
                        } else {
                            OutlinedButton(
                                onClick = { onSetStatus("DISABLED") },
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                            ) { Text("Disable") }
                        }
                        if (product.productStatus != "DELETED") {
                            OutlinedButton(
                                onClick = { onSetStatus("DELETED") },
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                            ) { Text("Delete") }
                        }
                    }
                }
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 840.dp)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                ProductImageGallery(
                    imageUrls = product.imageUrls,
                    productName = product.productName,
                    discount = product.discount,
                    galleryHeight = 290.dp,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(product.productName, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    StatusPill(
                        text = product.productStatus,
                        backgroundColor = if (product.productStatus == "ACTIVE") StatusOpenGreen.copy(alpha = 0.14f) else StatusClosedRed.copy(alpha = 0.14f),
                        contentColor = if (product.productStatus == "ACTIVE") StatusOpenGreen else StatusClosedRed,
                    )
                }
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = formatInr(product.discountedPrice),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                    )
                    if (product.discount > 0.0) {
                        Text(
                            text = formatInr(product.price),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textDecoration = TextDecoration.LineThrough,
                        )
                    }
                }
                Text("Shop: ${product.shopName} (${product.shopId})", style = MaterialTheme.typography.titleMedium)
                Text("Stock: ${product.stock} • Category: ${product.resolvedCategoryName.ifBlank { "Uncategorized" }}", style = MaterialTheme.typography.bodyMedium)
                HorizontalDivider()
                Text("Product Description", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(product.description, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}
