package com.example.data

import android.content.Context
import com.example.R
import com.example.core.OperationType
import com.example.core.handleFirestoreError
import com.example.core.unwrapFirestoreStreamError
import com.example.model.AppNotification
import com.example.model.CartItem
import com.example.model.Category
import com.example.model.Order
import com.example.model.OrderStatus
import com.example.model.PaymentMethod
import com.example.model.PaymentStatus
import com.example.model.Product
import com.example.model.Shop
import com.example.model.UserProfile
import com.example.model.WishlistItem
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

data class PublicCatalogSnapshot(
    val shops: List<Shop>,
    val categories: List<Category>,
    val products: List<Product>,
)

class MarketplaceRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String =
        auth.currentUser?.uid ?: throw IllegalStateException("User must be signed in.")

    fun observeActiveProducts(): Flow<List<Product>> =
        db.collection("products")
            .whereEqualTo("productStatus", "ACTIVE")
            .whereEqualTo("moderationStatus", "APPROVED")
            .whereEqualTo("shopVerified", true)
            .whereEqualTo("shopActive", true)
            .snapshots()
            .map { snap ->
                snap.documents.mapNotNull { doc ->
                    runCatching {
                        doc.toObject(
                            Product::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )?.let { p -> p.copy(productId = p.productId.ifBlank { doc.id }) }
                    }.getOrNull()
                }.sortedWith(
                    compareByDescending<Product> { it.createdAt?.seconds ?: 0L }
                        .thenByDescending { it.createdAt?.nanoseconds ?: 0 }
                        .thenBy { it.productId }
                )
            }
            .catch { error ->
                val root = unwrapFirestoreStreamError(error)
                handleFirestoreError(root, OperationType.LIST, "products")
                throw root
            }

    suspend fun fetchActiveProductById(productId: String): Result<Product?> {
        val cleanId = productId.trim()
        if (cleanId.isEmpty() || !VALID_DOC_ID_REGEX.matches(cleanId)) {
            return Result.success(null)
        }
        return try {
            val snap = db.collection("products").document(cleanId).get().await()
            if (!snap.exists()) return Result.success(null)
            val product = snap.toObject(
                Product::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
            )?.let { p -> p.copy(productId = p.productId.ifBlank { snap.id }) }
            val isVisible = product != null &&
                product.productStatus.equals("ACTIVE", ignoreCase = true) &&
                product.moderationStatus.equals("APPROVED", ignoreCase = true) &&
                product.shopVerified &&
                product.shopActive
            Result.success(if (isVisible) product else null)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, "products/$cleanId")
            Result.failure(e)
        }
    }

    fun observeVerifiedShops(): Flow<List<Shop>> =
        db.collection("shops")
            .whereEqualTo("verificationStatus", "VERIFIED")
            .whereEqualTo("shopStatus", "ACTIVE")
            .snapshots()
            .map { snap ->
                snap.documents.mapNotNull { doc ->
                    runCatching {
                        doc.toObject(
                            Shop::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )?.let { s ->
                            val resolvedLogo = s.logoUrl.trim()
                                .ifBlank { s.photoUrl.trim() }
                                .ifBlank { doc.getString("shopLogoUrl")?.trim().orEmpty() }
                                .ifBlank { doc.getString("shopLogo")?.trim().orEmpty() }
                                .ifBlank { doc.getString("imageUrl")?.trim().orEmpty() }
                            s.copy(
                                shopDocId = doc.id,
                                ownerId = s.ownerId.ifBlank { doc.id },
                                logoUrl = resolvedLogo,
                            )
                        }
                    }.getOrNull()
                }.sortedBy { it.shopName.lowercase() }
            }
            .catch { error ->
                val root = unwrapFirestoreStreamError(error)
                handleFirestoreError(root, OperationType.LIST, "shops")
                throw root
            }

    fun observeActiveCategories(): Flow<List<Category>> =
        db.collection("categories")
            .whereEqualTo("categoryStatus", "ACTIVE")
            .snapshots()
            .map { snap ->
                snap.documents.mapNotNull { doc ->
                    runCatching {
                        doc.toObject(
                            Category::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )?.let { c ->
                            val cleanName = c.categoryName.trim()
                            if (cleanName.isBlank()) {
                                null
                            } else {
                                c.copy(
                                    categoryId = c.categoryId.ifBlank { doc.id },
                                    categoryName = cleanName,
                                    categoryStatus = c.categoryStatus.ifBlank { "ACTIVE" },
                                )
                            }
                        }
                    }.getOrNull()
                }.sortedBy { it.categoryName.lowercase() }
            }
            .catch { error ->
                val root = unwrapFirestoreStreamError(error)
                handleFirestoreError(root, OperationType.LIST, "categories")
                throw root
            }

    fun observeCustomerOrders(customerId: String): Flow<List<Order>> =
        db.collection("orders")
            .whereEqualTo("customerId", customerId)
            .snapshots()
            .map { snap ->
                snap.documents.mapNotNull { doc ->
                    runCatching {
                        doc.toObject(
                            Order::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )?.let { o -> o.copy(orderId = o.orderId.ifBlank { doc.id }) }
                    }.getOrNull()
                }.sortedByDescending { it.createdAt?.seconds ?: 0L }
            }
            .catch { error ->
                val root = unwrapFirestoreStreamError(error)
                if (auth.currentUser?.uid == customerId) {
                    handleFirestoreError(root, OperationType.LIST, "orders")
                }
                throw root
            }

    fun observeNotifications(userId: String): Flow<List<AppNotification>> =
        db.collection("notifications")
            .whereEqualTo("userId", userId)
            .snapshots()
            .map { snap ->
                snap.documents.mapNotNull { doc ->
                    runCatching {
                        doc.toObject(
                            AppNotification::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )?.let { n -> n.copy(notificationId = n.notificationId.ifBlank { doc.id }) }
                    }.getOrNull()
                }.sortedByDescending { it.createdAt?.seconds ?: 0L }
            }
            .catch { error ->
                val root = unwrapFirestoreStreamError(error)
                if (auth.currentUser?.uid == userId) {
                    handleFirestoreError(root, OperationType.LIST, "notifications")
                }
                throw root
            }

    suspend fun markNotificationRead(notificationId: String): Result<Unit> {
        return try {
            requireUserId()
            db.collection("notifications").document(notificationId)
                .update("read", true)
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "notifications/$notificationId")
            Result.failure(e)
        }
    }

    suspend fun placeOrdersByShop(
        customer: UserProfile,
        cartItems: List<CartItem>,
        shopsByDocId: Map<String, Shop>,
        deliveryAddress: String,
        idempotencyKey: String = "",
    ): Result<List<String>> {
        return try {
            val uid = requireUserId()
            check(uid == customer.uid) { "Authenticated user mismatch." }
            require(cartItems.isNotEmpty()) { "Cart is empty." }
            require(deliveryAddress.trim().length >= 5) { "Please provide a complete delivery address." }

            val cleanKey = idempotencyKey.trim().replace(Regex("[^a-zA-Z0-9_-]"), "_").take(48)
            val groupedByShop = cartItems.groupBy {
                it.product.shopDocId.ifBlank { it.product.ownerId }.ifBlank { it.product.shopId }
            }
            val createdIds = mutableListOf<String>()

            if (cleanKey.isNotEmpty()) {
                val existingOrders = db.collection("orders")
                    .whereEqualTo("customerId", uid)
                    .whereEqualTo("idempotencyKey", cleanKey)
                    .get()
                    .await()
                if (!existingOrders.isEmpty) {
                    return Result.success(existingOrders.documents.map { it.id })
                }
            }

            val batch = db.batch()
            var shopIndex = 0

            for ((groupKey, items) in groupedByShop) {
                val firstProduct = items.first().product
                val shop = shopsByDocId[groupKey]
                    ?: shopsByDocId.values.firstOrNull { candidate ->
                        (firstProduct.shopDocId.isNotBlank() &&
                            (candidate.shopDocId == firstProduct.shopDocId || candidate.ownerId == firstProduct.shopDocId)) ||
                            (firstProduct.ownerId.isNotBlank() &&
                                (candidate.ownerId == firstProduct.ownerId || candidate.shopDocId == firstProduct.ownerId)) ||
                            (firstProduct.shopId.isNotBlank() && candidate.shopId.equals(firstProduct.shopId, ignoreCase = true))
                    }
                    ?: throw IllegalStateException("One or more shops are currently unavailable.")
                if (shop.verificationStatus != "VERIFIED" || shop.shopStatus != "ACTIVE") {
                    throw IllegalStateException("${shop.shopName} is currently unavailable.")
                }

                val resolvedShopDocId = shop.shopDocId.ifBlank { firstProduct.shopDocId }.ifBlank { shop.ownerId }
                val deterministicId = if (cleanKey.isNotEmpty()) {
                    "cod_${cleanKey}_$shopIndex"
                } else {
                    ""
                }
                shopIndex += 1
                val orderRef = if (deterministicId.isNotEmpty()) {
                    db.collection("orders").document(deterministicId)
                } else {
                    db.collection("orders").document()
                }
                val lineItems = items.map { cartItem ->
                    mapOf(
                        "productId" to cartItem.product.productId,
                        "productName" to cartItem.product.productName,
                        "price" to cartItem.product.discountedPrice,
                        "qty" to cartItem.quantity.toLong(),
                        "imageUrl" to cartItem.product.imageUrls.firstOrNull().orEmpty(),
                    )
                }
                val totalAmount = items.sumOf { it.product.discountedPrice * it.quantity }

                val orderPayload = buildMap<String, Any> {
                    put("orderId", orderRef.id)
                    put("customerId", uid)
                    put("customerName", customer.fullName.ifBlank { "Customer" })
                    put("customerPhone", customer.phone.ifBlank { "0000000000" })
                    put("shopDocId", resolvedShopDocId)
                    put("shopId", shop.shopId)
                    put("shopOwnerId", shop.ownerId)
                    put("shopName", shop.shopName)
                    put("deliveryPartnerId", "")
                    put("items", lineItems)
                    put("totalAmount", totalAmount)
                    put("orderAmount", totalAmount)
                    put("paymentMethod", PaymentMethod.COD.name)
                    put("paymentStatus", PaymentStatus.PENDING.name)
                    put("paymentId", "")
                    if (cleanKey.isNotEmpty()) {
                        put("idempotencyKey", cleanKey)
                    }
                    put("deliveryAddress", deliveryAddress.trim())
                    put("orderStatus", OrderStatus.PLACED.name)
                    put("createdAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                batch.set(orderRef, orderPayload)
                createdIds.add(orderRef.id)
            }

            batch.commit().await()
            Result.success(createdIds)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "orders")
            Result.failure(e)
        }
    }

    suspend fun cancelOrder(orderId: String): Result<Unit> {
        return try {
            requireUserId()
            val orderRef = db.collection("orders").document(orderId)
            val snap = runCatching { orderRef.get().await() }.getOrNull()
            val method = snap?.getString("paymentMethod").orEmpty().ifBlank { PaymentMethod.COD.name }
            val updates = mutableMapOf<String, Any>(
                "orderStatus" to OrderStatus.CANCELLED.name,
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            if (method.equals(PaymentMethod.COD.name, ignoreCase = true)) {
                updates["paymentStatus"] = PaymentStatus.CANCELLED.name
            }
            orderRef.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "orders/$orderId")
            Result.failure(e)
        }
    }

    fun observeWishlist(userId: String): Flow<List<WishlistItem>> {
        if (userId.isBlank()) return flowOf(emptyList())
        return db.collection("wishlists")
            .whereEqualTo("userId", userId)
            .snapshots()
            .map { snap ->
                snap.documents.mapNotNull { doc ->
                    runCatching {
                        doc.toObject(
                            WishlistItem::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                        )?.let { item ->
                            item.copy(wishlistId = item.wishlistId.ifBlank { doc.id })
                        }
                    }.getOrNull()
                }.sortedByDescending { it.createdAt?.seconds ?: 0L }
            }
            .catch { error ->
                val root = unwrapFirestoreStreamError(error)
                if (auth.currentUser?.uid == userId) {
                    handleFirestoreError(root, OperationType.LIST, "wishlists")
                }
                throw root
            }
    }

    suspend fun addToWishlist(product: Product): Result<Unit> {
        var docId = "unknown"
        return try {
            val uid = requireUserId()
            val cleanProductId = product.productId.trim()
            require(cleanProductId.isNotEmpty() && VALID_DOC_ID_REGEX.matches(cleanProductId)) {
                "Invalid product identifier."
            }
            docId = "${uid}_$cleanProductId"
            require(docId.length <= 128 && VALID_DOC_ID_REGEX.matches(docId)) {
                "Wishlist identifier exceeds allowed format."
            }
            val payload = mapOf(
                "wishlistId" to docId,
                "userId" to uid,
                "productId" to cleanProductId,
                "shopId" to product.shopId.trim().take(40),
                "productName" to product.productName.trim().ifBlank { "Product" }.take(120),
                "createdAt" to FieldValue.serverTimestamp(),
            )
            db.collection("wishlists").document(docId).set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "wishlists/$docId")
            Result.failure(e)
        }
    }

    suspend fun removeFromWishlist(productId: String): Result<Unit> {
        var docId = "unknown"
        return try {
            val uid = requireUserId()
            val cleanProductId = productId.trim()
            require(cleanProductId.isNotEmpty() && VALID_DOC_ID_REGEX.matches(cleanProductId)) {
                "Invalid product identifier."
            }
            docId = "${uid}_$cleanProductId"
            require(docId.length <= 128 && VALID_DOC_ID_REGEX.matches(docId)) {
                "Wishlist identifier exceeds allowed format."
            }
            db.collection("wishlists").document(docId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "wishlists/$docId")
            Result.failure(e)
        }
    }

    suspend fun fetchPublicCatalogViaFunction(
        endpointUrl: String = DEFAULT_PUBLIC_CATALOG_URL,
        httpClient: OkHttpClient = defaultCatalogHttpClient,
    ): Result<PublicCatalogSnapshot> = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url(endpointUrl)
                .get()
                .header("Accept", "application/json")
                .build()
            httpClient.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val serverErr = runCatching {
                        JSONObject(rawBody).safeString("error")
                    }.getOrDefault("")
                    val suffix = if (serverErr.isNotBlank()) " ($serverErr)" else ""
                    return@withContext Result.failure(
                        IOException("getPublicCatalog returned HTTP ${response.code}$suffix")
                    )
                }
                val root = JSONObject(rawBody)
                if (!root.optBoolean("ok", true)) {
                    val err = root.safeString("error").ifBlank { "Catalog API returned ok=false" }
                    return@withContext Result.failure(IOException(err))
                }
                Result.success(parsePublicCatalogJson(root))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun parsePublicCatalogJson(root: JSONObject): PublicCatalogSnapshot {
        val shopsArr = root.optJSONArray("shops") ?: JSONArray()
        val categoriesArr = root.optJSONArray("categories") ?: JSONArray()
        val productsArr = root.optJSONArray("products") ?: JSONArray()

        val shops = buildList {
            for (i in 0 until shopsArr.length()) {
                val obj = shopsArr.optJSONObject(i) ?: continue
                val verification = obj.safeString("verificationStatus")
                val shopStatus = obj.safeString("shopStatus")
                if (!verification.equals("VERIFIED", ignoreCase = true) ||
                    !shopStatus.equals("ACTIVE", ignoreCase = true)
                ) {
                    continue
                }
                val docId = obj.safeString("shopDocId")
                val ownerId = obj.safeString("ownerId").ifBlank { docId }
                if (docId.isBlank() && ownerId.isBlank()) continue
                val workingDaysArr = obj.optJSONArray("workingDays")
                val workingDays = buildList {
                    if (workingDaysArr != null) {
                        for (j in 0 until workingDaysArr.length()) {
                            val day = workingDaysArr.optString(j, "").trim()
                            if (day.isNotBlank()) add(day)
                        }
                    }
                }.ifEmpty { listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat") }
                val rawLogo = obj.safeString("logoUrl")
                    .replace("http://res.cloudinary.com/", "https://res.cloudinary.com/")
                val createdSec = obj.optLong("createdAtSeconds", 0L)

                add(
                    Shop(
                        shopDocId = docId.ifBlank { ownerId },
                        shopId = obj.safeString("shopId").uppercase(),
                        ownerId = ownerId,
                        shopName = obj.safeString("shopName"),
                        shopAddress = obj.safeString("shopAddress"),
                        pinCode = obj.safeString("pinCode"),
                        category = obj.safeString("category"),
                        description = obj.safeString("description"),
                        verificationStatus = "VERIFIED",
                        shopStatus = "ACTIVE",
                        manuallyClosed = obj.optBoolean("manuallyClosed", false),
                        openingTime = obj.safeString("openingTime").ifBlank { "09:00 AM" },
                        closingTime = obj.safeString("closingTime").ifBlank { "09:00 PM" },
                        workingDays = workingDays,
                        weeklyHoliday = obj.safeString("weeklyHoliday").ifBlank { "Sunday" },
                        logoUrl = rawLogo,
                        createdAt = if (createdSec > 0L) Timestamp(createdSec, 0) else null,
                    )
                )
            }
        }.sortedBy { it.shopName.lowercase() }

        val categories = buildList {
            for (i in 0 until categoriesArr.length()) {
                val obj = categoriesArr.optJSONObject(i) ?: continue
                val name = obj.safeString("categoryName")
                val status = obj.safeString("categoryStatus").ifBlank { "ACTIVE" }
                if (name.isBlank() || !status.equals("ACTIVE", ignoreCase = true)) continue
                add(
                    Category(
                        categoryId = obj.safeString("categoryId").ifBlank { name },
                        categoryName = name,
                        categoryStatus = "ACTIVE",
                    )
                )
            }
        }.sortedBy { it.categoryName.lowercase() }

        val products = buildList {
            for (i in 0 until productsArr.length()) {
                val obj = productsArr.optJSONObject(i) ?: continue
                val productStatus = obj.safeString("productStatus")
                val moderationStatus = obj.safeString("moderationStatus")
                val shopVerified = obj.optBoolean("shopVerified", false)
                val shopActive = obj.optBoolean("shopActive", false)
                if (!productStatus.equals("ACTIVE", ignoreCase = true) ||
                    !moderationStatus.equals("APPROVED", ignoreCase = true) ||
                    !shopVerified || !shopActive
                ) {
                    continue
                }
                val productId = obj.safeString("productId")
                if (productId.isBlank()) continue

                val imgArr = obj.optJSONArray("imageUrls")
                val imageUrls = buildList {
                    if (imgArr != null) {
                        for (j in 0 until imgArr.length()) {
                            val url = imgArr.optString(j, "")
                                .trim()
                                .replace("http://res.cloudinary.com/", "https://res.cloudinary.com/")
                            if (ALLOWED_CLOUDINARY_IMAGE_PREFIXES.any { url.startsWith(it) }) {
                                add(url)
                            }
                            if (size >= 5) break
                        }
                    }
                }
                val pubArr = obj.optJSONArray("imagePublicIds")
                val imagePublicIds = buildList {
                    if (pubArr != null) {
                        for (j in 0 until pubArr.length()) {
                            val pid = pubArr.optString(j, "").trim()
                            if (pid.isNotBlank()) add(pid)
                            if (size >= 5) break
                        }
                    }
                }

                val createdSec = obj.optLong("createdAtSeconds", 0L)
                val createdNano = obj.optInt("createdAtNanoseconds", 0).coerceIn(0, 999_999_999)
                val updatedSec = obj.optLong("updatedAtSeconds", 0L)

                add(
                    Product(
                        productId = productId,
                        shopDocId = obj.safeString("shopDocId"),
                        shopId = obj.safeString("shopId").uppercase(),
                        shopName = obj.safeString("shopName"),
                        shopVerified = true,
                        shopActive = true,
                        ownerId = obj.safeString("ownerId"),
                        productName = obj.safeString("productName"),
                        description = obj.safeString("description"),
                        category = obj.safeString("category"),
                        categoryId = obj.safeString("categoryId"),
                        categoryName = obj.safeString("categoryName"),
                        price = obj.optDouble("price", 0.0).takeIf { it.isFinite() } ?: 0.0,
                        discount = obj.optDouble("discount", 0.0).takeIf { it.isFinite() } ?: 0.0,
                        stock = obj.optLong("stock", 0L).coerceAtLeast(0L),
                        imageUrls = imageUrls,
                        imagePublicIds = imagePublicIds,
                        moderationStatus = "APPROVED",
                        productStatus = "ACTIVE",
                        createdAt = if (createdSec > 0L) Timestamp(createdSec, createdNano) else null,
                        updatedAt = if (updatedSec > 0L) Timestamp(updatedSec, 0) else null,
                    )
                )
            }
        }.sortedWith(
            compareByDescending<Product> { it.createdAt?.seconds ?: 0L }
                .thenByDescending { it.createdAt?.nanoseconds ?: 0 }
                .thenBy { it.productId }
        )

        return PublicCatalogSnapshot(
            shops = shops,
            categories = categories,
            products = products,
        )
    }

    private fun JSONObject.safeString(key: String): String =
        if (isNull(key)) "" else optString(key, "").trim()

    companion object {
        const val DEFAULT_PUBLIC_CATALOG_URL =
            "https://asia-south1-apbazaar-9c3e3.cloudfunctions.net/getPublicCatalog"

        private val ALLOWED_CLOUDINARY_IMAGE_PREFIXES = listOf(
            "https://res.cloudinary.com/arun_bazaar/image/upload/",
            "https://res.cloudinary.com/nm8b52yz/image/upload/",
        )

        private val VALID_DOC_ID_REGEX = Regex("^[a-zA-Z0-9_\\-]+$")

        private val defaultCatalogHttpClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .build()
        }
    }
}
