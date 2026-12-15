package com.example.ui.shop

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.example.R
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.core.ShopScheduleUtils
import com.example.core.UiState
import com.example.model.Category
import com.example.model.DeliveryPartner
import com.example.model.Order
import com.example.model.Product
import com.example.model.Shop
import com.example.model.UserProfile
import com.example.ui.components.EmptyStateView
import com.example.ui.components.ErrorBanner
import com.example.ui.components.FullScreenOrderDetailScreen
import com.example.ui.components.LoadingView
import com.example.ui.components.NotificationBellButton
import com.example.ui.customer.OrderPaymentSummaryCard
import com.example.ui.components.NotificationsSheet
import com.example.ui.components.OptimizedCloudinaryImage
import com.example.ui.components.OrderItemsList
import com.example.ui.components.PressAgainToExitBackHandler
import com.example.ui.components.ProductImageGallery
import com.example.ui.components.ProfileAvatarUploader
import com.example.ui.components.ShopOpenBadge
import com.example.ui.components.StatusPill
import com.example.ui.components.VerifiedShopBadge
import com.example.ui.components.formatInr
import com.example.ui.theme.StatusClosedRed
import com.example.ui.theme.StatusOpenGreen
import com.example.ui.theme.StatusWarningAmber

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShopOwnerDashboardScreen(
    profile: UserProfile,
    viewModel: ShopOwnerViewModel,
    onSignOut: () -> Unit,
) {
    val shopState by viewModel.shopState.collectAsStateWithLifecycle()
    val products by viewModel.products.collectAsStateWithLifecycle()
    val orders by viewModel.orders.collectAsStateWithLifecycle()
    val partners by viewModel.deliveryPartners.collectAsStateWithLifecycle()
    val categoriesState by viewModel.categoriesState.collectAsStateWithLifecycle()
    val notifications by viewModel.notifications.collectAsStateWithLifecycle()
    val selectedImages by viewModel.selectedImages.collectAsStateWithLifecycle()
    val isPublishing by viewModel.isPublishing.collectAsStateWithLifecycle()
    val editingImages by viewModel.editingImages.collectAsStateWithLifecycle()
    val isSavingEdit by viewModel.isSavingEdit.collectAsStateWithLifecycle()
    val editError by viewModel.editError.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()
    val moderationError by viewModel.moderationError.collectAsStateWithLifecycle()
    val profileUploadProgress by viewModel.profileUploadProgress.collectAsStateWithLifecycle()
    val profileUploadError by viewModel.profileUploadError.collectAsStateWithLifecycle()

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var showNotifications by remember { mutableStateOf(false) }
    var editingProduct by remember { mutableStateOf<Product?>(null) }
    var inspectingProduct by remember { mutableStateOf<Product?>(null) }
    var inspectingOrder by remember { mutableStateOf<Order?>(null) }

    val hasActiveOverlay = editingProduct != null || inspectingProduct != null || inspectingOrder != null || showNotifications
    val isVerifiedActive = (shopState as? UiState.Success)?.data?.let {
        it.verificationStatus == "VERIFIED" && it.shopStatus == "ACTIVE"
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
            viewModel.clearMessages()
        }
    }

    val loadedShop = (shopState as? UiState.Success)?.data
    LaunchedEffect(loadedShop?.shopDocId, loadedShop?.ownerId, loadedShop?.logoUrl, profile.photoUrl) {
        viewModel.syncShopLogoIfMissing(loadedShop, profile.photoUrl)
    }

    val unreadCount = notifications.count { !it.read }

    editingProduct?.let { prod ->
        EditProductScreen(
            product = prod,
            categoriesState = categoriesState,
            images = editingImages,
            isSaving = isSavingEdit,
            errorMessage = editError,
            onRetryCategories = viewModel::retryCategories,
            onAddImages = viewModel::addEditingImages,
            onRemoveImage = viewModel::removeEditingImage,
            onDismiss = {
                if (!isSavingEdit) editingProduct = null
            },
            onSave = { name, desc, catId, catName, priceRaw, discRaw, stockRaw ->
                viewModel.saveEditedProduct(prod, name, desc, catId, catName, priceRaw, discRaw, stockRaw) {
                    editingProduct = null
                }
            },
        )
        return
    }

    inspectingProduct?.let { prod ->
        val liveProd = products.firstOrNull { it.productId == prod.productId } ?: prod
        ShopOwnerProductDetailScreen(
            product = liveProd,
            onEdit = {
                viewModel.startEditingProduct(liveProd)
                editingProduct = liveProd
            },
            onDelete = {
                viewModel.deleteProduct(liveProd.productId)
                inspectingProduct = null
            },
            onBack = { inspectingProduct = null },
        )
        return
    }

    inspectingOrder?.let { ord ->
        val liveOrder = orders.firstOrNull { it.orderId == ord.orderId } ?: ord
        FullScreenOrderDetailScreen(
            order = liveOrder,
            onBack = { inspectingOrder = null },
        )
        return
    }

    when (val sState = shopState) {
        is UiState.Loading -> Scaffold { LoadingView("Loading shop status...", Modifier.padding(it)) }
        is UiState.Error -> Scaffold { Box(Modifier.padding(it).padding(20.dp)) { ErrorBanner(sState.message) } }
        is UiState.Success -> {
            val shop = sState.data
            if (shop == null || shop.verificationStatus != "VERIFIED" || shop.shopStatus != "ACTIVE") {
                ShopStatusGateScreen(
                    shop = shop,
                    onSignOut = onSignOut,
                )
                return
            }

            Scaffold(
                topBar = {
                    TopAppBar(
                        title = {
                            Column {
                                Text(shop.shopName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                Text(
                                    text = "ID: ${shop.shopId}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = StatusOpenGreen,
                                )
                            }
                        },
                        actions = {
                            NotificationBellButton(unreadCount, onClick = { showNotifications = true })
                            IconButton(onClick = onSignOut, modifier = Modifier.testTag("shop_logout_button")) {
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
                        )
                        NavigationBarItem(
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            icon = { Icon(Icons.Filled.Upload, contentDescription = "Upload") },
                            label = { Text("Upload") },
                            modifier = Modifier.testTag("nav_shop_upload"),
                        )
                        NavigationBarItem(
                            selected = selectedTab == 2,
                            onClick = { selectedTab = 2 },
                            icon = { Icon(Icons.Filled.Inventory2, contentDescription = "Products") },
                            label = { Text("Products") },
                            modifier = Modifier.testTag("nav_shop_products"),
                        )
                        NavigationBarItem(
                            selected = selectedTab == 3,
                            onClick = { selectedTab = 3 },
                            icon = { Icon(Icons.AutoMirrored.Filled.ReceiptLong, contentDescription = "Orders") },
                            label = { Text("Orders") },
                        )
                        NavigationBarItem(
                            selected = selectedTab == 4,
                            onClick = { selectedTab = 4 },
                            icon = { Icon(Icons.Filled.Schedule, contentDescription = "Timings") },
                            label = { Text("Timings") },
                        )
                    }
                },
            ) { innerPadding ->
                Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                    when (selectedTab) {
                        0 -> ShopOverviewTab(
                            profile = profile,
                            shop = shop,
                            products = products,
                            orders = orders,
                            profileUploadProgress = profileUploadProgress,
                            profileUploadError = profileUploadError,
                            onUploadProfilePhoto = viewModel::uploadProfilePhoto,
                            onRetryProfilePhoto = viewModel::retryProfilePhotoUpload,
                            onSignOut = onSignOut,
                        )
                        1 -> ShopUploadProductTab(
                            categoriesState = categoriesState,
                            selectedImages = selectedImages,
                            isPublishing = isPublishing,
                            moderationError = moderationError,
                            onAddImages = viewModel::addSelectedImages,
                            onRemoveImage = viewModel::removeSelectedImage,
                            onRetryCategories = viewModel::retryCategories,
                            onPublish = { name, desc, catId, catName, price, disc, stock, onSuccessReset ->
                                viewModel.publishProduct(shop, name, desc, catId, catName, price, disc, stock) {
                                    onSuccessReset()
                                    selectedTab = 2
                                }
                            },
                        )
                        2 -> ShopMyProductsTab(
                            products = products,
                            onInspect = { prod -> inspectingProduct = prod },
                            onEdit = { prod ->
                                viewModel.startEditingProduct(prod)
                                editingProduct = prod
                            },
                            onDelete = viewModel::deleteProduct,
                        )
                        3 -> ShopOrdersTab(
                            shopId = shop.shopId,
                            orders = orders,
                            partners = partners,
                            onOrderClick = { ord -> inspectingOrder = ord },
                            onUpdateOrder = viewModel::updateOrderStatus,
                        )
                        4 -> ShopTimingsTab(
                            shop = shop,
                            onSave = { openT, closeT, days, holiday, manualClosed ->
                                viewModel.updateShopTimings(
                                    shop.shopDocId.ifBlank { shop.ownerId }, openT, closeT, days, holiday, manualClosed
                                )
                            },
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
private fun ShopStatusGateScreen(
    shop: Shop?,
    onSignOut: () -> Unit,
) {
    val status = shop?.verificationStatus ?: "PENDING_APPROVAL"
    val isRejected = status == "REJECTED"
    val isSuspended = shop?.shopStatus == "SUSPENDED"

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
                contentDescription = status,
                tint = if (isRejected || isSuspended) StatusClosedRed else StatusWarningAmber,
                modifier = Modifier.size(64.dp),
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = when {
                    isSuspended -> "Shop Suspended"
                    isRejected -> "Shop Registration Rejected"
                    else -> "Approval Pending"
                },
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = when {
                    isSuspended -> "Your shop has been suspended by Admin. Product publishing and listings are currently disabled."
                    isRejected -> "Reason: ${shop?.rejectionReason?.ifBlank { "Does not meet verification guidelines." }}"
                    else -> "Your shop registration has been successfully submitted.\n\nYour account is currently pending admin approval. You will be able to upload products after your shop is verified."
                },
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (shop != null) {
                Spacer(modifier = Modifier.height(20.dp))
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Shop Details", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("Shop Name: ${shop.shopName}")
                        Text("Category: ${shop.category}")
                        Text("Address: ${shop.shopAddress}")
                        Text("Phone: ${shop.phone}")
                        StatusPill(
                            text = if (isSuspended) "SUSPENDED" else shop.verificationStatus,
                            backgroundColor = if (isRejected || isSuspended) StatusClosedRed.copy(alpha = 0.14f) else StatusWarningAmber.copy(alpha = 0.14f),
                            contentColor = if (isRejected || isSuspended) StatusClosedRed else StatusWarningAmber,
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(24.dp))
            OutlinedButton(
                onClick = onSignOut,
                modifier = Modifier.fillMaxWidth().height(50.dp),
            ) {
                Text("Logout")
            }
        }
    }
}

@Composable
private fun ShopOverviewTab(
    profile: UserProfile,
    shop: Shop,
    products: List<Product>,
    orders: List<Order>,
    profileUploadProgress: Float?,
    profileUploadError: String?,
    onUploadProfilePhoto: (Uri) -> Unit,
    onRetryProfilePhoto: () -> Unit,
    onSignOut: () -> Unit,
) {
    val totalSales = orders.filter { it.orderStatus != "CANCELLED" }.sumOf { it.totalAmount }
    val isOpenNow = ShopScheduleUtils.isShopOpenNow(shop)

    val resolvedAvatarProfile = remember(profile, shop.logoUrl, shop.photoUrl) {
        profile.copy(photoUrl = shop.resolvedLogoUrl.ifBlank { profile.photoUrl })
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ProfileAvatarUploader(
            profile = resolvedAvatarProfile,
            uploadProgress = profileUploadProgress,
            uploadError = profileUploadError,
            onPickPhoto = onUploadProfilePhoto,
            onRetryUpload = onRetryProfilePhoto,
        )

        ShopUniqueIdCard(
            shop = shop,
            isOpenNow = isOpenNow,
        )

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatCard("Products", products.size.toString(), Modifier.weight(1f))
            StatCard("Orders", orders.size.toString(), Modifier.weight(1f))
            StatCard("Sales", formatInr(totalSales), Modifier.weight(1f))
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Shop Profile", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("Category: ${shop.category}")
                Text("Address: ${shop.shopAddress} ${shop.pinCode}")
                Text("Phone: ${shop.phone}")
                Text("Hours: ${shop.openingTime} - ${shop.closingTime}")
                Text("Working Days: ${shop.workingDays.joinToString(", ")}")
            }
        }

        OutlinedButton(onClick = onSignOut, modifier = Modifier.fillMaxWidth().height(48.dp)) {
            Text("Logout")
        }
    }
}

@Composable
internal fun ShopUniqueIdCard(
    shop: Shop,
    isOpenNow: Boolean,
) {
    val context = LocalContext.current
    val copyLabel = stringResource(R.string.copy_shop_id)
    val shareLabel = stringResource(R.string.share_shop_id)
    val copiedToast = stringResource(R.string.shop_id_copied_toast)

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = shop.shopName,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(8.dp))
                ShopOpenBadge(isOpenNow = isOpenNow)
            }

            VerifiedShopBadge(shopId = shop.shopId)

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Unique Shop ID",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = shop.shopId.ifBlank { "Pending Generation" },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.testTag("shop_owner_unique_id_text"),
                    )
                }
            }

            Text(
                text = "Share this permanent Shop ID with your Delivery Partners so they can link to your shop during registration.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        clipboard?.setPrimaryClip(ClipData.newPlainText("Shop ID", shop.shopId))
                        Toast.makeText(context, copiedToast, Toast.LENGTH_SHORT).show()
                    },
                    enabled = shop.shopId.isNotBlank(),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("copy_shop_id_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.ContentCopy,
                        contentDescription = copyLabel,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(copyLabel)
                }

                Button(
                    onClick = {
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, "Arun Bazaar Shop ID - ${shop.shopName}")
                            putExtra(
                                Intent.EXTRA_TEXT,
                                "Join ${shop.shopName} on Arun Bazaar as a Delivery Partner using Shop Owner Unique ID: ${shop.shopId}",
                            )
                        }
                        val chooser = Intent.createChooser(shareIntent, shareLabel)
                        if (context !is Activity) {
                            chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        context.startActivity(chooser)
                    },
                    enabled = shop.shopId.isNotBlank(),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("share_shop_id_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Share,
                        contentDescription = shareLabel,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(shareLabel)
                }
            }
        }
    }
}

@Composable
private fun StatCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(modifier = Modifier.height(4.dp))
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun ProductImagePickerCard(
    images: List<ProductImageUploadItem>,
    isBusy: Boolean,
    onAddImages: (List<Uri>) -> Unit,
    onRemoveImage: (String) -> Unit,
) {
    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 5)
    ) { uris ->
        onAddImages(uris)
    }

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Product Images (${images.size}/5)", style = MaterialTheme.typography.titleMedium)
                OutlinedButton(
                    onClick = {
                        picker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    enabled = images.size < 5 && !isBusy,
                    modifier = Modifier.testTag("choose_image_button"),
                ) {
                    Icon(Icons.Filled.AddPhotoAlternate, contentDescription = "Choose Image")
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (images.isEmpty()) "CHOOSE IMAGE" else "+ Add / Replace")
                }
            }

            if (images.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(images, key = { it.key }) { img ->
                        val isError = img.status == UploadItemStatus.FAILED
                        Box(
                            modifier = Modifier
                                .size(112.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .border(
                                    width = if (isError) 2.dp else 1.dp,
                                    color = when {
                                        isError -> StatusClosedRed
                                        img.status == UploadItemStatus.UPLOADED -> StatusOpenGreen
                                        else -> MaterialTheme.colorScheme.outline
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                )
                        ) {
                            if (img.localUri != null) {
                                AsyncImage(
                                    model = img.localUri,
                                    contentDescription = "Selected product image",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                OptimizedCloudinaryImage(
                                    imageUrl = img.remoteUrl,
                                    contentDescription = "Existing product image",
                                    maxWidthPx = 300,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }

                            if (!isBusy) {
                                IconButton(
                                    onClick = { onRemoveImage(img.key) },
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(4.dp)
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .background(Color.Black.copy(alpha = 0.65f))
                                        .testTag("remove_image_button"),
                                ) {
                                    Icon(
                                        Icons.Filled.Close,
                                        contentDescription = "Remove image",
                                        tint = Color.White,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }

                            when (img.status) {
                                UploadItemStatus.UPLOADING -> {
                                    Column(
                                        modifier = Modifier
                                            .align(Alignment.BottomCenter)
                                            .fillMaxWidth()
                                            .background(Color.Black.copy(alpha = 0.72f))
                                            .padding(6.dp)
                                    ) {
                                        LinearProgressIndicator(
                                            progress = { img.progress.coerceIn(0f, 1f) },
                                            modifier = Modifier.fillMaxWidth(),
                                            color = Color.White,
                                        )
                                        Text(
                                            "${(img.progress * 100).toInt()}%",
                                            color = Color.White,
                                            style = MaterialTheme.typography.labelSmall,
                                        )
                                    }
                                }
                                UploadItemStatus.UPLOADED -> {
                                    Surface(
                                        color = StatusOpenGreen.copy(alpha = 0.88f),
                                        shape = CircleShape,
                                        modifier = Modifier.align(Alignment.BottomStart).padding(6.dp),
                                    ) {
                                        Icon(
                                            Icons.Filled.CheckCircle,
                                            contentDescription = "Uploaded",
                                            tint = Color.White,
                                            modifier = Modifier.padding(2.dp).size(14.dp),
                                        )
                                    }
                                }
                                UploadItemStatus.FAILED -> {
                                    Surface(
                                        color = StatusClosedRed,
                                        modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
                                    ) {
                                        Text(
                                            text = "Failed",
                                            color = Color.White,
                                            style = MaterialTheme.typography.labelSmall,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        )
                                    }
                                }
                                UploadItemStatus.IDLE -> Unit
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
private fun ProductCategoryDropdown(
    categoriesState: UiState<List<Category>>,
    selectedCategoryId: String,
    selectedCategoryName: String,
    enabled: Boolean,
    onSelectCategory: (Category) -> Unit,
    onSyncRenamedCategory: (String) -> Unit,
    onClearMissingSelection: (() -> Unit)?,
    onRetryCategories: () -> Unit,
    allowDeletedFallbackNotice: Boolean = false,
) {
    LaunchedEffect(categoriesState, selectedCategoryId) {
        if (categoriesState is UiState.Success && selectedCategoryId.isNotBlank()) {
            val activeMatch = categoriesState.data.firstOrNull { it.categoryId == selectedCategoryId }
            if (activeMatch != null) {
                if (activeMatch.categoryName != selectedCategoryName) {
                    onSyncRenamedCategory(activeMatch.categoryName)
                }
            } else {
                onClearMissingSelection?.invoke()
            }
        }
    }

    when (categoriesState) {
        is UiState.Loading -> {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surface,
                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("product_category_loading"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text(
                        text = "Loading categories...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        is UiState.Error -> {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = StatusClosedRed.copy(alpha = 0.1f),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("product_category_error"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = categoriesState.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = StatusClosedRed,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = onRetryCategories,
                        modifier = Modifier.testTag("product_category_retry_button"),
                    ) {
                        Text("Retry")
                    }
                }
            }
        }
        is UiState.Success -> {
            val categories = categoriesState.data
            if (categories.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = StatusWarningAmber.copy(alpha = 0.12f),
                    border = androidx.compose.foundation.BorderStroke(1.dp, StatusWarningAmber.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("product_category_empty_message"),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "No categories available",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "Ask Admin to add categories in Category Management before publishing products.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                var expanded by remember { mutableStateOf(false) }
                val isSelectedMissing = selectedCategoryName.isNotBlank() && categories.none {
                    (selectedCategoryId.isNotBlank() && it.categoryId == selectedCategoryId) ||
                        it.categoryName.equals(selectedCategoryName, ignoreCase = true)
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    ExposedDropdownMenuBox(
                        expanded = expanded && enabled,
                        onExpandedChange = { if (enabled) expanded = !expanded },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        OutlinedTextField(
                            value = selectedCategoryName,
                            onValueChange = {},
                            readOnly = true,
                            enabled = enabled,
                            singleLine = true,
                            label = { Text("Product Category *") },
                            placeholder = { Text("Select category") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                            colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors(),
                            modifier = Modifier
                                .menuAnchor(MenuAnchorType.PrimaryNotEditable, enabled = enabled)
                                .fillMaxWidth()
                                .testTag("product_category_dropdown"),
                        )
                        ExposedDropdownMenu(
                            expanded = expanded && enabled,
                            onDismissRequest = { expanded = false },
                        ) {
                            categories.forEach { cat ->
                                DropdownMenuItem(
                                    text = { Text(cat.categoryName) },
                                    onClick = {
                                        onSelectCategory(cat)
                                        expanded = false
                                    },
                                    contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding,
                                    modifier = Modifier.testTag("product_category_option_${cat.categoryId}"),
                                )
                            }
                        }
                    }
                    if (allowDeletedFallbackNotice && isSelectedMissing) {
                        Text(
                            text = "Previous category \"$selectedCategoryName\" was removed by Admin. You may keep it or choose a new active category.",
                            style = MaterialTheme.typography.labelSmall,
                            color = StatusWarningAmber,
                            modifier = Modifier.testTag("edit_product_deleted_category_notice"),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ShopUploadProductTab(
    categoriesState: UiState<List<Category>>,
    selectedImages: List<ProductImageUploadItem>,
    isPublishing: Boolean,
    moderationError: String?,
    onAddImages: (List<Uri>) -> Unit,
    onRemoveImage: (String) -> Unit,
    onRetryCategories: () -> Unit,
    onPublish: (String, String, String, String, String, String, String, () -> Unit) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf("") }
    var description by rememberSaveable { mutableStateOf("") }
    var selectedCategoryId by rememberSaveable { mutableStateOf("") }
    var selectedCategoryName by rememberSaveable { mutableStateOf("") }
    var price by rememberSaveable { mutableStateOf("") }
    var discount by rememberSaveable { mutableStateOf("0") }
    var stock by rememberSaveable { mutableStateOf("10") }

    val hasFailedUpload = selectedImages.any { it.status == UploadItemStatus.FAILED }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Upload New Product", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(
            "Select up to 5 product images. Images are validated, resized, compressed, and uploaded via Cloudinary.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        if (!moderationError.isNullOrBlank()) {
            ErrorBanner(message = moderationError)
        }

        ProductImagePickerCard(
            images = selectedImages,
            isBusy = isPublishing,
            onAddImages = onAddImages,
            onRemoveImage = onRemoveImage,
        )

        OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Product Name *") }, modifier = Modifier.fillMaxWidth().testTag("product_name_input"))
        OutlinedTextField(value = description, onValueChange = { description = it }, label = { Text("Product Description *") }, minLines = 3, modifier = Modifier.fillMaxWidth().testTag("product_desc_input"))
        ProductCategoryDropdown(
            categoriesState = categoriesState,
            selectedCategoryId = selectedCategoryId,
            selectedCategoryName = selectedCategoryName,
            enabled = !isPublishing,
            onSelectCategory = { cat ->
                selectedCategoryId = cat.categoryId
                selectedCategoryName = cat.categoryName
            },
            onSyncRenamedCategory = { updatedName ->
                selectedCategoryName = updatedName
            },
            onClearMissingSelection = {
                selectedCategoryId = ""
                selectedCategoryName = ""
            },
            onRetryCategories = onRetryCategories,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(value = price, onValueChange = { price = it }, label = { Text("Price (₹) *") }, modifier = Modifier.weight(1f).testTag("product_price_input"))
            OutlinedTextField(value = discount, onValueChange = { discount = it }, label = { Text("Discount (%)") }, modifier = Modifier.weight(1f))
            OutlinedTextField(value = stock, onValueChange = { stock = it }, label = { Text("Stock *") }, modifier = Modifier.weight(1f))
        }

        Button(
            onClick = {
                onPublish(name, description, selectedCategoryId, selectedCategoryName, price, discount, stock) {
                    name = ""
                    description = ""
                    selectedCategoryId = ""
                    selectedCategoryName = ""
                    price = ""
                    discount = "0"
                    stock = "10"
                }
            },
            enabled = !isPublishing,
            modifier = Modifier.fillMaxWidth().height(54.dp).testTag("publish_product_button"),
        ) {
            if (isPublishing) {
                CircularProgressIndicator(modifier = Modifier.size(22.dp), color = Color.White, strokeWidth = 2.dp)
                Spacer(modifier = Modifier.width(10.dp))
                Text("Uploading Images...")
            } else if (hasFailedUpload) {
                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("RETRY FAILED UPLOADS & PUBLISH")
            } else {
                Text("PUBLISH PRODUCT")
            }
        }
    }
}

@Composable
private fun ShopMyProductsTab(
    products: List<Product>,
    onInspect: (Product) -> Unit,
    onEdit: (Product) -> Unit,
    onDelete: (String) -> Unit,
) {
    if (products.isEmpty()) {
        EmptyStateView(
            title = "No products published yet",
            subtitle = "Use the Upload tab to add products to your verified shop.",
        )
        return
    }
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(products, key = { it.productId }) { product ->
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onInspect(product) }
                    .testTag("shop_product_card_${product.productId}"),
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OptimizedCloudinaryImage(
                        imageUrl = product.imageUrls.firstOrNull(),
                        contentDescription = product.productName,
                        maxWidthPx = 280,
                        modifier = Modifier
                            .size(72.dp)
                            .clip(RoundedCornerShape(12.dp)),
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(product.productName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("${formatInr(product.discountedPrice)} • Stock: ${product.stock} • ${product.imageUrls.size} photo(s)")
                        StatusPill(
                            text = product.productStatus,
                            backgroundColor = if (product.productStatus == "ACTIVE") StatusOpenGreen.copy(alpha = 0.12f) else StatusClosedRed.copy(alpha = 0.12f),
                            contentColor = if (product.productStatus == "ACTIVE") StatusOpenGreen else StatusClosedRed,
                        )
                    }
                    IconButton(onClick = { onEdit(product) }, modifier = Modifier.testTag("edit_product_${product.productId}")) {
                        Icon(Icons.Filled.Edit, contentDescription = "Edit product & images")
                    }
                    IconButton(onClick = { onDelete(product.productId) }) {
                        Icon(Icons.Filled.Delete, contentDescription = "Delete product", tint = StatusClosedRed)
                    }
                }
            }
        }
    }
}

@Composable
private fun ShopOrdersTab(
    shopId: String,
    orders: List<Order>,
    partners: List<DeliveryPartner>,
    onOrderClick: (Order) -> Unit,
    onUpdateOrder: (String, String, String) -> Unit,
) {
    if (orders.isEmpty()) {
        EmptyStateView(title = "No shop orders yet", subtitle = "Incoming customer orders will appear here.", showIllustration = false)
        return
    }
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(orders, key = { it.orderId }) { order ->
            var selectedPartnerId by remember(order.orderId, order.deliveryPartnerId, partners) {
                mutableStateOf(order.deliveryPartnerId.ifBlank { partners.firstOrNull()?.partnerId.orEmpty() })
            }
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOrderClick(order) }
                    .testTag("shop_order_card_${order.orderId}"),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Order #${order.orderId.take(8)}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        StatusPill(
                            text = order.orderStatus,
                            backgroundColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                    Text("Customer: ${order.customerName} (${order.customerPhone})")
                    Text("Address: ${order.deliveryAddress}")
                    Text("Total: ${formatInr(order.resolvedOrderAmount)} • ${order.items.size} item(s)", fontWeight = FontWeight.SemiBold)
                    OrderPaymentSummaryCard(order = order)
                    Spacer(modifier = Modifier.height(2.dp))
                    OrderItemsList(order = order)

                    if (order.orderStatus !in listOf("DELIVERED", "CANCELLED")) {
                        if (partners.isNotEmpty()) {
                            Text("Assign Delivery Partner:", style = MaterialTheme.typography.labelMedium)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(partners, key = { it.partnerId }) { p ->
                                    FilterChip(
                                        selected = selectedPartnerId == p.partnerId,
                                        onClick = { selectedPartnerId = p.partnerId },
                                        label = { Text(p.fullName) },
                                    )
                                }
                            }
                        } else {
                            Text(
                                text = "No verified delivery partners linked to ${shopId.ifBlank { "this shop" }} yet.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.testTag("shop_no_linked_partners_text"),
                            )
                        }
                    }

                    if (order.orderStatus !in listOf("DELIVERED", "CANCELLED")) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (order.orderStatus == "PLACED") {
                                Button(onClick = { onUpdateOrder(order.orderId, "CONFIRMED", selectedPartnerId) }) {
                                    Text("Confirm")
                                }
                            }
                            if (order.orderStatus in listOf("PLACED", "CONFIRMED")) {
                                OutlinedButton(onClick = { onUpdateOrder(order.orderId, "PACKED", selectedPartnerId) }) {
                                    Text("Mark Packed")
                                }
                            }
                            if (order.orderStatus in listOf("CONFIRMED", "PACKED")) {
                                Button(
                                    onClick = { onUpdateOrder(order.orderId, "OUT_FOR_DELIVERY", selectedPartnerId) },
                                    enabled = selectedPartnerId.isNotBlank(),
                                ) {
                                    Text("Dispatch")
                                }
                            }
                            if (order.orderStatus in listOf("PLACED", "CONFIRMED")) {
                                OutlinedButton(
                                    onClick = { onUpdateOrder(order.orderId, "CANCELLED", order.deliveryPartnerId) },
                                    modifier = Modifier.testTag("shop_cancel_order_button"),
                                ) {
                                    Text("Cancel", color = MaterialTheme.colorScheme.error)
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
private fun ShopTimingsTab(
    shop: Shop,
    onSave: (String, String, List<String>, String, Boolean) -> Unit,
) {
    var openingTime by rememberSaveable(shop.ownerId) { mutableStateOf(shop.openingTime) }
    var closingTime by rememberSaveable(shop.ownerId) { mutableStateOf(shop.closingTime) }
    var weeklyHoliday by rememberSaveable(shop.ownerId) { mutableStateOf(shop.weeklyHoliday) }
    var manuallyClosed by rememberSaveable(shop.ownerId) { mutableStateOf(shop.manuallyClosed) }
    var workingDays by remember(shop.ownerId) { mutableStateOf(shop.workingDays) }

    val allDays = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Shop Opening & Closing Hours", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Manual Shop Close Override", style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (manuallyClosed) "Shop is manually CLOSED to customers" else "Shop follows scheduled hours",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = manuallyClosed,
                    onCheckedChange = { manuallyClosed = it },
                    modifier = Modifier.testTag("shop_manual_close_switch"),
                )
            }
        }

        OutlinedTextField(value = openingTime, onValueChange = { openingTime = it }, label = { Text("Opening Time (e.g., 09:00 AM)") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = closingTime, onValueChange = { closingTime = it }, label = { Text("Closing Time (e.g., 09:00 PM)") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = weeklyHoliday, onValueChange = { weeklyHoliday = it }, label = { Text("Weekly Holiday") }, modifier = Modifier.fillMaxWidth())

        Text("Working Days", style = MaterialTheme.typography.titleMedium)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(allDays) { day ->
                val selected = workingDays.contains(day)
                FilterChip(
                    selected = selected,
                    onClick = {
                        workingDays = if (selected) workingDays - day else workingDays + day
                    },
                    label = { Text(day) },
                )
            }
        }

        Button(
            onClick = { onSave(openingTime, closingTime, workingDays, weeklyHoliday, manuallyClosed) },
            modifier = Modifier.fillMaxWidth().height(52.dp).testTag("save_shop_timings_button"),
        ) {
            Text("Save Shop Timings & Status")
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ShopOwnerProductDetailScreen(
    product: Product,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .testTag("shop_owner_product_detail_screen"),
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
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        OutlinedButton(
                            onClick = onDelete,
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        ) {
                            Icon(Icons.Filled.Delete, contentDescription = null, tint = StatusClosedRed)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Delete", color = StatusClosedRed)
                        }
                        Button(
                            onClick = onEdit,
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        ) {
                            Icon(Icons.Filled.Edit, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Edit Product")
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
                Text("Available Stock: ${product.stock}", style = MaterialTheme.typography.titleMedium)
                Text("Category: ${product.resolvedCategoryName.ifBlank { "Uncategorized" }}", style = MaterialTheme.typography.bodyMedium)
                HorizontalDivider()
                Text("Product Description", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(product.description, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditProductScreen(
    product: Product,
    categoriesState: UiState<List<Category>>,
    images: List<ProductImageUploadItem>,
    isSaving: Boolean,
    errorMessage: String?,
    onRetryCategories: () -> Unit,
    onAddImages: (List<Uri>) -> Unit,
    onRemoveImage: (String) -> Unit,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String, String, String, String) -> Unit,
) {
    BackHandler(enabled = !isSaving, onBack = onDismiss)

    var name by remember(product.productId) { mutableStateOf(product.productName) }
    var description by remember(product.productId) { mutableStateOf(product.description) }
    var selectedCategoryId by remember(product.productId) { mutableStateOf(product.categoryId) }
    var selectedCategoryName by remember(product.productId) { mutableStateOf(product.resolvedCategoryName) }
    var price by remember(product.productId) { mutableStateOf(product.price.toString()) }
    var discount by remember(product.productId) { mutableStateOf(product.discount.toString()) }
    var stock by remember(product.productId) { mutableStateOf(product.stock.toString()) }
    val hasFailedUpload = images.any { it.status == UploadItemStatus.FAILED }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .testTag("edit_product_full_screen"),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Edit Product & Images", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(
                        onClick = onDismiss,
                        enabled = !isSaving,
                        modifier = Modifier.testTag("detail_back_button"),
                    ) {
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
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        OutlinedButton(
                            onClick = onDismiss,
                            enabled = !isSaving,
                            modifier = Modifier.weight(1f).heightIn(min = 50.dp),
                        ) {
                            Text("Cancel")
                        }
                        Button(
                            onClick = { onSave(name, description, selectedCategoryId, selectedCategoryName, price, discount, stock) },
                            enabled = !isSaving,
                            modifier = Modifier.weight(1.4f).heightIn(min = 50.dp).testTag("save_edited_product_button"),
                        ) {
                            if (isSaving) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Uploading & Saving...")
                            } else if (hasFailedUpload) {
                                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Retry Upload & Save")
                            } else {
                                Text("Save Changes")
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
                    .widthIn(max = 760.dp)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    "Remove existing photos or add replacement images (1–5 photos). New images are validated, compressed, and uploaded to Cloudinary before saving.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (!errorMessage.isNullOrBlank()) {
                    ErrorBanner(message = errorMessage)
                }

                ProductImagePickerCard(
                    images = images,
                    isBusy = isSaving,
                    onAddImages = onAddImages,
                    onRemoveImage = onRemoveImage,
                )

                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name *") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = description, onValueChange = { description = it }, label = { Text("Description *") }, minLines = 3, modifier = Modifier.fillMaxWidth())
                ProductCategoryDropdown(
                    categoriesState = categoriesState,
                    selectedCategoryId = selectedCategoryId,
                    selectedCategoryName = selectedCategoryName,
                    enabled = !isSaving,
                    onSelectCategory = { cat ->
                        selectedCategoryId = cat.categoryId
                        selectedCategoryName = cat.categoryName
                    },
                    onSyncRenamedCategory = { updatedName ->
                        selectedCategoryName = updatedName
                    },
                    onClearMissingSelection = null,
                    onRetryCategories = onRetryCategories,
                    allowDeletedFallbackNotice = true,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = price, onValueChange = { price = it }, label = { Text("Price (₹) *") }, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = discount, onValueChange = { discount = it }, label = { Text("Discount %") }, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = stock, onValueChange = { stock = it }, label = { Text("Stock *") }, modifier = Modifier.weight(1f))
                }
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }
}
