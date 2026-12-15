package com.example.data

import android.content.Context
import com.example.R
import com.example.core.OperationType
import com.example.core.handleFirestoreError
import com.example.core.unwrapFirestoreStreamError
import com.example.model.DeliveryPartner
import com.example.model.Order
import com.example.model.Product
import com.example.model.Shop
import com.example.model.UserRole
import com.example.model.VerificationStatus
import com.example.ui.auth.CustomerAuthValidator
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.snapshots
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.functions.FirebaseFunctionsException
import com.google.firebase.functions.functions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class ShopOwnerRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
    private val functions: FirebaseFunctions = Firebase.functions("asia-south1"),
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String =
        auth.currentUser?.uid ?: throw IllegalStateException("User must be signed in.")

    fun observeMyShop(ownerId: String): Flow<Shop?> =
        db.collection("shops")
            .whereEqualTo("ownerId", ownerId)
            .snapshots()
            .map { snap ->
                snap.documents.firstOrNull()?.let { doc ->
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
                }
            }
            .catch { error ->
                val root = unwrapFirestoreStreamError(error)
                if (auth.currentUser?.uid == ownerId) {
                    handleFirestoreError(root, OperationType.LIST, "shops")
                }
                throw root
            }

    fun observeMyProducts(ownerId: String): Flow<List<Product>> =
        db.collection("products")
            .whereEqualTo("ownerId", ownerId)
            .snapshots()
            .map { snap ->
                snap.documents.mapNotNull { doc ->
                    runCatching {
                        doc.toObject(
                            Product::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )?.let { p -> p.copy(productId = p.productId.ifBlank { doc.id }) }
                    }.getOrNull()
                }.filter { it.productStatus != "DELETED" }
                    .sortedByDescending { it.createdAt?.seconds ?: 0L }
            }
            .catch { error ->
                val root = unwrapFirestoreStreamError(error)
                if (auth.currentUser?.uid == ownerId) {
                    handleFirestoreError(root, OperationType.LIST, "products")
                }
                throw root
            }

    fun observeShopOrders(ownerId: String): Flow<List<Order>> =
        db.collection("orders")
            .whereEqualTo("shopOwnerId", ownerId)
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
                if (auth.currentUser?.uid == ownerId) {
                    handleFirestoreError(root, OperationType.LIST, "orders")
                }
                throw root
            }

    fun observeShopDeliveryPartners(
        ownerId: String,
        shopId: String = "",
    ): Flow<List<DeliveryPartner>> {
        val cleanShopId = CustomerAuthValidator.normalizeShopId(shopId)
        return db.collection("deliveryPartners")
            .whereEqualTo("verificationStatus", "VERIFIED")
            .whereEqualTo("accountStatus", "ACTIVE")
            .snapshots()
            .map { snap ->
                snap.documents.mapNotNull { doc ->
                    runCatching {
                        doc.toObject(
                            DeliveryPartner::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )?.let { p -> p.copy(partnerId = p.partnerId.ifBlank { doc.id }) }
                    }.getOrNull()
                }.filter { partner ->
                    val partnerShopId = CustomerAuthValidator.normalizeShopId(partner.linkedShopId)
                    if (cleanShopId.isNotBlank()) {
                        partnerShopId == cleanShopId
                    } else {
                        partner.shopOwnerId == ownerId
                    }
                }.sortedBy { it.fullName }
            }
            .catch { error ->
                val root = unwrapFirestoreStreamError(error)
                if (auth.currentUser?.uid == ownerId) {
                    handleFirestoreError(root, OperationType.LIST, "deliveryPartners")
                }
                throw root
            }
    }

    suspend fun syncShopDirectoryIfVerified(shop: Shop) {
        val cleanShopId = CustomerAuthValidator.normalizeShopId(shop.shopId)
        if (cleanShopId.isEmpty() || !Regex("^ABZ-SHOP-[0-9]+$").matches(cleanShopId)) return
        if (shop.verificationStatus != VerificationStatus.VERIFIED.name) return
        val uid = auth.currentUser?.uid ?: return
        if (uid != shop.ownerId && uid != shop.shopDocId) return
        val docId = shop.shopDocId.ifBlank { uid }
        val safeShopName = shop.shopName.takeIf { it.length >= 2 } ?: "Shop"
        val safeCategory = shop.category.takeIf { it.length >= 2 } ?: "General"
        val dirRef = db.collection("shopDirectory").document(cleanShopId)
        runCatching {
            val existingDir = runCatching { dirRef.get().await() }.getOrNull()
            val alreadySynced = existingDir != null && existingDir.exists() &&
                existingDir.getString("shopDocId") == docId &&
                existingDir.getString("shopName") == safeShopName &&
                existingDir.getString("category") == safeCategory &&
                existingDir.getString("verificationStatus") == shop.verificationStatus &&
                existingDir.getString("shopStatus") == shop.shopStatus
            if (!alreadySynced) {
                dirRef.set(
                    mapOf(
                        "shopId" to cleanShopId,
                        "shopDocId" to docId,
                        "shopName" to safeShopName.take(100),
                        "category" to safeCategory.take(60),
                        "verificationStatus" to shop.verificationStatus,
                        "shopStatus" to shop.shopStatus,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
        }
    }

    suspend fun syncShopLogoIfMissing(shop: Shop, ownerPhotoUrl: String) {
        val uid = auth.currentUser?.uid ?: return
        if (uid != shop.ownerId && uid != shop.shopDocId) return
        val docId = shop.shopDocId.ifBlank {
            runCatching {
                db.collection("shops").whereEqualTo("ownerId", uid).limit(1).get().await()
                    .documents.firstOrNull()?.id
            }.getOrNull().orEmpty().ifBlank { uid }
        }
        runCatching {
            val shopRef = db.collection("shops").document(docId)
            val userRef = db.collection("users").document(uid)
            val shopSnap = shopRef.get().await()
            if (!shopSnap.exists()) return
            val userSnap = userRef.get().await()

            val firestoreShopLogo = shopSnap.getString("logoUrl").orEmpty().trim()
            val legacyShopLogo = listOf("photoUrl", "shopLogoUrl", "shopLogo", "imageUrl")
                .firstNotNullOfOrNull { key -> shopSnap.getString(key)?.trim()?.takeIf { it.isNotEmpty() } }
                .orEmpty()
            val firestoreUserPhoto = userSnap.getString("photoUrl").orEmpty().trim()
            val cleanOwnerPhoto = ownerPhotoUrl.trim()

            val targetLogo = firestoreShopLogo
                .ifBlank { legacyShopLogo }
                .ifBlank { firestoreUserPhoto }
                .ifBlank { cleanOwnerPhoto }
                .ifBlank { shop.resolvedLogoUrl }

            if (targetLogo.isBlank()) return

            val needsShopLogoUpdate = firestoreShopLogo.isBlank()
            val needsUserPhotoUpdate = userSnap.exists() && firestoreUserPhoto.isBlank()
            if (!needsShopLogoUpdate && !needsUserPhotoUpdate) return

            db.runBatch { batch ->
                if (needsShopLogoUpdate) {
                    batch.update(
                        shopRef,
                        mapOf(
                            "logoUrl" to targetLogo,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                    )
                }
                if (needsUserPhotoUpdate) {
                    batch.update(
                        userRef,
                        mapOf(
                            "photoUrl" to targetLogo,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                    )
                }
            }.await()
        }
    }

    suspend fun updateShopLogoUrl(shop: Shop, logoUrl: String): Result<Unit> {
        val cleanLogo = logoUrl.trim()
        if (cleanLogo.isBlank()) {
            return Result.failure(IllegalArgumentException("Shop logo URL cannot be blank."))
        }
        val uid = auth.currentUser?.uid
            ?: return Result.failure(IllegalStateException("User must be signed in."))
        val targetDocId = shop.shopDocId.ifBlank {
            runCatching {
                db.collection("shops").whereEqualTo("ownerId", uid).limit(1).get().await()
                    .documents.firstOrNull()?.id
            }.getOrNull().orEmpty().ifBlank { uid }
        }
        return try {
            val shopRef = db.collection("shops").document(targetDocId)
            val userRef = db.collection("users").document(uid)
            val userSnap = userRef.get().await()
            db.runBatch { batch ->
                batch.update(
                    shopRef,
                    mapOf(
                        "logoUrl" to cleanLogo,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
                if (userSnap.exists()) {
                    batch.update(
                        userRef,
                        mapOf(
                            "photoUrl" to cleanLogo,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                    )
                }
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "shops/$targetDocId")
            Result.failure(IllegalStateException(CustomerAuthValidator.mapFirebaseException(e), e))
        }
    }

    suspend fun registerShopOwner(
        ownerFullName: String,
        shopName: String,
        phone: String,
        email: String,
        shopAddress: String,
        pinCode: String = "",
        category: String = "General",
        description: String = "",
    ): Result<Unit> {
        return try {
            val uid = requireUserId()
            val cleanOwnerName = ownerFullName.trim()
            val cleanShopName = shopName.trim()
            val cleanPhone = phone.trim()
            val cleanEmail = email.trim().ifBlank { auth.currentUser?.email.orEmpty() }
            val cleanAddress = shopAddress.trim()
            val cleanPin = pinCode.trim()
            val cleanCategory = category.trim().ifBlank { "General" }
            val cleanDescription = description.trim()

            val userPayload = mapOf(
                "uid" to uid,
                "fullName" to cleanOwnerName,
                "email" to cleanEmail,
                "phone" to cleanPhone,
                "role" to UserRole.SHOP_OWNER.name,
                "accountStatus" to "ACTIVE",
                "address" to cleanAddress,
                "pinCode" to cleanPin,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            val shopPayload = mapOf(
                "shopId" to "",
                "ownerId" to uid,
                "shopName" to cleanShopName,
                "shopAddress" to cleanAddress,
                "pinCode" to cleanPin,
                "phone" to cleanPhone,
                "category" to cleanCategory,
                "description" to cleanDescription,
                "logoUrl" to "",
                "verificationStatus" to VerificationStatus.PENDING_APPROVAL.name,
                "shopStatus" to "ACTIVE",
                "manuallyClosed" to false,
                "openingTime" to "09:00 AM",
                "closingTime" to "09:00 PM",
                "workingDays" to listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat"),
                "weeklyHoliday" to "Sunday",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )

            db.runBatch { batch ->
                batch.set(db.collection("users").document(uid), userPayload)
                batch.set(db.collection("shops").document(uid), shopPayload)
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val uid = auth.currentUser?.uid
            handleFirestoreError(e, OperationType.WRITE, "shops/$uid")
            Result.failure(IllegalStateException(CustomerAuthValidator.mapFirebaseException(e), e))
        }
    }

    suspend fun publishProduct(
        productId: String? = null,
        productName: String,
        description: String,
        category: String,
        price: Double,
        discount: Double,
        stock: Int,
        imageUrls: List<String>,
        categoryId: String = "",
    ): Result<String> {
        return try {
            val uid = requireUserId()
            val cleanName = productName.trim()
            val cleanDesc = description.trim()
            val cleanCategory = category.trim()
            val cleanCategoryId = categoryId.trim()
            val cleanUrls = imageUrls.map { it.trim() }.filter { it.isNotBlank() }

            if (cleanCategory.length < 2) {
                return Result.failure(IllegalArgumentException("Please select a product category."))
            }
            if (cleanUrls.isEmpty() || cleanUrls.size > 5) {
                return Result.failure(IllegalArgumentException("Between 1 and 5 product images are required."))
            }
            if (cleanUrls.any { !isAllowedCloudinaryUrl(it) }) {
                return Result.failure(
                    IllegalArgumentException("All product images must be valid Cloudinary HTTPS URLs.")
                )
            }

            val payload = hashMapOf<String, Any>(
                "productName" to cleanName,
                "description" to cleanDesc,
                "category" to cleanCategory,
                "categoryId" to cleanCategoryId,
                "categoryName" to cleanCategory,
                "price" to price,
                "discount" to discount,
                "stock" to stock,
                "imageUrls" to cleanUrls,
                "moderationPassed" to true,
            )
            if (!productId.isNullOrBlank()) {
                payload["productId"] = productId
            }

            try {
                val result = functions.getHttpsCallable("publishProduct").call(payload).await()
                val data = result.getData() as? Map<*, *>
                val createdId = data?.get("productId") as? String ?: productId.orEmpty()
                Result.success(createdId)
            } catch (fnErr: FirebaseFunctionsException) {
                if (fnErr.code != FirebaseFunctionsException.Code.NOT_FOUND) {
                    throw fnErr
                }
                publishProductDirectlyToFirestore(
                    uid = uid,
                    productId = productId,
                    productName = cleanName,
                    description = cleanDesc,
                    categoryId = cleanCategoryId,
                    category = cleanCategory,
                    price = price,
                    discount = discount,
                    stock = stock,
                    imageUrls = cleanUrls,
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseFunctionsException) {
            Result.failure(IllegalStateException(CustomerAuthValidator.mapFunctionsException(e), e))
        } catch (e: Exception) {
            Result.failure(IllegalStateException(CustomerAuthValidator.mapFirebaseException(e), e))
        }
    }

    private suspend fun publishProductDirectlyToFirestore(
        uid: String,
        productId: String?,
        productName: String,
        description: String,
        categoryId: String,
        category: String,
        price: Double,
        discount: Double,
        stock: Int,
        imageUrls: List<String>,
    ): Result<String> {
        val shopRef = db.collection("shops").document(uid)
        val shopSnap = shopRef.get().await()
        val resolvedShopDoc = if (shopSnap.exists()) {
            shopSnap
        } else {
            db.collection("shops").whereEqualTo("ownerId", uid).limit(1).get().await()
                .documents.firstOrNull()
        } ?: return Result.failure(IllegalStateException("Shop record not found."))

        val verificationStatus = resolvedShopDoc.getString("verificationStatus").orEmpty()
        val shopStatus = resolvedShopDoc.getString("shopStatus").orEmpty()
        val shopId = resolvedShopDoc.getString("shopId").orEmpty()
        val shopName = resolvedShopDoc.getString("shopName").orEmpty().ifBlank { "Shop" }

        if (verificationStatus != VerificationStatus.VERIFIED.name || shopStatus != "ACTIVE" || shopId.isBlank()) {
            return Result.failure(
                IllegalStateException("Only verified active shops can publish products.")
            )
        }

        val prodRef = if (!productId.isNullOrBlank()) {
            db.collection("products").document(productId)
        } else {
            db.collection("products").document()
        }

        if (!productId.isNullOrBlank()) {
            val existing = prodRef.get().await()
            if (!existing.exists()) {
                return Result.failure(IllegalStateException("Product to update was not found."))
            }
            if (existing.getString("ownerId") != uid) {
                return Result.failure(IllegalStateException("You can only update your own products."))
            }
            if (existing.getString("productStatus") == "DELETED") {
                return Result.failure(IllegalStateException("Deleted products cannot be updated."))
            }
            prodRef.update(
                mapOf(
                    "productName" to productName,
                    "description" to description,
                    "category" to category,
                    "categoryId" to categoryId,
                    "categoryName" to category,
                    "price" to price,
                    "discount" to discount,
                    "stock" to stock.toLong(),
                    "imageUrls" to imageUrls,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
        } else {
            prodRef.set(
                mapOf(
                    "productId" to prodRef.id,
                    "shopDocId" to resolvedShopDoc.id,
                    "shopId" to shopId,
                    "shopName" to shopName,
                    "shopVerified" to true,
                    "shopActive" to true,
                    "ownerId" to uid,
                    "productName" to productName,
                    "description" to description,
                    "category" to category,
                    "categoryId" to categoryId,
                    "categoryName" to category,
                    "price" to price,
                    "discount" to discount,
                    "stock" to stock.toLong(),
                    "imageUrls" to imageUrls,
                    "moderationStatus" to "APPROVED",
                    "productStatus" to "ACTIVE",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
        }
        return Result.success(prodRef.id)
    }

    private fun isAllowedCloudinaryUrl(url: String): Boolean =
        url.startsWith("https://res.cloudinary.com/arun_bazaar/image/upload/") ||
            url.startsWith("https://res.cloudinary.com/nm8b52yz/image/upload/")

    suspend fun updateProductDetails(
        productId: String,
        productName: String,
        description: String,
        category: String,
        price: Double,
        discount: Double,
        stock: Int,
    ): Result<Unit> {
        return try {
            requireUserId()
            db.collection("products").document(productId)
                .update(
                    mapOf(
                        "productName" to productName.trim(),
                        "description" to description.trim(),
                        "category" to category.trim(),
                        "price" to price,
                        "discount" to discount,
                        "stock" to stock.toLong(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "products/$productId")
            Result.failure(e)
        }
    }

    suspend fun deleteProduct(productId: String): Result<Unit> {
        return try {
            requireUserId()
            db.collection("products").document(productId)
                .update(
                    mapOf(
                        "productStatus" to "DELETED",
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "products/$productId")
            Result.failure(e)
        }
    }

    suspend fun updateShopTimingsAndStatus(
        shopDocId: String,
        openingTime: String,
        closingTime: String,
        workingDays: List<String>,
        weeklyHoliday: String,
        manuallyClosed: Boolean,
    ): Result<Unit> {
        return try {
            requireUserId()
            db.collection("shops").document(shopDocId)
                .update(
                    mapOf(
                        "openingTime" to openingTime.trim(),
                        "closingTime" to closingTime.trim(),
                        "workingDays" to workingDays,
                        "weeklyHoliday" to weeklyHoliday.trim(),
                        "manuallyClosed" to manuallyClosed,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "shops/$shopDocId")
            Result.failure(e)
        }
    }

    suspend fun updateOrderStatus(
        orderId: String,
        newStatus: String,
        deliveryPartnerId: String,
    ): Result<Unit> {
        return try {
            val uid = requireUserId()
            val cleanPartnerId = deliveryPartnerId.trim()
            val orderRef = db.collection("orders").document(orderId)
            val orderSnap = orderRef.get().await()
            if (!orderSnap.exists()) {
                return Result.failure(IllegalStateException("Order not found."))
            }
            if (orderSnap.getString("shopOwnerId").orEmpty() != uid) {
                return Result.failure(IllegalStateException("You are not authorized to update this order."))
            }

            if (newStatus != "CANCELLED" || cleanPartnerId.isNotBlank()) {
                val orderShopDocId = orderSnap.getString("shopDocId").orEmpty().ifBlank { uid }
                val primaryShopSnap = db.collection("shops").document(orderShopDocId).get().await()
                val shopSnap = if (primaryShopSnap.exists()) {
                    primaryShopSnap
                } else {
                    db.collection("shops").whereEqualTo("ownerId", uid).limit(1).get().await()
                        .documents.firstOrNull()
                } ?: return Result.failure(IllegalStateException("Shop record not found."))

                val verificationStatus = shopSnap.getString("verificationStatus").orEmpty()
                val shopStatus = shopSnap.getString("shopStatus").orEmpty()
                val shopId = CustomerAuthValidator.normalizeShopId(shopSnap.getString("shopId").orEmpty())
                if (verificationStatus != VerificationStatus.VERIFIED.name ||
                    shopStatus != "ACTIVE" ||
                    CustomerAuthValidator.validateShopOwnerUniqueId(shopId) != null
                ) {
                    return Result.failure(
                        IllegalStateException("Only verified, active shops can process or assign orders.")
                    )
                }

                val orderShopId = CustomerAuthValidator.normalizeShopId(orderSnap.getString("shopId").orEmpty())
                val effectiveShopId = if (orderShopId.isNotBlank()) orderShopId else shopId
                if (shopId != effectiveShopId) {
                    return Result.failure(
                        IllegalStateException("Order Shop ID ($effectiveShopId) does not match your verified Shop ID ($shopId).")
                    )
                }

                if (newStatus == "OUT_FOR_DELIVERY" && cleanPartnerId.isBlank()) {
                    return Result.failure(
                        IllegalArgumentException("Please select a verified delivery partner before dispatching.")
                    )
                }

                if (cleanPartnerId.isNotBlank() && newStatus != "CANCELLED") {
                    val partnerSnap = db.collection("deliveryPartners").document(cleanPartnerId).get().await()
                    if (!partnerSnap.exists()) {
                        return Result.failure(IllegalStateException("Selected delivery partner was not found."))
                    }
                    val partnerVerification = partnerSnap.getString("verificationStatus").orEmpty()
                    val partnerAccount = partnerSnap.getString("accountStatus").orEmpty()
                    if (partnerVerification != VerificationStatus.VERIFIED.name || partnerAccount != "ACTIVE") {
                        return Result.failure(
                            IllegalStateException("Only Admin-approved, active delivery partners can be assigned to orders.")
                        )
                    }
                    val partnerLinkedShopId = CustomerAuthValidator.normalizeShopId(
                        partnerSnap.getString("linkedShopId").orEmpty()
                    )
                    if (partnerLinkedShopId != effectiveShopId) {
                        return Result.failure(
                            IllegalStateException(
                                "Delivery partner is associated with ${partnerLinkedShopId.ifBlank { "no shop" }} and cannot be assigned to $effectiveShopId."
                            )
                        )
                    }
                }
            }

            orderRef
                .update(
                    mapOf(
                        "orderStatus" to newStatus,
                        "deliveryPartnerId" to cleanPartnerId,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "orders/$orderId")
            Result.failure(IllegalStateException(CustomerAuthValidator.mapFirebaseException(e), e))
        }
    }
}
