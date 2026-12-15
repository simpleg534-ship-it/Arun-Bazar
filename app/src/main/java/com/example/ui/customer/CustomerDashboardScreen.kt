package com.example.ui.customer

import android.content.Context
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ShopScheduleUtils
import com.example.core.UiState
import com.example.data.RazorpayCheckoutBridge
import com.example.model.Category
import com.example.model.Order
import com.example.model.OrderStatus
import com.example.model.PaymentMethod
import com.example.model.Product
import com.example.model.Shop
import com.example.model.UserProfile
import com.example.ui.components.EmptyStateView
import com.example.ui.components.ErrorBanner
import com.example.ui.components.FullScreenOrderDetailScreen
import com.example.ui.components.LoadingView
import com.example.ui.components.NotificationBellButton
import com.example.ui.components.NotificationsSheet
import com.example.ui.components.OptimizedCloudinaryImage
import com.example.ui.components.OrderItemsList
import com.example.ui.components.OrderTrackingProgressBar
import com.example.ui.components.PressAgainToExitBackHandler
import com.example.ui.components.ProductMarketplaceCard
import com.example.ui.components.ShopLogoAvatar
import com.example.ui.components.ShopOpenBadge
import com.example.ui.components.StatusPill
import com.example.ui.components.VerifiedShopBadge
import com.example.ui.components.formatInr
import com.example.ui.theme.StatusClosedRed
import com.example.ui.theme.StatusOpenGreen

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomerDashboardScreen(
    profile: UserProfile = UserProfile(),
    viewModel: CustomerViewModel,
    onSignOut: () -> Unit = {},
    deepLinkProductId: String? = null,
    onDeepLinkHandled: () -> Unit = {},
) {
    val homeSectionsState by viewModel.homeSectionsState.collectAsStateWithLifecycle()
    val allActiveProducts by viewModel.allActiveProducts.collectAsStateWithLifecycle()
    val verifiedShops by viewModel.verifiedShops.collectAsStateWithLifecycle()
    val verifiedShopsError by viewModel.verifiedShopsError.collectAsStateWithLifecycle()
    val shopsMap by viewModel.shopsMap.collectAsStateWithLifecycle()
    val categories by viewModel.categories.collectAsStateWithLifecycle()
    val activeCategoriesById by viewModel.activeCategoriesById.collectAsStateWithLifecycle()
    val ordersState by viewModel.ordersState.collectAsStateWithLifecycle()
    val cartItems by viewModel.cartItems.collectAsStateWithLifecycle()
    val notifications by viewModel.notifications.collectAsStateWithLifecycle()
    val wishlistItems by viewModel.wishlistItems.collectAsStateWithLifecycle()
    val wishlistedProductIds by viewModel.wishlistedProductIds.collectAsStateWithLifecycle()
    val wishlistPendingProductIds by viewModel.wishlistPendingProductIds.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val selectedCategory by viewModel.selectedCategory.collectAsStateWithLifecycle()
    val actionMessage by viewModel.actionMessage.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()
    val selectedPaymentMethod by viewModel.selectedPaymentMethod.collectAsStateWithLifecycle()
    val paymentState by viewModel.paymentState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var showVerifiedShops by rememberSaveable { mutableStateOf(false) }
    var showWishlistOnly by rememberSaveable { mutableStateOf(false) }
    var detailStack by remember { mutableStateOf<List<CustomerDetailRoute>>(emptyList()) }
    var showNotifications by remember { mutableStateOf(false) }
    var checkoutDeliveryAddress by rememberSaveable(profile.uid) {
        mutableStateOf(
            listOf(profile.address, profile.pinCode).filter { it.isNotBlank() }.joinToString(", ")
        )
    }

    val homeFeedListState = rememberLazyListState()
    val newlyArrivedRowState = rememberLazyListState()
    val suggestedRowState = rememberLazyListState()
    val browseGridState = rememberLazyGridState()
    val ordersListState = rememberLazyListState()

    LaunchedEffect(viewModel) {
        RazorpayCheckoutBridge.results.collect { sdkResult ->
            viewModel.onRazorpaySdkResult(sdkResult)
        }
    }

    LaunchedEffect(paymentState) {
        val currentPayment = paymentState
        if (currentPayment is PaymentUiState.AwaitingRazorpay) {
            RazorpayCheckoutBridge.launchCheckout(context, currentPayment.session)
                .onFailure { err -> viewModel.onRazorpayLaunchFailed(err) }
        }
    }

    val hasActiveOverlay = detailStack.isNotEmpty() || showNotifications || paymentState !is PaymentUiState.Idle
    PressAgainToExitBackHandler(
        enabled = !hasActiveOverlay,
        isOnRootDestination = selectedTab == 0 && !showVerifiedShops && !showWishlistOnly,
        onNavigateToRoot = {
            when {
                showWishlistOnly -> showWishlistOnly = false
                showVerifiedShops -> showVerifiedShops = false
                else -> selectedTab = 0
            }
        },
    )

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(selectedTab) {
        snackbarHostState.currentSnackbarData?.dismiss()
    }
    LaunchedEffect(actionMessage) {
        actionMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearMessage()
        }
    }

    LaunchedEffect(deepLinkProductId, allActiveProducts, homeSectionsState) {
        val targetId = deepLinkProductId?.trim().orEmpty()
        if (targetId.isEmpty()) return@LaunchedEffect

        val localMatch = allActiveProducts.firstOrNull { it.productId == targetId }
            ?: (homeSectionsState as? UiState.Success)?.data?.newlyArrived
                ?.firstOrNull { it.productId == targetId }

        if (localMatch != null) {
            detailStack = listOf(CustomerDetailRoute.ProductDetail(localMatch))
            selectedTab = 0
            showNotifications = false
            onDeepLinkHandled()
        } else if (homeSectionsState !is UiState.Loading) {
            val fetchedResult = viewModel.resolveProductById(targetId)
            val fetched = fetchedResult.getOrNull()
            if (fetched != null) {
                detailStack = listOf(CustomerDetailRoute.ProductDetail(fetched))
                selectedTab = 0
                showNotifications = false
            } else {
                snackbarHostState.showSnackbar("Product is currently unavailable.")
            }
            onDeepLinkHandled()
        }
    }

    val unreadCount = notifications.count { !it.read }
    val cartCount = cartItems.sumOf { it.quantity }
    val wishlistCount = wishlistedProductIds.size
    val ordersCount = (ordersState as? UiState.Success)?.data?.size ?: 0

    when (val currentPayment = paymentState) {
        is PaymentUiState.Processing -> {
            PaymentProcessingScreen(state = currentPayment)
            return
        }
        is PaymentUiState.AwaitingRazorpay -> {
            val isUpi = currentPayment.session.paymentMethod == PaymentMethod.UPI
            PaymentProcessingScreen(
                state = PaymentUiState.Processing(
                    method = currentPayment.session.paymentMethod,
                    amount = currentPayment.amount,
                    statusLabel = if (isUpi) "Opening UPI Checkout..." else "Opening Razorpay Checkout...",
                    detailLabel = if (isUpi) {
                        "Select your UPI app in Razorpay to verify and confirm your order."
                    } else {
                        "Complete your payment in Razorpay to verify and confirm your order."
                    },
                ),
            )
            return
        }
        is PaymentUiState.Success -> {
            PaymentSuccessScreen(
                state = currentPayment,
                onViewOrders = {
                    viewModel.dismissPaymentState()
                    detailStack = emptyList()
                    selectedTab = 2
                },
                onContinueShopping = {
                    viewModel.dismissPaymentState()
                    detailStack = emptyList()
                    selectedTab = 0
                },
            )
            return
        }
        is PaymentUiState.Failure -> {
            PaymentFailureScreen(
                state = currentPayment,
                selectedMethod = selectedPaymentMethod,
                onSelectMethod = viewModel::selectPaymentMethod,
                onRetry = {
                    viewModel.startCheckout(profile, checkoutDeliveryAddress)
                },
                onBackToCart = {
                    viewModel.dismissPaymentState()
                    detailStack = emptyList()
                    selectedTab = 1
                },
            )
            return
        }
        PaymentUiState.Idle -> Unit
    }

    val activeDetail = detailStack.lastOrNull()
    if (activeDetail != null) {
        when (activeDetail) {
            is CustomerDetailRoute.ProductDetail -> {
                val liveProduct = allActiveProducts.firstOrNull { it.productId == activeDetail.product.productId }
                    ?: (homeSectionsState as? UiState.Success)?.data?.newlyArrived
                        ?.firstOrNull { it.productId == activeDetail.product.productId }
                    ?: activeDetail.product
                val shop = CustomerHomeProductSelector.resolveShop(
                    shopsMap,
                    liveProduct.shopDocId.ifBlank { liveProduct.ownerId },
                    liveProduct.shopId,
                )
                val isOpen = shop?.let { ShopScheduleUtils.isShopOpenNow(it) } ?: false
                val resolvedCategoryName = CustomerHomeProductSelector.resolveCategoryName(liveProduct, activeCategoriesById)
                CustomerProductDetailScreen(
                    product = liveProduct,
                    shop = shop,
                    isShopOpen = isOpen,
                    cartCount = cartCount,
                    snackbarHostState = snackbarHostState,
                    onAddToCart = { viewModel.addToCart(liveProduct) },
                    onBuyNow = {
                        if (viewModel.buyNow(liveProduct)) {
                            detailStack = emptyList()
                            selectedTab = 1
                        }
                    },
                    onOpenCart = {
                        detailStack = emptyList()
                        selectedTab = 1
                    },
                    onViewShop = shop?.let { targetShop ->
                        { detailStack = detailStack + CustomerDetailRoute.ShopDetail(targetShop) }
                    },
                    onBack = { detailStack = detailStack.dropLast(1) },
                    isWishlisted = liveProduct.productId in wishlistedProductIds,
                    isWishlistBusy = liveProduct.productId in wishlistPendingProductIds,
                    onToggleWishlist = { viewModel.toggleWishlist(liveProduct) },
                    resolvedCategoryName = resolvedCategoryName,
                )
            }

            is CustomerDetailRoute.ShopDetail -> {
                val liveShop = CustomerHomeProductSelector.resolveShop(
                    shopsMap,
                    activeDetail.shop.shopDocId.ifBlank { activeDetail.shop.ownerId },
                    activeDetail.shop.shopId,
                ) ?: activeDetail.shop
                val isOpen = ShopScheduleUtils.isShopOpenNow(liveShop)
                val shopProducts = remember(
                    allActiveProducts,
                    homeSectionsState,
                    liveShop.shopDocId,
                    liveShop.ownerId,
                    liveShop.shopId,
                ) {
                    val pool = allActiveProducts.ifEmpty {
                        (homeSectionsState as? UiState.Success)?.data?.newlyArrived.orEmpty()
                    }
                    pool.filter {
                        (liveShop.shopDocId.isNotBlank() && it.shopDocId == liveShop.shopDocId) ||
                            (liveShop.ownerId.isNotBlank() && it.shopDocId == liveShop.ownerId) ||
                            (liveShop.shopId.isNotBlank() && it.shopId == liveShop.shopId)
                    }
                }
                CustomerShopDetailScreen(
                    shop = liveShop,
                    isShopOpen = isOpen,
                    shopProducts = shopProducts,
                    activeCategoriesById = activeCategoriesById,
                    onProductClick = { product ->
                        detailStack = detailStack + CustomerDetailRoute.ProductDetail(product)
                    },
                    onBack = { detailStack = detailStack.dropLast(1) },
                )
            }

            is CustomerDetailRoute.OrderDetail -> {
                val liveOrder = (ordersState as? UiState.Success)?.data?.firstOrNull {
                    it.orderId == activeDetail.order.orderId
                } ?: activeDetail.order
                val status = OrderStatus.fromRaw(liveOrder.orderStatus)
                FullScreenOrderDetailScreen(
                    order = liveOrder,
                    onBack = { detailStack = detailStack.dropLast(1) },
                    showShopId = false,
                    bottomActionContent = if (status == OrderStatus.PLACED) {
                        {
                            OutlinedButton(
                                onClick = {
                                    viewModel.cancelOrder(liveOrder.orderId)
                                    detailStack = detailStack.dropLast(1)
                                },
                                enabled = !isBusy,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("order_detail_cancel_button"),
                            ) {
                                Text("Cancel Order")
                            }
                        }
                    } else {
                        null
                    },
                )
            }

            is CustomerDetailRoute.MyOrders -> {
                CustomerMyOrdersScreen(
                    ordersState = ordersState,
                    onOrderClick = { order ->
                        detailStack = detailStack + CustomerDetailRoute.OrderDetail(order)
                    },
                    onCancelOrder = viewModel::cancelOrder,
                    onBack = { detailStack = detailStack.dropLast(1) },
                )
            }

            is CustomerDetailRoute.Wishlist -> {
                CustomerWishlistScreen(
                    wishlistItems = wishlistItems,
                    wishlistedProductIds = wishlistedProductIds,
                    allActiveProducts = allActiveProducts,
                    shopsMap = shopsMap,
                    activeCategoriesById = activeCategoriesById,
                    cartCount = cartCount,
                    onProductClick = { product ->
                        detailStack = detailStack + CustomerDetailRoute.ProductDetail(product)
                    },
                    onToggleWishlist = viewModel::toggleWishlist,
                    onAddToCart = viewModel::addToCart,
                    onShopClick = { shopKey ->
                        CustomerHomeProductSelector.resolveShop(shopsMap, shopKey)?.let { shop ->
                            detailStack = detailStack + CustomerDetailRoute.ShopDetail(shop)
                        }
                    },
                    onOpenCart = {
                        detailStack = emptyList()
                        selectedTab = 1
                    },
                    onBack = { detailStack = detailStack.dropLast(1) },
                )
            }
        }
        return
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Arun Bazaar", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(
                            text = "Hi, ${profile.fullName.ifBlank { "Shopper" }}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            selectedTab = 0
                            showVerifiedShops = false
                            showWishlistOnly = !showWishlistOnly
                        },
                        modifier = Modifier.testTag("customer_wishlist_button"),
                    ) {
                        BadgedBox(
                            badge = {
                                if (wishlistCount > 0) {
                                    Badge { Text(wishlistCount.toString()) }
                                }
                            }
                        ) {
                            Icon(
                                imageVector = if (showWishlistOnly || wishlistCount > 0) {
                                    Icons.Filled.Favorite
                                } else {
                                    Icons.Filled.FavoriteBorder
                                },
                                contentDescription = "Wishlist",
                                tint = if (showWishlistOnly) {
                                    StatusClosedRed
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                            )
                        }
                    }
                    NotificationBellButton(unreadCount = unreadCount, onClick = { showNotifications = true })
                    IconButton(onClick = onSignOut, modifier = Modifier.testTag("logout_button")) {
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
                    icon = { Icon(Icons.Filled.Home, contentDescription = "Shop") },
                    label = { Text("Shop") },
                    modifier = Modifier.testTag("nav_customer_shop"),
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = {
                        BadgedBox(badge = { if (cartCount > 0) Badge { Text(cartCount.toString()) } }) {
                            Icon(Icons.Filled.ShoppingCart, contentDescription = "Cart")
                        }
                    },
                    label = { Text("Cart") },
                    modifier = Modifier.testTag("nav_customer_cart"),
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Filled.LocalShipping, contentDescription = "Orders") },
                    label = { Text("Orders") },
                    modifier = Modifier.testTag("nav_customer_orders"),
                )
                NavigationBarItem(
                    selected = selectedTab == 3,
                    onClick = { selectedTab = 3 },
                    icon = { Icon(Icons.Filled.Person, contentDescription = "Profile") },
                    label = { Text("Profile") },
                    modifier = Modifier.testTag("nav_customer_profile"),
                )
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (selectedTab) {
                0 -> CustomerBrowseTab(
                    homeSectionsState = homeSectionsState,
                    verifiedShops = verifiedShops,
                    verifiedShopsError = verifiedShopsError,
                    shopsMap = shopsMap,
                    activeCategoriesById = activeCategoriesById,
                    wishlistedProductIds = wishlistedProductIds,
                    categoryNames = listOf("All") + categories
                        .map { it.categoryName.trim() }
                        .filter { it.isNotBlank() }
                        .distinct(),
                    searchQuery = searchQuery,
                    selectedCategory = selectedCategory,
                    showVerifiedShops = showVerifiedShops,
                    showWishlistOnly = showWishlistOnly,
                    homeFeedListState = homeFeedListState,
                    newlyArrivedRowState = newlyArrivedRowState,
                    suggestedRowState = suggestedRowState,
                    gridState = browseGridState,
                    onSearchChange = viewModel::setSearchQuery,
                    onCategorySelect = { cat ->
                        showVerifiedShops = false
                        showWishlistOnly = false
                        viewModel.setSelectedCategory(cat)
                    },
                    onToggleVerifiedShops = {
                        showWishlistOnly = false
                        showVerifiedShops = !showVerifiedShops
                    },
                    onProductClick = { product ->
                        detailStack = listOf(CustomerDetailRoute.ProductDetail(product))
                    },
                    onShopClick = { shopKey ->
                        CustomerHomeProductSelector.resolveShop(shopsMap, shopKey)?.let { shop ->
                            detailStack = listOf(CustomerDetailRoute.ShopDetail(shop))
                        }
                    },
                )
                1 -> CustomerCartTab(
                    cartItems = cartItems,
                    deliveryAddress = checkoutDeliveryAddress,
                    selectedPaymentMethod = selectedPaymentMethod,
                    isBusy = isBusy,
                    onDeliveryAddressChange = { checkoutDeliveryAddress = it },
                    onUpdateQty = viewModel::updateCartQuantity,
                    onSelectPaymentMethod = viewModel::selectPaymentMethod,
                    onCheckout = { addr ->
                        checkoutDeliveryAddress = addr
                        viewModel.startCheckout(profile, addr)
                    },
                )
                2 -> CustomerOrdersTab(
                    ordersState = ordersState,
                    listState = ordersListState,
                    onOrderClick = { order ->
                        detailStack = listOf(CustomerDetailRoute.OrderDetail(order))
                    },
                    onCancelOrder = viewModel::cancelOrder,
                )
                3 -> CustomerProfileTab(
                    profile = profile,
                    ordersCount = ordersCount,
                    wishlistCount = wishlistCount,
                    isBusy = isBusy,
                    onOpenMyOrders = { detailStack = listOf(CustomerDetailRoute.MyOrders) },
                    onOpenWishlist = { detailStack = listOf(CustomerDetailRoute.Wishlist) },
                    onSaveProfile = viewModel::updateProfile,
                    onSignOut = onSignOut,
                )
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
private fun CustomerBrowseTab(
    homeSectionsState: UiState<CustomerHomeSections>,
    verifiedShops: List<Shop>,
    verifiedShopsError: String?,
    shopsMap: Map<String, Shop>,
    activeCategoriesById: Map<String, Category>,
    wishlistedProductIds: Set<String>,
    categoryNames: List<String>,
    searchQuery: String,
    selectedCategory: String,
    showVerifiedShops: Boolean,
    showWishlistOnly: Boolean,
    homeFeedListState: LazyListState,
    newlyArrivedRowState: LazyListState,
    suggestedRowState: LazyListState,
    gridState: LazyGridState,
    onSearchChange: (String) -> Unit,
    onCategorySelect: (String) -> Unit,
    onToggleVerifiedShops: () -> Unit,
    onProductClick: (Product) -> Unit,
    onShopClick: (String) -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchChange,
            placeholder = { Text("Search products or verified shops...") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = "Search") },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .testTag("customer_search_input"),
        )

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "verified_shops_toggle") {
                FilterChip(
                    selected = showVerifiedShops,
                    onClick = onToggleVerifiedShops,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.Storefront,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                    label = { Text("Verified Shops") },
                    modifier = Modifier.testTag("chip_verified_shops"),
                )
            }
            items(categoryNames) { cat ->
                FilterChip(
                    selected = !showVerifiedShops && selectedCategory.equals(cat, ignoreCase = true),
                    onClick = { onCategorySelect(cat) },
                    label = { Text(cat) },
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        if (showVerifiedShops) {
            val filteredShops = verifiedShops.filter { shop ->
                searchQuery.isBlank() ||
                    shop.shopName.contains(searchQuery, ignoreCase = true) ||
                    shop.category.contains(searchQuery, ignoreCase = true)
            }
            if (filteredShops.isEmpty()) {
                if (!verifiedShopsError.isNullOrBlank()) {
                    Box(Modifier.padding(16.dp)) { ErrorBanner(verifiedShopsError) }
                } else {
                    EmptyStateView(
                        title = "No verified shops found",
                        subtitle = "Approved active shops matching your search will appear here.",
                        showIllustration = false,
                    )
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.testTag("verified_shops_list"),
                ) {
                    items(
                        items = filteredShops,
                        key = { shop -> shop.shopDocId.ifBlank { shop.ownerId }.ifBlank { shop.shopId } },
                    ) { shop ->
                        val isOpen = ShopScheduleUtils.isShopOpenNow(shop)
                        val shopKey = shop.shopDocId.ifBlank { shop.ownerId }.ifBlank { shop.shopId }
                        val shopTagKey = shop.ownerId.ifBlank { shop.shopDocId }.ifBlank { shop.shopId }
                        Card(
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("verified_shop_card_$shopTagKey")
                                .clickable { onShopClick(shopKey) },
                        ) {
                            Row(
                                modifier = Modifier.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                ShopLogoAvatar(
                                    logoUrl = shop.resolvedLogoUrl,
                                    shopName = shop.shopName,
                                    size = 56.dp,
                                    modifier = Modifier.testTag("verified_shop_logo_$shopTagKey"),
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Row(
                                            modifier = Modifier.weight(1f),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Text(
                                                text = shop.shopName,
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false),
                                            )
                                            Icon(
                                                imageVector = Icons.Filled.Verified,
                                                contentDescription = "Verified shop",
                                                tint = StatusOpenGreen,
                                                modifier = Modifier.size(16.dp),
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(8.dp))
                                        ShopOpenBadge(isOpenNow = isOpen)
                                    }
                                    VerifiedShopBadge(shopId = "")
                                    Text(
                                        text = "${shop.category} • ${shop.openingTime} - ${shop.closingTime}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } else {
            when (homeSectionsState) {
                is UiState.Loading -> LoadingView("Loading verified products...")
                is UiState.Error -> Box(Modifier.padding(16.dp)) { ErrorBanner(homeSectionsState.message) }
                is UiState.Success -> {
                    val sections = homeSectionsState.data
                    val isFiltering = showWishlistOnly || searchQuery.isNotBlank() || !selectedCategory.equals("All", ignoreCase = true)

                    if (isFiltering) {
                        val displayProducts = if (showWishlistOnly) {
                            sections.filteredProducts.filter { it.productId in wishlistedProductIds }
                        } else {
                            sections.filteredProducts
                        }
                        if (displayProducts.isEmpty()) {
                            EmptyStateView(
                                title = if (showWishlistOnly) "Your wishlist is empty" else "No matching products",
                                subtitle = if (showWishlistOnly) {
                                    "Tap the heart icon on any product details page to save items here."
                                } else {
                                    "Try another keyword or category to discover verified shop products."
                                },
                            )
                        } else {
                            LazyVerticalGrid(
                                state = gridState,
                                columns = GridCells.Adaptive(minSize = 164.dp),
                                contentPadding = PaddingValues(16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.testTag(if (showWishlistOnly) "customer_wishlist_grid" else "customer_filtered_grid"),
                            ) {
                                items(displayProducts, key = { it.productId }) { product ->
                                    val shop = CustomerHomeProductSelector.resolveShop(
                                        shopsMap,
                                        product.shopDocId.ifBlank { product.ownerId },
                                        product.shopId,
                                    )
                                    val isOpen = shop?.let { ShopScheduleUtils.isShopOpenNow(it) } ?: false
                                    ProductMarketplaceCard(
                                        product = product,
                                        isShopOpen = isOpen,
                                        onClick = { onProductClick(product) },
                                        onShopClick = { onShopClick(product.shopDocId.ifBlank { product.ownerId }.ifBlank { product.shopId }) },
                                        resolvedCategory = CustomerHomeProductSelector.resolveCategoryName(product, activeCategoriesById),
                                    )
                                }
                            }
                        }
                    } else if (sections.newlyArrived.isEmpty() && sections.suggestedForYou.isEmpty()) {
                        EmptyStateView(
                            title = "No matching products",
                            subtitle = "Verified shop products will appear here as soon as shops publish them.",
                        )
                    } else {
                        LazyColumn(
                            state = homeFeedListState,
                            contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("customer_home_feed"),
                        ) {
                            item(key = "header_newly_arrived") {
                                CustomerHomeSectionHeader(
                                    title = "Newly Arrived Products",
                                    subtitle = "Latest listings from verified shops",
                                    icon = Icons.Filled.NewReleases,
                                    accentColor = MaterialTheme.colorScheme.primary,
                                    accentContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    headerTestTag = "section_newly_arrived",
                                    itemCount = sections.newlyArrived.size,
                                )
                            }

                            item(key = "row_newly_arrived") {
                                CustomerHomeHorizontalProductRow(
                                    products = sections.newlyArrived,
                                    shopsMap = shopsMap,
                                    activeCategoriesById = activeCategoriesById,
                                    listState = newlyArrivedRowState,
                                    rowTestTag = "newly_arrived_row",
                                    cardTagPrefix = "product_card_",
                                    emptyMessage = "New arrivals from verified shops will appear here shortly.",
                                    onProductClick = onProductClick,
                                    onShopClick = onShopClick,
                                )
                            }

                            item(key = "header_suggested_for_you") {
                                Spacer(modifier = Modifier.height(2.dp))
                                CustomerHomeSectionHeader(
                                    title = "Suggested For You",
                                    subtitle = "Popular & in-stock picks from active shops",
                                    icon = Icons.Filled.AutoAwesome,
                                    accentColor = MaterialTheme.colorScheme.secondary,
                                    accentContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    headerTestTag = "section_suggested_for_you",
                                    itemCount = sections.suggestedForYou.size,
                                )
                            }

                            item(key = "row_suggested_for_you") {
                                CustomerHomeHorizontalProductRow(
                                    products = sections.suggestedForYou,
                                    shopsMap = shopsMap,
                                    activeCategoriesById = activeCategoriesById,
                                    listState = suggestedRowState,
                                    rowTestTag = "suggested_for_you_row",
                                    cardTagPrefix = "suggested_product_card_",
                                    emptyMessage = "No in-stock suggestions available right now.",
                                    onProductClick = onProductClick,
                                    onShopClick = onShopClick,
                                )
                            }

                            if (sections.newlyArrived.size > 3) {
                                item(key = "header_explore_all") {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    CustomerHomeSectionHeader(
                                        title = "Explore All Products",
                                        subtitle = "Browse complete verified catalog",
                                        icon = Icons.Filled.Storefront,
                                        accentColor = MaterialTheme.colorScheme.tertiary,
                                        accentContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                        headerTestTag = "section_explore_all",
                                        itemCount = sections.newlyArrived.size,
                                    )
                                }

                                val chunked = sections.newlyArrived.chunked(3)
                                items(
                                    count = chunked.size,
                                    key = { idx -> "explore_row_${chunked[idx].firstOrNull()?.productId ?: idx}" },
                                ) { rowIdx ->
                                    CustomerHomeThreeColumnGridRow(
                                        rowProducts = chunked[rowIdx],
                                        shopsMap = shopsMap,
                                        activeCategoriesById = activeCategoriesById,
                                        cardTagPrefix = "explore_product_card_",
                                        onProductClick = onProductClick,
                                        onShopClick = onShopClick,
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

@Composable
private fun CustomerCartTab(
    cartItems: List<com.example.model.CartItem>,
    deliveryAddress: String,
    selectedPaymentMethod: PaymentMethod,
    isBusy: Boolean,
    onDeliveryAddressChange: (String) -> Unit,
    onUpdateQty: (String, Int) -> Unit,
    onSelectPaymentMethod: (PaymentMethod) -> Unit,
    onCheckout: (String) -> Unit,
) {
    if (cartItems.isEmpty()) {
        EmptyStateView(
            title = "Your cart is empty",
            subtitle = "Add products from verified Arun Bazaar shops to place an order.",
        )
        return
    }

    val total = cartItems.sumOf { it.product.discountedPrice * it.quantity }

    Column(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(cartItems, key = { it.product.productId }) { item ->
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OptimizedCloudinaryImage(
                            imageUrl = item.product.imageUrls.firstOrNull(),
                            contentDescription = item.product.productName,
                            maxWidthPx = 280,
                            modifier = Modifier
                                .size(68.dp)
                                .clip(RoundedCornerShape(12.dp)),
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.product.productName, style = MaterialTheme.typography.titleMedium)
                            Text(
                                item.product.shopName,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                formatInr(item.product.discountedPrice * item.quantity),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { onUpdateQty(item.product.productId, -1) }) {
                                Icon(Icons.Filled.Remove, contentDescription = "Decrease quantity")
                            }
                            Text(item.quantity.toString(), style = MaterialTheme.typography.titleMedium)
                            IconButton(onClick = { onUpdateQty(item.product.productId, 1) }) {
                                Icon(Icons.Filled.Add, contentDescription = "Increase quantity")
                            }
                        }
                    }
                }
            }

            item(key = "checkout_address_block") {
                OutlinedTextField(
                    value = deliveryAddress,
                    onValueChange = onDeliveryAddressChange,
                    label = { Text("Delivery Address *") },
                    modifier = Modifier.fillMaxWidth().testTag("checkout_address_input"),
                )
            }

            item(key = "checkout_payment_method_section") {
                PaymentMethodSection(
                    selectedMethod = selectedPaymentMethod,
                    orderAmount = total,
                    enabled = !isBusy,
                    onSelectMethod = onSelectPaymentMethod,
                )
            }
        }

        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp,
            shadowElevation = 6.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text("Order Total", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = selectedPaymentMethod.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("checkout_selected_method_label"),
                        )
                    }
                    Text(
                        formatInr(total),
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.testTag("checkout_total_amount"),
                    )
                }
                Button(
                    onClick = { onCheckout(deliveryAddress) },
                    enabled = !isBusy,
                    modifier = Modifier.fillMaxWidth().height(52.dp).testTag("place_order_button"),
                ) {
                    val buttonLabel = when {
                        isBusy -> "Processing..."
                        selectedPaymentMethod == PaymentMethod.UPI -> "Pay ${formatInr(total)} via UPI"
                        selectedPaymentMethod == PaymentMethod.RAZORPAY -> "Pay ${formatInr(total)} with Razorpay"
                        else -> "Place Order"
                    }
                    Text(buttonLabel)
                }
            }
        }
    }
}

@Composable
private fun CustomerOrdersTab(
    ordersState: UiState<List<Order>>,
    listState: LazyListState,
    onOrderClick: (Order) -> Unit,
    onCancelOrder: (String) -> Unit,
) {
    when (ordersState) {
        is UiState.Loading -> LoadingView("Loading your orders...")
        is UiState.Error -> Box(Modifier.padding(16.dp)) { ErrorBanner(ordersState.message) }
        is UiState.Success -> {
            if (ordersState.data.isEmpty()) {
                EmptyStateView(
                    title = "No orders yet",
                    subtitle = "Your placed orders and live delivery tracking will appear here.",
                )
            } else {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(ordersState.data, key = { it.orderId }) { order ->
                        val status = OrderStatus.fromRaw(order.orderStatus)
                        Card(
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("customer_order_card_${order.orderId}")
                                .clickable { onOrderClick(order) },
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(order.shopName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    StatusPill(
                                        text = status.label,
                                        backgroundColor = if (status == OrderStatus.DELIVERED) {
                                            StatusOpenGreen.copy(alpha = 0.14f)
                                        } else if (status == OrderStatus.CANCELLED) {
                                            StatusClosedRed.copy(alpha = 0.14f)
                                        } else {
                                            MaterialTheme.colorScheme.primaryContainer
                                        },
                                        contentColor = if (status == OrderStatus.DELIVERED) {
                                            StatusOpenGreen
                                        } else if (status == OrderStatus.CANCELLED) {
                                            StatusClosedRed
                                        } else {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        },
                                    )
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    "Order #${order.orderId.take(8)} • ${order.items.size} item(s) • ${formatInr(order.resolvedOrderAmount)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                Text(
                                    "Deliver to: ${order.deliveryAddress}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                OrderPaymentSummaryCard(order = order)
                                Spacer(modifier = Modifier.height(8.dp))
                                OrderItemsList(order = order)
                                if (status != OrderStatus.CANCELLED) {
                                    Spacer(modifier = Modifier.height(10.dp))
                                    OrderTrackingProgressBar(current = status)
                                }
                                if (status == OrderStatus.PLACED) {
                                    Spacer(modifier = Modifier.height(10.dp))
                                    OutlinedButton(
                                        onClick = { onCancelOrder(order.orderId) },
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Text("Cancel Order")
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

@Composable
private fun CustomerProfileTab(
    profile: UserProfile,
    ordersCount: Int,
    wishlistCount: Int,
    isBusy: Boolean,
    onOpenMyOrders: () -> Unit,
    onOpenWishlist: () -> Unit,
    onSaveProfile: (String, String, String, String) -> Unit,
    onSignOut: () -> Unit,
) {
    var fullName by rememberSaveable(profile.uid) { mutableStateOf(profile.fullName) }
    var phone by rememberSaveable(profile.uid) { mutableStateOf(profile.phone) }
    var address by rememberSaveable(profile.uid) { mutableStateOf(profile.address) }
    var pinCode by rememberSaveable(profile.uid) { mutableStateOf(profile.pinCode) }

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
                .testTag("customer_profile_header_card"),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer)
                            .testTag("customer_profile_default_avatar"),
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
                            text = profile.fullName.ifBlank { "Arun Bazaar User" },
                            style = MaterialTheme.typography.titleLarge,
                        )
                        if (profile.email.isNotBlank()) {
                            Text(
                                text = profile.email,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 84.dp)
                    .testTag("profile_my_orders_card")
                    .clickable(onClick = onOpenMyOrders),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Inventory2,
                            contentDescription = "My Orders",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "My Orders",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "$ordersCount Order${if (ordersCount == 1) "" else "s"}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }

            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 84.dp)
                    .testTag("profile_wishlist_card")
                    .clickable(onClick = onOpenWishlist),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFFE11D48).copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Favorite,
                            contentDescription = "Wishlist",
                            tint = Color(0xFFE11D48),
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Wishlist",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "$wishlistCount Saved",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        HorizontalDivider()
        OutlinedTextField(value = fullName, onValueChange = { fullName = it }, label = { Text("Full Name") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Mobile Number") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = address, onValueChange = { address = it }, label = { Text("Saved Address") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = pinCode, onValueChange = { pinCode = it }, label = { Text("PIN Code") }, modifier = Modifier.fillMaxWidth())
        Button(
            onClick = { onSaveProfile(fullName, phone, address, pinCode) },
            enabled = !isBusy,
            modifier = Modifier.fillMaxWidth().height(50.dp),
        ) {
            Text(if (isBusy) "Saving..." else "Save Profile")
        }
        OutlinedButton(
            onClick = onSignOut,
            modifier = Modifier.fillMaxWidth().height(50.dp),
        ) {
            Text("Logout")
        }
    }
}
