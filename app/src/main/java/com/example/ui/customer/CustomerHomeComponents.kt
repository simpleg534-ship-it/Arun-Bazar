package com.example.ui.customer

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.ProductShareUtils
import com.example.core.ShopScheduleUtils
import com.example.model.Category
import com.example.model.Product
import com.example.model.Shop
import com.example.ui.components.OptimizedCloudinaryImage
import com.example.ui.components.formatInr
import com.example.ui.theme.StatusClosedRed
import com.example.ui.theme.StatusOpenGreen
import com.example.ui.theme.StatusWarningAmber

@Composable
internal fun CustomerHomeSectionHeader(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accentColor: Color,
    accentContainerColor: Color,
    headerTestTag: String,
    itemCount: Int,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .testTag(headerTestTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f),
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(accentContainerColor),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = accentColor,
                    modifier = Modifier.size(18.dp),
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (itemCount > 3) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = "Swipe",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = "Swipe horizontally for more",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(12.dp),
                    )
                }
            }
        }
    }
}

@Composable
internal fun CustomerHomeHorizontalProductRow(
    products: List<Product>,
    shopsMap: Map<String, Shop>,
    listState: LazyListState,
    rowTestTag: String,
    cardTagPrefix: String,
    emptyMessage: String,
    onProductClick: (Product) -> Unit,
    onShopClick: (String) -> Unit,
    onShareClick: ((Product) -> Unit)? = null,
    activeCategoriesById: Map<String, Category> = emptyMap(),
) {
    if (products.isEmpty()) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
        ) {
            Text(
                text = emptyMessage,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )
        }
        return
    }

    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val horizontalPadding = 16.dp
        val cardSpacing = 10.dp
        // Compute exact equal width so 3 product cards sit side-by-side in the visible viewport.
        val cardWidth = ((maxWidth - (horizontalPadding * 2) - (cardSpacing * 2)) / 3f)
            .coerceAtLeast(92.dp)

        LazyRow(
            state = listState,
            contentPadding = PaddingValues(horizontal = horizontalPadding),
            horizontalArrangement = Arrangement.spacedBy(cardSpacing),
            modifier = Modifier
                .fillMaxWidth()
                .testTag(rowTestTag),
        ) {
            items(
                items = products,
                key = { it.productId },
                contentType = { "customer_home_product_card" },
            ) { product ->
                val shop = CustomerHomeProductSelector.resolveShop(
                    shopsMap,
                    product.shopDocId.ifBlank { product.ownerId },
                    product.shopId,
                )
                val isOpen = shop?.let { ShopScheduleUtils.isShopOpenNow(it) } ?: false
                val displayCategory = CustomerHomeProductSelector.resolveCategoryName(product, activeCategoriesById)
                CustomerHomeProductCard(
                    product = product,
                    isShopOpen = isOpen,
                    cardWidth = cardWidth,
                    cardTestTag = "$cardTagPrefix${product.productId}",
                    onClick = { onProductClick(product) },
                    onShopClick = { onShopClick(product.shopDocId.ifBlank { product.ownerId }.ifBlank { product.shopId }) },
                    onShareClick = onShareClick?.let { callback -> { callback(product) } },
                    resolvedCategory = displayCategory,
                )
            }
        }
    }
}

@Composable
internal fun CustomerHomeThreeColumnGridRow(
    rowProducts: List<Product>,
    shopsMap: Map<String, Shop>,
    cardTagPrefix: String,
    onProductClick: (Product) -> Unit,
    onShopClick: (String) -> Unit,
    onShareClick: ((Product) -> Unit)? = null,
    activeCategoriesById: Map<String, Category> = emptyMap(),
) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
    ) {
        val cardSpacing = 10.dp
        val cardWidth = ((maxWidth - (cardSpacing * 2)) / 3f).coerceAtLeast(92.dp)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(cardSpacing),
        ) {
            for (index in 0 until 3) {
                val product = rowProducts.getOrNull(index)
                if (product != null) {
                    val shop = CustomerHomeProductSelector.resolveShop(
                        shopsMap,
                        product.shopDocId.ifBlank { product.ownerId },
                        product.shopId,
                    )
                    val isOpen = shop?.let { ShopScheduleUtils.isShopOpenNow(it) } ?: false
                    val displayCategory = CustomerHomeProductSelector.resolveCategoryName(product, activeCategoriesById)
                    CustomerHomeProductCard(
                        product = product,
                        isShopOpen = isOpen,
                        cardWidth = cardWidth,
                        cardTestTag = "$cardTagPrefix${product.productId}",
                        onClick = { onProductClick(product) },
                        onShopClick = { onShopClick(product.shopDocId.ifBlank { product.ownerId }.ifBlank { product.shopId }) },
                        onShareClick = onShareClick?.let { callback -> { callback(product) } },
                        resolvedCategory = displayCategory,
                    )
                } else {
                    Spacer(modifier = Modifier.width(cardWidth))
                }
            }
        }
    }
}

@Composable
internal fun CustomerHomeProductCard(
    product: Product,
    isShopOpen: Boolean,
    cardWidth: Dp,
    cardTestTag: String,
    onClick: () -> Unit,
    onShopClick: () -> Unit,
    onShareClick: (() -> Unit)? = null,
    resolvedCategory: String = product.resolvedCategoryName,
) {
    val context = LocalContext.current
    val isCompactCard = cardWidth < 130.dp
    val cardPadding = if (isCompactCard) 7.dp else 10.dp
    val imageHeight = (cardWidth * 0.92f).coerceIn(88.dp, 160.dp)
    val hasDiscount = product.discount > 0.0
    val discountPercent = product.discount.toInt().coerceIn(0, 99)

    Card(
        modifier = Modifier
            .width(cardWidth)
            .testTag(cardTestTag)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.5.dp),
    ) {
        Column(modifier = Modifier.padding(cardPadding)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(imageHeight)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            ) {
                OptimizedCloudinaryImage(
                    imageUrl = product.imageUrls.firstOrNull(),
                    contentDescription = product.productName,
                    maxWidthPx = 420,
                    modifier = Modifier.fillMaxSize(),
                )
                if (hasDiscount) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondary,
                        shape = RoundedCornerShape(topStart = 10.dp, bottomEnd = 8.dp),
                        modifier = Modifier.align(Alignment.TopStart),
                    ) {
                        Text(
                            text = "$discountPercent% OFF",
                            color = Color.White,
                            fontSize = if (isCompactCard) 9.sp else 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                        )
                    }
                }
                Surface(
                    shape = CircleShape,
                    color = Color.White.copy(alpha = 0.92f),
                    shadowElevation = 2.dp,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(if (isCompactCard) 4.dp else 6.dp)
                        .size(if (isCompactCard) 26.dp else 30.dp)
                        .clip(CircleShape)
                        .clickable {
                            onShareClick?.invoke() ?: ProductShareUtils.shareProduct(context, product)
                        }
                        .testTag("share_home_product_$cardTestTag"),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.Share,
                            contentDescription = "Share ${product.productName}",
                            tint = Color(0xFF111827),
                            modifier = Modifier.size(if (isCompactCard) 14.dp else 16.dp),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = product.productName,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontSize = if (isCompactCard) 12.sp else 13.5.sp,
                    lineHeight = if (isCompactCard) 15.sp else 18.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = MaterialTheme.colorScheme.onSurface,
                minLines = 2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            Spacer(modifier = Modifier.height(3.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onShopClick),
            ) {
                Icon(
                    imageVector = Icons.Filled.Storefront,
                    contentDescription = "Shop",
                    tint = if (isShopOpen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(11.dp),
                )
                Spacer(modifier = Modifier.width(3.dp))
                Text(
                    text = product.shopName.ifBlank { "Verified Shop" },
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = if (isCompactCard) 10.sp else 11.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(modifier = Modifier.height(3.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (isCompactCard) 16.dp else 18.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (resolvedCategory.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                    ) {
                        Text(
                            text = resolvedCategory,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = if (isCompactCard) 9.sp else 10.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (isCompactCard) 19.dp else 22.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = formatInr(product.discountedPrice),
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = if (isCompactCard) 13.5.sp else 15.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (hasDiscount) {
                    Text(
                        text = formatInr(product.price),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = if (isCompactCard) 10.sp else 11.5.sp,
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textDecoration = TextDecoration.LineThrough,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // Fixed-height offer label line so discounted and full-price cards share identical heights.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (isCompactCard) 15.dp else 17.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (hasDiscount) {
                    Text(
                        text = "$discountPercent% off • Special Offer",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = if (isCompactCard) 9.5.sp else 11.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        color = MaterialTheme.colorScheme.secondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Spacer(modifier = Modifier.height(2.dp))

            val stockLabel = when {
                product.stock <= 0L -> "Out of Stock"
                product.stock <= 5L -> "Only ${product.stock} left"
                else -> "In Stock (${product.stock})"
            }
            val stockColor = when {
                product.stock <= 0L -> StatusClosedRed
                product.stock <= 5L -> StatusWarningAmber
                else -> StatusOpenGreen
            }
            Text(
                text = stockLabel,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = if (isCompactCard) 10.sp else 11.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = stockColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
