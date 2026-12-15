package com.example.core

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.core.content.FileProvider
import coil.annotation.ExperimentalCoilApi
import coil.imageLoader
import coil.memory.MemoryCache
import com.example.data.CloudinaryService
import com.example.model.Product
import com.example.ui.components.formatInr
import java.io.File
import java.io.FileOutputStream

object ProductShareUtils {
    const val PRODUCT_SHARE_HOST = "apbazaar-9c3e3.web.app"
    const val PRODUCT_SHARE_BASE_URL = "https://$PRODUCT_SHARE_HOST/product"
    const val PRODUCT_APP_SCHEME = "arunbazaar"
    const val PRODUCT_APP_HOST = "product"
    const val EXTRA_PRODUCT_ID = "productId"
    const val EXTRA_PRODUCT_IMAGE_URL = "productImageUrl"

    private val VALID_PRODUCT_ID_REGEX = Regex("^[a-zA-Z0-9_\\-]+$")

    var shareLauncherOverride: ((Context, Intent, String) -> Unit)? = null

    fun buildProductShareUrl(productId: String): String {
        val cleanId = productId.trim()
        require(cleanId.isNotEmpty()) { "Product ID must not be blank." }
        return "$PRODUCT_SHARE_BASE_URL/${Uri.encode(cleanId)}"
    }

    fun buildProductShareText(product: Product): String {
        val url = buildProductShareUrl(product.productId)
        val priceText = formatInr(product.discountedPrice)
        val discountSuffix = if (product.discount > 0.0) {
            " (${product.discount.toInt()}% off)"
        } else {
            ""
        }
        val shopLine = product.shopName.trim().takeIf { it.isNotBlank() }?.let { " from $it" }.orEmpty()
        val primaryImageUrl = product.imageUrls.firstOrNull { it.isNotBlank() }?.trim().orEmpty()
        return buildString {
            append(product.productName.trim().ifBlank { "Check out this product" })
            append(shopLine)
            append("\nPrice: ")
            append(priceText)
            append(discountSuffix)
            if (primaryImageUrl.isNotEmpty()) {
                append("\nProduct Image: ")
                append(primaryImageUrl)
            }
            append("\n\nOpen in Arun Bazaar: ")
            append(url)
        }
    }

    fun createShareProductIntent(product: Product): Intent {
        val primaryImageUrl = product.imageUrls.firstOrNull { it.isNotBlank() }?.trim().orEmpty()
        return Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "${product.productName} - Arun Bazaar")
            putExtra(Intent.EXTRA_TEXT, buildProductShareText(product))
            if (primaryImageUrl.isNotEmpty()) {
                putExtra(EXTRA_PRODUCT_IMAGE_URL, primaryImageUrl)
            }
        }
    }

    fun createShareProductIntent(context: Context, product: Product): Intent {
        val intent = createShareProductIntent(product)
        val cachedImageUri = resolveCachedProductImageUri(context, product)
        if (cachedImageUri != null) {
            intent.putExtra(Intent.EXTRA_STREAM, cachedImageUri)
            intent.clipData = ClipData.newUri(
                context.contentResolver,
                product.productName.ifBlank { "Arun Bazaar Product" },
                cachedImageUri,
            )
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return intent
    }

    fun shareProduct(context: Context, product: Product) {
        if (product.productId.isBlank()) return
        val chooserTitle = "Share ${product.productName.ifBlank { "Product" }}"
        val sendIntent = createShareProductIntent(context, product)
        val customLauncher = shareLauncherOverride
        if (customLauncher != null) {
            customLauncher.invoke(context, sendIntent, chooserTitle)
            return
        }
        val chooser = Intent.createChooser(sendIntent, chooserTitle).apply {
            if (context !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (sendIntent.clipData != null) {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        context.startActivity(chooser)
    }

    @OptIn(ExperimentalCoilApi::class)
    private fun resolveCachedProductImageUri(context: Context, product: Product): Uri? {
        val rawUrl = product.imageUrls.firstOrNull { it.isNotBlank() }?.trim().orEmpty()
        if (rawUrl.isEmpty()) return null
        return runCatching {
            val loader = context.imageLoader
            val candidates = listOf(
                CloudinaryService.optimizedImageUrl(rawUrl, maxWidth = 1280),
                CloudinaryService.optimizedImageUrl(rawUrl, maxWidth = 600),
                rawUrl,
            ).filter { it.isNotBlank() }.distinct()

            val safeId = product.productId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").ifBlank { "product" }
            val shareDir = File(context.cacheDir, "shared_images").apply { mkdirs() }
            val targetFile = File(shareDir, "$safeId.jpg")

            for (candidate in candidates) {
                val diskHit = loader.diskCache?.openSnapshot(candidate)?.use { snapshot ->
                    snapshot.data.toFile().copyTo(targetFile, overwrite = true)
                    true
                } == true
                if (diskHit && targetFile.length() > 0L) {
                    return@runCatching FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.fileprovider",
                        targetFile,
                    )
                }

                val memBitmap = loader.memoryCache?.get(MemoryCache.Key(candidate))?.bitmap
                if (memBitmap != null && !memBitmap.isRecycled) {
                    FileOutputStream(targetFile).use { out ->
                        memBitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
                    }
                    if (targetFile.length() > 0L) {
                        return@runCatching FileProvider.getUriForFile(
                            context,
                            "${context.packageName}.fileprovider",
                            targetFile,
                        )
                    }
                }
            }
            null
        }.getOrNull()
    }

    fun extractProductIdFromIntent(intent: Intent?): String? {
        if (intent == null) return null
        val data = intent.data
        if (data != null) {
            val scheme = data.scheme.orEmpty().lowercase()
            val host = data.host.orEmpty().lowercase()
            val segments = data.pathSegments.orEmpty().filter { it.isNotBlank() }

            if ((scheme == "https" || scheme == "http") && host == PRODUCT_SHARE_HOST) {
                if (segments.size >= 2 && segments[0].equals("product", ignoreCase = true)) {
                    val candidate = segments[1].trim()
                    if (VALID_PRODUCT_ID_REGEX.matches(candidate)) {
                        return candidate
                    }
                }
            } else if (scheme == PRODUCT_APP_SCHEME && host == PRODUCT_APP_HOST) {
                val candidate = segments.firstOrNull()?.trim().orEmpty()
                if (candidate.isNotEmpty() && VALID_PRODUCT_ID_REGEX.matches(candidate)) {
                    return candidate
                }
            }
        }

        val extraId = intent.getStringExtra(EXTRA_PRODUCT_ID)?.trim().orEmpty()
        if (extraId.isNotEmpty() && VALID_PRODUCT_ID_REGEX.matches(extraId)) {
            return extraId
        }
        return null
    }
}
