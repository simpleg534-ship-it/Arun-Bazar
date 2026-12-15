package com.example.ui.customer

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AddShoppingCart
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.LocalOffer
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.ProductShareUtils
import com.example.core.ShopScheduleUtils
import com.example.core.UiState
import com.example.model.Category
import com.example.model.Order
import com.example.model.OrderStatus
import com.example.model.Product
import com.example.model.Shop
import com.example.model.WishlistItem
import com.example.ui.components.EmptyStateView
import com.example.ui.components.ErrorBanner
import com.example.ui.components.LoadingView
import com.example.ui.components.OptimizedCloudinaryImage
import com.example.ui.components.OrderItemsList
import com.example.ui.components.OrderTrackingProgressBar
import com.example.ui.components.ProductImageGallery
import com.example.ui.components.ProductMarketplaceCard
import com.example.ui.components.ShopLogoAvatar
import com.example.ui.components.ShopMetadataCard
import com.example.ui.components.ShopOpenBadge
import com.example.ui.components.StatusPill
import com.example.ui.components.VerifiedShopBadge
import com.example.ui.components.formatInr
import com.example.ui.theme.StatusClosedRed
import com.example.ui.theme.StatusInfoBlue
import com.example.ui.theme.StatusOpenGreen

private val FlipkartOrangeAccent = Color(0xFFFF681A)
private val FlipkartDarkInk = Color(0xFF111827)
private val FlipkartMutedGray = Color(0xFF6B7280)
private val FlipkartHairlineDivider = Color(0xFFE5E7EB)
private val FlipkartSectionBg = Color(0xFFF8FAFC)

private val HeartPlusIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "HeartPlus",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.9f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(13.5f, 4.2f)
            curveTo(12.9f, 4.5f, 12.4f, 4.9f, 12.0f, 5.5f)
            curveTo(10.9f, 4.1f, 9.2f, 3.3f, 7.4f, 3.3f)
            curveTo(4.6f, 3.3f, 2.4f, 5.6f, 2.4f, 8.5f)
            curveTo(2.4f, 12.1f, 5.5f, 14.9f, 10.6f, 19.4f)
            lineTo(12.0f, 20.6f)
            lineTo(13.4f, 19.4f)
            curveTo(17.1f, 16.2f, 20.0f, 13.7f, 21.1f, 11.2f)
        }
        path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 2.0f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(18.5f, 3.0f)
            lineTo(18.5f, 9.0f)
            moveTo(15.5f, 6.0f)
            lineTo(21.5f, 6.0f)
        }
    }.build()
}

sealed interface CustomerDetailRoute {
    data class ProductDetail(val product: Product) : CustomerDetailRoute
    data class ShopDetail(val shop: Shop) : CustomerDetailRoute
    data class OrderDetail(val order: Order) : CustomerDetailRoute
    data object MyOrders : CustomerDetailRoute
    data object Wishlist : CustomerDetailRoute
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomerProductDetailScreen(
    product: Product,
    shop: Shop?,
    isShopOpen: Boolean,
    cartCount: Int,
    snackbarHostState: SnackbarHostState,
    onAddToCart: () -> Unit,
    onBuyNow: () -> Unit,
    onOpenCart: () -> Unit,
    onViewShop: (() -> Unit)?,
    onBack: () -> Unit,
    isWishlisted: Boolean = false,
    isWishlistBusy: Boolean = false,
    onToggleWishlist: () -> Unit = {},
    onShare: (() -> Unit)? = null,
    resolvedCategoryName: String = product.resolvedCategoryName,
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val heartScale by animateFloatAsState(
        targetValue = if (isWishlisted) 1.15f else 1.0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "wishlist_heart_scale",
    )

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .testTag("product_detail_screen"),
        containerColor = Color.White,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            Column {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.White,
                        titleContentColor = FlipkartDarkInk,
                        navigationIconContentColor = FlipkartDarkInk,
                        actionIconContentColor = FlipkartDarkInk,
                    ),
                    title = {
                        Column {
                            Text(
                                text = "Product Details",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                            )
                            if (resolvedCategoryName.isNotBlank()) {
                                Text(
                                    text = resolvedCategoryName,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = FlipkartMutedGray,
                                )
                            }
                        }
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("detail_back_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                            )
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = onOpenCart,
                            modifier = Modifier.testTag("detail_cart_button"),
                        ) {
                            BadgedBox(
                                badge = {
                                    if (cartCount > 0) {
                                        Badge(containerColor = FlipkartOrangeAccent) {
                                            Text(cartCount.toString(), color = Color.White)
                                        }
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.ShoppingCart,
                                    contentDescription = "Open Cart",
                                )
                            }
                        }
                    },
                )
                HorizontalDivider(color = FlipkartHairlineDivider, thickness = 1.dp)
            }
        },
        bottomBar = {
            Surface(
                color = Color.White,
                tonalElevation = 0.dp,
                shadowElevation = 10.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding(),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HorizontalDivider(color = FlipkartHairlineDivider, thickness = 1.dp)
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Row(
                            modifier = Modifier
                                .widthIn(max = 760.dp)
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            OutlinedButton(
                                onClick = onAddToCart,
                                enabled = product.stock > 0L,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(
                                    width = 1.5.dp,
                                    color = if (product.stock > 0L) FlipkartDarkInk else FlipkartHairlineDivider,
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 50.dp)
                                    .testTag("add_to_cart_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.AddShoppingCart,
                                    contentDescription = null,
                                    tint = if (product.stock > 0L) FlipkartDarkInk else FlipkartMutedGray,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (product.stock > 0L) "Add to Cart" else "Out of Stock",
                                    fontWeight = FontWeight.Bold,
                                    color = if (product.stock > 0L) FlipkartDarkInk else FlipkartMutedGray,
                                )
                            }
                            Button(
                                onClick = onBuyNow,
                                enabled = product.stock > 0L,
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = FlipkartOrangeAccent,
                                    contentColor = Color.White,
                                    disabledContainerColor = FlipkartHairlineDivider,
                                    disabledContentColor = FlipkartMutedGray,
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 50.dp)
                                    .testTag("buy_now_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Bolt,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Buy Now",
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }
            }
        },
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.White)
                .padding(innerPadding),
        ) {
            val isExpandedLayout = maxWidth >= 700.dp

            if (isExpandedLayout) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 24.dp, vertical = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState()),
                    ) {
                        ProductImageGallery(
                            imageUrls = product.imageUrls,
                            productName = product.productName,
                            discount = product.discount,
                            galleryHeight = 380.dp,
                            imageShape = RoundedCornerShape(18.dp),
                            rating = product.rating,
                            reviewCount = product.reviewCount,
                            showRatingOverlay = true,
                            topEndOverlayContent = {
                                ProductImageActionOverlay(
                                    isWishlisted = isWishlisted,
                                    isWishlistBusy = isWishlistBusy,
                                    heartScale = heartScale,
                                    onToggleWishlist = onToggleWishlist,
                                    onShareClick = {
                                        onShare?.invoke() ?: ProductShareUtils.shareProduct(context, product)
                                    },
                                )
                            },
                        )
                    }

                    Column(
                        modifier = Modifier
                            .weight(1.1f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        ProductDetailsBody(
                            product = product,
                            shop = shop,
                            isShopOpen = isShopOpen,
                            onViewShop = onViewShop,
                            resolvedCategoryName = resolvedCategoryName,
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    // 1. Full-width Product Image Gallery with swipe, indicators, rating overlay, and Wishlist/Share buttons
                    ProductImageGallery(
                        imageUrls = product.imageUrls,
                        productName = product.productName,
                        discount = product.discount,
                        galleryHeight = 340.dp,
                        imageShape = RoundedCornerShape(0.dp),
                        rating = product.rating,
                        reviewCount = product.reviewCount,
                        showRatingOverlay = true,
                        thumbnailPadding = PaddingValues(horizontal = 16.dp),
                        topEndOverlayContent = {
                            ProductImageActionOverlay(
                                isWishlisted = isWishlisted,
                                isWishlistBusy = isWishlistBusy,
                                heartScale = heartScale,
                                onToggleWishlist = onToggleWishlist,
                                onShareClick = {
                                    onShare?.invoke() ?: ProductShareUtils.shareProduct(context, product)
                                },
                            )
                        },
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        ProductDetailsBody(
                            product = product,
                            shop = shop,
                            isShopOpen = isShopOpen,
                            onViewShop = onViewShop,
                            resolvedCategoryName = resolvedCategoryName,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BoxScope.ProductImageActionOverlay(
    isWishlisted: Boolean,
    isWishlistBusy: Boolean,
    heartScale: Float,
    onToggleWishlist: () -> Unit,
    onShareClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .align(Alignment.TopEnd)
            .padding(top = 8.dp, end = 8.dp)
            .testTag("product_image_action_overlay"),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        IconButton(
            onClick = onToggleWishlist,
            enabled = !isWishlistBusy,
            modifier = Modifier
                .size(48.dp)
                .testTag("detail_wishlist_button"),
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Color.White.copy(alpha = 0.96f),
                shadowElevation = 4.dp,
                border = BorderStroke(1.dp, FlipkartHairlineDivider),
                modifier = Modifier.size(40.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (isWishlisted) Icons.Filled.Favorite else HeartPlusIcon,
                        contentDescription = if (isWishlisted) {
                            "Remove from wishlist"
                        } else {
                            "Save to wishlist"
                        },
                        tint = if (isWishlisted) Color(0xFFE11D48) else FlipkartDarkInk,
                        modifier = Modifier
                            .size(21.dp)
                            .scale(heartScale),
                    )
                }
            }
        }

        IconButton(
            onClick = onShareClick,
            modifier = Modifier
                .size(48.dp)
                .testTag("detail_share_button"),
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Color.White.copy(alpha = 0.96f),
                shadowElevation = 4.dp,
                border = BorderStroke(1.dp, FlipkartHairlineDivider),
                modifier = Modifier.size(40.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Filled.Share,
                        contentDescription = "Share product",
                        tint = FlipkartDarkInk,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ProductDetailsBody(
    product: Product,
    shop: Shop?,
    isShopOpen: Boolean,
    onViewShop: (() -> Unit)?,
    resolvedCategoryName: String = product.resolvedCategoryName,
) {
    val rawDescription = product.description.trim().ifBlank { "No description provided by the seller." }
    var descriptionExpanded by rememberSaveable(product.productId) { mutableStateOf(false) }
    var descriptionOverflows by remember(product.productId, rawDescription) { mutableStateOf(false) }
    val showExpandToggle = remember(rawDescription, descriptionOverflows) {
        descriptionOverflows || rawDescription.length > 120 || rawDescription.count { it == '\n' } >= 2
    }

    val resolvedShopName = product.shopName.ifBlank { shop?.shopName.orEmpty() }
    val displayBrandOrShop = product.brandName.ifBlank { resolvedShopName.ifBlank { "Verified Seller" } }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // 2. Product Information: Shop/Brand in bold -> Product Name -> Collapsible Description
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = FlipkartSectionBg,
                border = BorderStroke(1.dp, FlipkartHairlineDivider),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("product_detail_shop_card")
                    .then(
                        if (onViewShop != null) {
                            Modifier.clickable(onClick = onViewShop)
                        } else {
                            Modifier
                        }
                    ),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ShopLogoAvatar(
                        logoUrl = shop?.resolvedLogoUrl.orEmpty(),
                        shopName = displayBrandOrShop,
                        size = 40.dp,
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = displayBrandOrShop,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = FlipkartDarkInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("product_detail_shop_name"),
                        )
                        if (product.brandName.isNotBlank() &&
                            resolvedShopName.isNotBlank() &&
                            !product.brandName.equals(resolvedShopName, ignoreCase = true)
                        ) {
                            Text(
                                text = "Sold by $resolvedShopName",
                                style = MaterialTheme.typography.labelMedium,
                                color = FlipkartMutedGray,
                            )
                        }
                        VerifiedShopBadge(shopId = "")
                    }
                    ShopOpenBadge(isOpenNow = isShopOpen)
                    if (onViewShop != null) {
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = "View Shop",
                            tint = FlipkartMutedGray,
                        )
                    }
                }
            }

            Text(
                text = product.productName,
                fontSize = 20.sp,
                lineHeight = 26.sp,
                fontWeight = FontWeight.SemiBold,
                color = FlipkartDarkInk,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("product_detail_name"),
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .animateContentSize(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = rawDescription,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = FlipkartMutedGray,
                    maxLines = if (descriptionExpanded) Int.MAX_VALUE else 3,
                    overflow = TextOverflow.Ellipsis,
                    onTextLayout = { result ->
                        if (!descriptionExpanded && result.hasVisualOverflow) {
                            descriptionOverflows = true
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("product_detail_description"),
                )
                if (showExpandToggle) {
                    Text(
                        text = if (descriptionExpanded) "less" else "more",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = StatusInfoBlue,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { descriptionExpanded = !descriptionExpanded }
                            .padding(vertical = 4.dp, horizontal = 2.dp)
                            .testTag("product_detail_description_toggle"),
                    )
                }
            }
        }

        HorizontalDivider(color = FlipkartHairlineDivider, thickness = 1.dp)

        // 3. Price and Discount: Green discount % -> Strikethrough original price -> Large bold selling price
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (product.discount > 0.0) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.testTag("product_detail_discount"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ArrowDownward,
                            contentDescription = "Discount",
                            tint = StatusOpenGreen,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "${product.discount.toInt()}% off",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = StatusOpenGreen,
                        )
                    }
                    Text(
                        text = formatInr(product.price),
                        fontSize = 16.sp,
                        color = FlipkartMutedGray,
                        textDecoration = TextDecoration.LineThrough,
                        modifier = Modifier.testTag("product_detail_original_price"),
                    )
                }
                Text(
                    text = formatInr(product.discountedPrice),
                    fontSize = 26.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = FlipkartDarkInk,
                    modifier = Modifier.testTag("product_detail_price"),
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StatusPill(
                    text = when {
                        product.stock <= 0L -> "Out of Stock"
                        product.stock <= 5L -> "Only ${product.stock} left"
                        else -> "In Stock (${product.stock})"
                    },
                    backgroundColor = if (product.stock > 0L) {
                        StatusOpenGreen.copy(alpha = 0.12f)
                    } else {
                        StatusClosedRed.copy(alpha = 0.12f)
                    },
                    contentColor = if (product.stock > 0L) StatusOpenGreen else StatusClosedRed,
                    modifier = Modifier.testTag("product_detail_stock"),
                )
                if (resolvedCategoryName.isNotBlank()) {
                    StatusPill(
                        text = resolvedCategoryName,
                        backgroundColor = FlipkartSectionBg,
                        contentColor = FlipkartMutedGray,
                        modifier = Modifier.testTag("product_detail_category"),
                    )
                }
            }

            if (!isShopOpen && shop != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = StatusClosedRed.copy(alpha = 0.08f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "Note: ${shop.shopName} is currently CLOSED (${shop.openingTime} - ${shop.closingTime}). You can still save items to your cart.",
                        color = StatusClosedRed,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }
        }

        // 4. Offers Section: Promotional banner + dynamic available offers + cashback/rewards
        ProductOffersSection(
            product = product,
            shopName = resolvedShopName,
        )
    }
}

@Composable
private fun ProductOffersSection(
    product: Product,
    shopName: String,
) {
    val savings = (product.price - product.discountedPrice).coerceAtLeast(0.0)
    val dynamicOffers = product.offers.map { it.trim() }.filter { it.isNotEmpty() }
    val hasCashback = product.cashbackInfo.isNotBlank()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("product_detail_offers_section"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Promotional Banner
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            Color(0xFFFFF3EC),
                            Color(0xFFEFF6FF),
                        )
                    )
                )
                .padding(horizontal = 14.dp, vertical = 12.dp)
                .testTag("product_detail_promo_banner"),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = FlipkartOrangeAccent,
                    modifier = Modifier.size(36.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.LocalOffer,
                            contentDescription = "Offer",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when {
                            product.discount > 0.0 -> "Special Offer • Save ${formatInr(savings)}"
                            dynamicOffers.isNotEmpty() -> dynamicOffers.first()
                            else -> "Verified Arun Bazaar Deal"
                        },
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = FlipkartDarkInk,
                    )
                    Text(
                        text = if (product.discount > 0.0) {
                            "${product.discount.toInt()}% instant discount applied on ${formatInr(product.price)}"
                        } else if (shopName.isNotBlank()) {
                            "Direct fulfillment from verified seller $shopName"
                        } else {
                            "Authentic product from a verified local shop"
                        },
                        fontSize = 12.sp,
                        color = FlipkartMutedGray,
                    )
                }
            }
        }

        // Available Offers & Cashback List
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = Color.White,
            border = BorderStroke(1.dp, FlipkartHairlineDivider),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Available offers",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = FlipkartDarkInk,
                )

                if (product.discount > 0.0) {
                    OfferDetailRow(
                        icon = Icons.Filled.LocalOffer,
                        iconTint = StatusOpenGreen,
                        badgeLabel = "Instant Discount",
                        offerText = "Get ${product.discount.toInt()}% off — Save ${formatInr(savings)} on this product.",
                    )
                }

                dynamicOffers.forEach { offerText ->
                    OfferDetailRow(
                        icon = Icons.Filled.LocalOffer,
                        iconTint = StatusOpenGreen,
                        badgeLabel = "Special Offer",
                        offerText = offerText,
                    )
                }

                if (hasCashback) {
                    OfferDetailRow(
                        icon = Icons.Filled.CardGiftcard,
                        iconTint = FlipkartOrangeAccent,
                        badgeLabel = "Cashback & Rewards",
                        offerText = product.cashbackInfo.trim(),
                        modifier = Modifier.testTag("product_detail_cashback"),
                    )
                }

                if (product.discount <= 0.0 && dynamicOffers.isEmpty() && !hasCashback) {
                    OfferDetailRow(
                        icon = Icons.Filled.Verified,
                        iconTint = StatusOpenGreen,
                        badgeLabel = "Best Value",
                        offerText = if (shopName.isNotBlank()) {
                            "Verified everyday pricing from $shopName."
                        } else {
                            "Verified everyday pricing from this seller."
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun OfferDetailRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconTint: Color,
    badgeLabel: String,
    offerText: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = badgeLabel,
            tint = iconTint,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(16.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = badgeLabel,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = FlipkartDarkInk,
            )
            Text(
                text = offerText,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                color = FlipkartMutedGray,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomerShopDetailScreen(
    shop: Shop,
    isShopOpen: Boolean,
    shopProducts: List<Product>,
    onProductClick: (Product) -> Unit,
    onBack: () -> Unit,
    activeCategoriesById: Map<String, Category> = emptyMap(),
) {
    BackHandler(onBack = onBack)

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .testTag("shop_detail_screen"),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = shop.shopName,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = shop.category.ifBlank { "Verified Shop" },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("detail_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 164.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding(),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "shop_metadata") {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    ShopMetadataCard(
                        shop = shop,
                        isShopOpen = isShopOpen,
                        showShopId = false,
                    )
                    Text(
                        text = "Products from ${shop.shopName} (${shopProducts.size})",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            if (shopProducts.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "shop_products_empty") {
                    EmptyStateView(
                        title = "No active products",
                        subtitle = "This verified shop has not published active products yet.",
                        showIllustration = false,
                    )
                }
            } else {
                items(shopProducts, key = { it.productId }) { product ->
                    ProductMarketplaceCard(
                        product = product,
                        isShopOpen = isShopOpen,
                        onClick = { onProductClick(product) },
                        onShopClick = {},
                        resolvedCategory = CustomerHomeProductSelector.resolveCategoryName(product, activeCategoriesById),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomerMyOrdersScreen(
    ordersState: UiState<List<Order>>,
    onOrderClick: (Order) -> Unit,
    onCancelOrder: (String) -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)

    val orderCount = (ordersState as? UiState.Success)?.data?.size ?: 0
    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .testTag("customer_my_orders_screen"),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "My Orders",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        if (ordersState is UiState.Success) {
                            Text(
                                text = "$orderCount order${if (orderCount == 1) "" else "s"}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("detail_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding(),
            contentAlignment = Alignment.TopCenter,
        ) {
            when (ordersState) {
                is UiState.Loading -> LoadingView("Loading your order history...")
                is UiState.Error -> Box(Modifier.padding(16.dp)) { ErrorBanner(ordersState.message) }
                is UiState.Success -> {
                    if (ordersState.data.isEmpty()) {
                        EmptyStateView(
                            title = "No orders yet",
                            subtitle = "Your placed orders, payment summary, and live tracking will appear here.",
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .widthIn(max = 840.dp)
                                .fillMaxSize(),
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
                                        .testTag("my_orders_card_${order.orderId}")
                                        .clickable { onOrderClick(order) },
                                ) {
                                    Column(
                                        modifier = Modifier.padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = order.shopName.ifBlank { "Arun Bazaar Shop" },
                                                    style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = FontWeight.Bold,
                                                )
                                                Text(
                                                    text = "Order #${order.orderId.take(8)}",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontFamily = FontFamily.Monospace,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                            StatusPill(
                                                text = status.label,
                                                backgroundColor = when (status) {
                                                    OrderStatus.DELIVERED -> StatusOpenGreen.copy(alpha = 0.14f)
                                                    OrderStatus.CANCELLED -> StatusClosedRed.copy(alpha = 0.14f)
                                                    else -> MaterialTheme.colorScheme.primaryContainer
                                                },
                                                contentColor = when (status) {
                                                    OrderStatus.DELIVERED -> StatusOpenGreen
                                                    OrderStatus.CANCELLED -> StatusClosedRed
                                                    else -> MaterialTheme.colorScheme.onPrimaryContainer
                                                },
                                            )
                                        }

                                        OrderItemsList(order = order)

                                        val paymentMethod = com.example.model.PaymentMethod.fromRaw(order.paymentMethod)
                                        val paymentStatus = resolvedOrderPaymentStatus(order)
                                        val paymentColors = paymentStatusColors(paymentStatus)
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Row(
                                                    modifier = Modifier.weight(1f),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                ) {
                                                    Icon(
                                                        imageVector = paymentMethodIcon(paymentMethod),
                                                        contentDescription = paymentMethod.label,
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(18.dp),
                                                    )
                                                    Column {
                                                        Text(
                                                            text = paymentMethod.label,
                                                            style = MaterialTheme.typography.labelLarge,
                                                            fontWeight = FontWeight.SemiBold,
                                                        )
                                                        Text(
                                                            text = paymentStatusDisplayLabel(
                                                                paymentMethod,
                                                                paymentStatus,
                                                                order.paymentId,
                                                            ),
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = paymentColors.second,
                                                        )
                                                    }
                                                }
                                                Text(
                                                    text = formatInr(order.resolvedOrderAmount),
                                                    style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.primary,
                                                )
                                            }
                                        }

                                        Text(
                                            text = "Deliver to: ${order.deliveryAddress}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )

                                        if (status != OrderStatus.CANCELLED) {
                                            OrderTrackingProgressBar(current = status)
                                        }

                                        if (status == OrderStatus.PLACED) {
                                            OutlinedButton(
                                                onClick = { onCancelOrder(order.orderId) },
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = 48.dp),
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
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomerWishlistScreen(
    wishlistItems: List<WishlistItem>,
    wishlistedProductIds: Set<String>,
    allActiveProducts: List<Product>,
    shopsMap: Map<String, Shop>,
    cartCount: Int,
    onProductClick: (Product) -> Unit,
    onToggleWishlist: (Product) -> Unit,
    onAddToCart: (Product) -> Unit,
    onShopClick: (String) -> Unit,
    onOpenCart: () -> Unit,
    onBack: () -> Unit,
    activeCategoriesById: Map<String, Category> = emptyMap(),
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val activeById = remember(allActiveProducts) { allActiveProducts.associateBy { it.productId } }
    val savedEntries = remember(wishlistItems, wishlistedProductIds, activeById) {
        val byId = wishlistItems.associateBy { it.productId }
        wishlistedProductIds.map { id ->
            val product = activeById[id]
            val item = byId[id]
            product to item
        }
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .testTag("customer_wishlist_screen"),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Wishlist",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "${savedEntries.size} saved item${if (savedEntries.size == 1) "" else "s"}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("detail_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = onOpenCart,
                        modifier = Modifier.testTag("wishlist_cart_button"),
                    ) {
                        BadgedBox(
                            badge = {
                                if (cartCount > 0) {
                                    Badge { Text(cartCount.toString()) }
                                }
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ShoppingCart,
                                contentDescription = "Open Cart",
                            )
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding(),
        ) {
            if (savedEntries.isEmpty()) {
                EmptyStateView(
                    title = "Your wishlist is empty",
                    subtitle = "Tap the heart icon on any product to save it here for quick shopping.",
                )
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 164.dp),
                    contentPadding = PaddingValues(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(
                        items = savedEntries,
                        key = { (prod, item) -> prod?.productId ?: item?.productId ?: item.hashCode() },
                    ) { (product, item) ->
                        if (product != null) {
                            val shop = CustomerHomeProductSelector.resolveShop(shopsMap, product.shopDocId, product.shopId)
                            val isShopOpen = shop?.let { ShopScheduleUtils.isShopOpenNow(it) } ?: false
                            Card(
                                shape = RoundedCornerShape(18.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("wishlist_product_card_${product.productId}")
                                    .clickable { onProductClick(product) },
                            ) {
                                Column {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(152.dp)
                                            .background(MaterialTheme.colorScheme.surfaceVariant),
                                    ) {
                                        OptimizedCloudinaryImage(
                                            imageUrl = product.imageUrls.firstOrNull(),
                                            contentDescription = product.productName,
                                            maxWidthPx = 600,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                        if (product.discount > 0) {
                                            StatusPill(
                                                text = "${product.discount.toInt()}% OFF",
                                                backgroundColor = MaterialTheme.colorScheme.primary,
                                                contentColor = Color.White,
                                                modifier = Modifier
                                                    .align(Alignment.TopStart)
                                                    .padding(8.dp),
                                            )
                                        }
                                        IconButton(
                                            onClick = { onToggleWishlist(product) },
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(4.dp)
                                                .size(48.dp)
                                                .testTag("wishlist_remove_${product.productId}"),
                                        ) {
                                            Surface(
                                                shape = CircleShape,
                                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                                                modifier = Modifier.size(34.dp),
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(
                                                        imageVector = Icons.Filled.Favorite,
                                                        contentDescription = "Remove ${product.productName} from wishlist",
                                                        tint = Color(0xFFE11D48),
                                                        modifier = Modifier.size(18.dp),
                                                    )
                                                }
                                            }
                                        }
                                        IconButton(
                                            onClick = { ProductShareUtils.shareProduct(context, product) },
                                            modifier = Modifier
                                                .align(Alignment.BottomEnd)
                                                .padding(4.dp)
                                                .size(48.dp)
                                                .testTag("share_product_${product.productId}"),
                                        ) {
                                            Surface(
                                                shape = CircleShape,
                                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                                                modifier = Modifier.size(34.dp),
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(
                                                        imageVector = Icons.Filled.Share,
                                                        contentDescription = "Share ${product.productName}",
                                                        tint = MaterialTheme.colorScheme.onSurface,
                                                        modifier = Modifier.size(17.dp),
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = product.productName,
                                            style = MaterialTheme.typography.titleMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        val wishlistCategory = CustomerHomeProductSelector.resolveCategoryName(product, activeCategoriesById)
                                        if (wishlistCategory.isNotBlank()) {
                                            StatusPill(
                                                text = wishlistCategory,
                                                backgroundColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                                                contentColor = MaterialTheme.colorScheme.primary,
                                            )
                                        }
                                        Row(
                                            modifier = Modifier.clickable { onShopClick(product.shopDocId.ifBlank { product.ownerId }.ifBlank { product.shopId }) },
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Storefront,
                                                contentDescription = "Shop",
                                                tint = if (isShopOpen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(14.dp),
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = product.shopName,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = formatInr(product.discountedPrice),
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary,
                                            )
                                            if (product.discount > 0) {
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = formatInr(product.price),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    textDecoration = TextDecoration.LineThrough,
                                                )
                                            }
                                        }
                                        Button(
                                            onClick = { onAddToCart(product) },
                                            enabled = product.stock > 0L,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 48.dp)
                                                .testTag("wishlist_add_to_cart_${product.productId}"),
                                        ) {
                                            Text(if (product.stock > 0L) "Add to Cart" else "Out of Stock")
                                        }
                                    }
                                }
                            }
                        } else if (item != null) {
                            Card(
                                shape = RoundedCornerShape(18.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = item.productName.ifBlank { "Saved Product" },
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "Currently unavailable",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = StatusClosedRed,
                                    )
                                    OutlinedButton(
                                        onClick = {
                                            onToggleWishlist(
                                                Product(
                                                    productId = item.productId,
                                                    productName = item.productName,
                                                    shopId = item.shopId,
                                                )
                                            )
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp),
                                    ) {
                                        Text("Remove")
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
