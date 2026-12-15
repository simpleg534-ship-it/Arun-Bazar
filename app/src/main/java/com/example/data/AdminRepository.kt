package com.example.data

import android.content.Context
import com.example.R
import com.example.core.OperationType
import com.example.core.handleFirestoreError
import com.example.core.unwrapFirestoreStreamError
import com.example.model.Category
import com.example.model.DeliveryPartner
import com.example.model.Order
import com.example.model.Product
import com.example.model.Shop
import com.example.model.UserProfile
import com.example.model.UserRole
import com.example.ui.auth.CustomerAuthValidator
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.WriteBatch
import com.google.firebase.firestore.snapshots
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.functions.FirebaseFunctionsException
import com.google.firebase.functions.functions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class AdminRepository(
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
        auth.currentUser?.uid ?: throw IllegalStateException("Admin must be signed in.")

    fun observeAllUsers(): Flow<List<UserProfile>> =
        db.collection("users").snapshots()
            .map { snap ->
                snap.documents.mapNotNull { doc ->
                    runCatching {
                        doc.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                            ?.let { u ->
                                val resolvedName = u.fullName.trim()
                                    .ifBlank { doc.getString("name").orEmpty().trim() }
                                u.copy(
                                    uid = u.uid.ifBlank { doc.id },
                                    fullName = resolvedName,
                                )
                            }
                    }.getOrNull()
                }.sortedByDescending { it.createdAt?.seconds ?: 0L }
            }
            .catch { error ->
                val root = unwrapFirestoreStreamError(error)
                handleFirestoreError(root, OperationType.LIST, "users")
                throw root
            }

    fun observeAllShops(): Flow<List<Shop>> =
        db.collection("shops").snapshots()
            .map { snap ->
                snap.documents.mapNotNull { doc ->
                    runCatching {
                        doc.toObject(Shop::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                            ?.let { s ->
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
                }.sortedByDescending { it.createdAt?.seconds ?: 0L }
            }
            .catch { error ->
                val root = unwrapFirestoreStreamError(error)
                handleFirestoreError(root, OperationType.LIST, "shops")
                throw root
            }

    fun observeAllProducts(): Flow<List<Product>> =
        db.collection("products").snapshots()
            .map { snap ->
                snap.documents.mapNotNull { doc ->
                    runCatching {
                        doc.toObject(Product::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                            ?.let { p -> p.copy(productId = p.productId.ifBlank { doc.id }) }
                    }.getOrNull()
                }.sortedByDescending { it.createdAt?.seconds ?: 0L }
            }
            .catch { error ->
                val root = unwrapFirestoreStreamError(error)
                handleFirestoreError(root, OperationType.LIST, "products")
                throw root
            }

    fun observeAllDeliveryPartners(): Flow<List<DeliveryPartner>> =
        db.collection("deliveryPartners").snapshots()
            .map { snap ->
                snap.documents.mapNotNull { doc ->
                    runCatching {
                        doc.toObject(DeliveryPartner::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                            ?.let { p -> p.copy(partnerId = p.partnerId.ifBlank { doc.id }) }
                    }.getOrNull()
                }
            }
            .catch { error ->
                val root = unwrapFirestoreStreamError(error)
                handleFirestoreError(root, OperationType.LIST, "deliveryPartners")
                throw root
            }

    fun observeAllOrders(): Flow<List<Order>> =
        db.collection("orders").snapshots()
            .map { snap ->
                snap.documents.mapNotNull { doc ->
                    runCatching {
                        doc.toObject(Order::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                            ?.let { o ->
                                o.copy(
                                    orderId = o.orderId.ifBlank { doc.id },
                                    shopName = o.shopName.ifBlank { "Shop" },
                                    customerName = o.customerName.ifBlank { "Customer" },
                                    orderStatus = o.orderStatus.ifBlank { "PLACED" },
                                )
                            }
                    }.getOrNull()
                }.sortedByDescending { it.createdAt?.seconds ?: 0L }
            }
            .catch { error ->
                val root = unwrapFirestoreStreamError(error)
                handleFirestoreError(root, OperationType.LIST, "orders")
                throw root
            }

    fun observeAllCategories(): Flow<List<Category>> =
        db.collection("categories").snapshots()
            .map { snap ->
                snap.documents.mapNotNull { doc ->
                    runCatching {
                        doc.toObject(Category::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                            ?.let { c ->
                                c.copy(
                                    categoryId = c.categoryId.ifBlank { doc.id },
                                    categoryName = c.categoryName.ifBlank { "Category" },
                                    categoryStatus = c.categoryStatus.ifBlank { "ACTIVE" },
                                )
                            }
                    }.getOrNull()
                }.sortedBy { it.categoryName.lowercase() }
            }
            .catch { error ->
                val root = unwrapFirestoreStreamError(error)
                handleFirestoreError(root, OperationType.LIST, "categories")
                throw root
            }

    private fun WriteBatch.enqueueNotification(
        userId: String,
        title: String,
        message: String,
        type: String,
    ) {
        if (userId.isBlank()) return
        val notifRef = db.collection("notifications").document()
        set(
            notifRef,
            mapOf(
                "notificationId" to notifRef.id,
                "userId" to userId,
                "title" to title.take(120),
                "message" to message.take(500),
                "read" to false,
                "type" to type.take(40),
                "createdAt" to FieldValue.serverTimestamp(),
            ),
        )
    }

    suspend fun registerAdmin(
        registrationCode: String,
        fullName: String,
        phone: String,
        email: String,
    ): Result<Unit> {
        return try {
            val uid = requireUserId()
            val cleanName = fullName.trim()
            val cleanPhone = phone.trim()
            val cleanEmail = email.trim().ifBlank { auth.currentUser?.email.orEmpty() }
            val payload = hashMapOf(
                "registrationCode" to registrationCode.trim(),
                "fullName" to cleanName,
                "phone" to cleanPhone,
                "email" to cleanEmail,
            )
            try {
                functions.getHttpsCallable("registerAdmin").call(payload).await()
                auth.currentUser?.getIdToken(true)?.await()
                Result.success(Unit)
            } catch (fnErr: FirebaseFunctionsException) {
                if (fnErr.code != FirebaseFunctionsException.Code.NOT_FOUND) {
                    throw fnErr
                }
                // Cloud Functions are not deployed yet: verify remote appConfig/adminSettings toggle first
                // (Firestore Security Rules also enforce appConfig/adminSettings.adminRegistrationEnabled == true server-side).
                val adminConfigSnap = runCatching {
                    db.collection("appConfig").document("adminSettings").get().await()
                }.getOrNull()
                if (adminConfigSnap == null || !adminConfigSnap.exists() ||
                    (adminConfigSnap.get("adminRegistrationEnabled") as? Boolean != true)
                ) {
                    return Result.failure(
                        IllegalStateException("Admin registration is currently disabled.")
                    )
                }
                // 1) If UID was pre-added to /admins/{uid}, create /users/{uid}.
                // 2) Otherwise run an atomic 3-doc bootstrap batch so Firestore Security Rules
                //    verify registrationCode against settings/security.verificationCode server-side
                //    (never reading settings/security on the client).
                val isPreAuthorizedAdmin = runCatching {
                    db.collection("admins").document(uid).get().await().exists()
                }.getOrDefault(false)
                if (isPreAuthorizedAdmin) {
                    db.collection("users").document(uid).set(
                        mapOf(
                            "uid" to uid,
                            "fullName" to cleanName,
                            "email" to cleanEmail,
                            "phone" to cleanPhone,
                            "role" to UserRole.ADMIN.name,
                            "accountStatus" to "ACTIVE",
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                    ).await()
                } else {
                    val cleanCode = registrationCode.trim()
                    if (cleanCode.length < 4) {
                        return Result.failure(
                            IllegalStateException("Please enter a valid admin authorization code.")
                        )
                    }
                    try {
                        db.runBatch { batch ->
                            batch.set(
                                db.collection("adminVerification").document(uid),
                                mapOf(
                                    "uid" to uid,
                                    "code" to cleanCode,
                                    "createdAt" to FieldValue.serverTimestamp(),
                                ),
                            )
                            batch.set(
                                db.collection("admins").document(uid),
                                mapOf(
                                    "uid" to uid,
                                    "email" to cleanEmail,
                                    "createdAt" to FieldValue.serverTimestamp(),
                                ),
                            )
                            batch.set(
                                db.collection("users").document(uid),
                                mapOf(
                                    "uid" to uid,
                                    "fullName" to cleanName,
                                    "email" to cleanEmail,
                                    "phone" to cleanPhone,
                                    "role" to UserRole.ADMIN.name,
                                    "accountStatus" to "ACTIVE",
                                    "createdAt" to FieldValue.serverTimestamp(),
                                    "updatedAt" to FieldValue.serverTimestamp(),
                                ),
                            )
                        }.await()
                    } catch (fsErr: FirebaseFirestoreException) {
                        if (fsErr.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                            val stillEnabled = runCatching {
                                val snap = db.collection("appConfig").document("adminSettings").get().await()
                                snap.exists() && (snap.get("adminRegistrationEnabled") as? Boolean == true)
                            }.getOrDefault(false)
                            val errorMsg = if (!stillEnabled) {
                                "Admin registration is currently disabled."
                            } else {
                                "Invalid admin authorization code, or 'settings/security.verificationCode' and Firestore security rules are not configured in project apbazaar-9c3e3."
                            }
                            return Result.failure(IllegalStateException(errorMsg))
                        }
                        throw fsErr
                    }
                }
                Result.success(Unit)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IllegalStateException(CustomerAuthValidator.mapFirebaseException(e), e))
        }
    }

    suspend fun approveShop(shopDocId: String): Result<String> {
        return try {
            requireUserId()
            try {
                val res = functions.getHttpsCallable("approveShop")
                    .call(hashMapOf("shopDocId" to shopDocId))
                    .await()
                val data = res.getData() as? Map<*, *>
                Result.success(data?.get("shopId") as? String ?: "")
            } catch (fnErr: FirebaseFunctionsException) {
                if (fnErr.code != FirebaseFunctionsException.Code.NOT_FOUND &&
                    fnErr.code != FirebaseFunctionsException.Code.UNIMPLEMENTED) throw fnErr
                val shopRef = db.collection("shops").document(shopDocId)
                val shopPreSnap = shopRef.get().await()
                val resolvedOwnerId = shopPreSnap.getString("ownerId").orEmpty().trim().ifBlank { shopDocId }
                val allShops = db.collection("shops").get().await()
                val maxNum = allShops.documents
                    .mapNotNull { doc ->
                        val raw = CustomerAuthValidator.normalizeShopId(doc.getString("shopId").orEmpty())
                        Regex("^ABZ-SHOP-(\\d+)$").matchEntire(raw)?.groupValues?.get(1)?.toIntOrNull()
                    }
                    .maxOrNull() ?: 10000
                val nextNum = maxOf(10000, maxNum) + 1
                val candidateShopId = "ABZ-SHOP-$nextNum"
                val productsSnap = db.collection("products").whereEqualTo("shopDocId", shopDocId).get().await()
                val ownerPhotoUrl = runCatching {
                    db.collection("users").document(resolvedOwnerId).get().await().getString("photoUrl").orEmpty().trim()
                }.getOrDefault("")

                val finalShopId = db.runTransaction { tx ->
                    val shopSnap = tx.get(shopRef)
                    if (!shopSnap.exists()) {
                        throw IllegalStateException("Shop registration not found.")
                    }
                    val existingShopId = CustomerAuthValidator.normalizeShopId(shopSnap.getString("shopId").orEmpty())
                    val resolvedShopId = existingShopId.ifBlank { candidateShopId }
                    if (existingShopId.isBlank()) {
                        val collisionSnap = tx.get(db.collection("shopDirectory").document(resolvedShopId))
                        if (collisionSnap.exists() && collisionSnap.getString("shopDocId") != shopDocId) {
                            throw IllegalStateException("Generated Shop ID conflict detected. Please retry approval.")
                        }
                    }

                    val ownerId = shopSnap.getString("ownerId").orEmpty().trim().ifBlank { shopDocId }
                    val shopName = shopSnap.getString("shopName").orEmpty().trim()
                        .takeIf { it.length >= 2 } ?: "Shop"
                    val category = shopSnap.getString("category").orEmpty().trim()
                        .takeIf { it.length >= 2 } ?: "General"
                    val existingLogoUrl = shopSnap.getString("logoUrl").orEmpty().trim()
                        .ifBlank { shopSnap.getString("photoUrl").orEmpty().trim() }

                    val shopUpdates = mutableMapOf<String, Any>(
                        "shopId" to resolvedShopId,
                        "verificationStatus" to "VERIFIED",
                        "shopStatus" to "ACTIVE",
                        "rejectionReason" to FieldValue.delete(),
                        "approvedAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                    if (existingLogoUrl.isNotBlank()) {
                        shopUpdates["logoUrl"] = existingLogoUrl
                    } else if (ownerPhotoUrl.isNotBlank()) {
                        shopUpdates["logoUrl"] = ownerPhotoUrl
                    } else if (!shopSnap.contains("logoUrl")) {
                        shopUpdates["logoUrl"] = ""
                    }

                    tx.update(shopRef, shopUpdates)
                    if (Regex("^ABZ-SHOP-[0-9]+$").matches(resolvedShopId)) {
                        tx.set(
                            db.collection("shopDirectory").document(resolvedShopId),
                            mapOf(
                                "shopId" to resolvedShopId,
                                "shopDocId" to shopDocId,
                                "shopName" to shopName.take(100),
                                "category" to category.take(60),
                                "verificationStatus" to "VERIFIED",
                                "shopStatus" to "ACTIVE",
                                "updatedAt" to FieldValue.serverTimestamp(),
                            ),
                        )
                    }
                    productsSnap.documents.forEach { prodDoc ->
                        tx.update(
                            prodDoc.reference,
                            mapOf(
                                "shopId" to resolvedShopId,
                                "shopVerified" to true,
                                "shopActive" to true,
                                "updatedAt" to FieldValue.serverTimestamp(),
                            ),
                        )
                    }
                    if (ownerId.isNotBlank()) {
                        val notifRef = db.collection("notifications").document()
                        tx.set(
                            notifRef,
                            mapOf(
                                "notificationId" to notifRef.id,
                                "userId" to ownerId,
                                "title" to "Shop Verified!",
                                "message" to "Congratulations! $shopName is now verified. Your Shop ID is $resolvedShopId.".take(500),
                                "read" to false,
                                "type" to "SHOP_VERIFIED",
                                "createdAt" to FieldValue.serverTimestamp(),
                            ),
                        )
                    }
                    resolvedShopId
                }.await()
                Result.success(finalShopId)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IllegalStateException(CustomerAuthValidator.mapFirebaseException(e), e))
        }
    }

    suspend fun rejectShop(shopDocId: String, reason: String): Result<Unit> {
        return try {
            requireUserId()
            val cleanReason = reason.trim().take(300)
            try {
                functions.getHttpsCallable("rejectShop")
                    .call(hashMapOf("shopDocId" to shopDocId, "reason" to cleanReason))
                    .await()
                Result.success(Unit)
            } catch (fnErr: FirebaseFunctionsException) {
                if (fnErr.code != FirebaseFunctionsException.Code.NOT_FOUND) throw fnErr
                val shopRef = db.collection("shops").document(shopDocId)
                val shopSnap = shopRef.get().await()
                if (!shopSnap.exists()) {
                    return Result.failure(IllegalStateException("Shop not found."))
                }
                val ownerId = shopSnap.getString("ownerId").orEmpty()
                val existingShopId = CustomerAuthValidator.normalizeShopId(shopSnap.getString("shopId").orEmpty())
                val shopName = shopSnap.getString("shopName").orEmpty().trim().takeIf { it.length >= 2 } ?: "Shop"
                val category = shopSnap.getString("category").orEmpty().trim().takeIf { it.length >= 2 } ?: "General"
                val currentStatus = shopSnap.getString("shopStatus").orEmpty().ifBlank { "ACTIVE" }
                db.runBatch { batch ->
                    batch.update(
                        shopRef,
                        mapOf(
                            "verificationStatus" to "REJECTED",
                            "rejectionReason" to cleanReason,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                    if (Regex("^ABZ-SHOP-[0-9]+$").matches(existingShopId)) {
                        batch.set(
                            db.collection("shopDirectory").document(existingShopId),
                            mapOf(
                                "shopId" to existingShopId,
                                "shopDocId" to shopDocId,
                                "shopName" to shopName.take(100),
                                "category" to category.take(60),
                                "verificationStatus" to "REJECTED",
                                "shopStatus" to currentStatus,
                                "updatedAt" to FieldValue.serverTimestamp(),
                            ),
                        )
                    }
                    batch.enqueueNotification(
                        userId = ownerId,
                        title = "Shop Registration Rejected",
                        message = "Reason: $cleanReason",
                        type = "SHOP_REJECTED",
                    )
                }.await()
                Result.success(Unit)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IllegalStateException(CustomerAuthValidator.mapFirebaseException(e), e))
        }
    }

    suspend fun setShopStatus(shopDocId: String, shopStatus: String): Result<Unit> {
        return try {
            requireUserId()
            try {
                functions.getHttpsCallable("setShopStatus")
                    .call(hashMapOf("shopDocId" to shopDocId, "shopStatus" to shopStatus))
                    .await()
                Result.success(Unit)
            } catch (fnErr: FirebaseFunctionsException) {
                if (fnErr.code != FirebaseFunctionsException.Code.NOT_FOUND) throw fnErr
                val shopRef = db.collection("shops").document(shopDocId)
                val shopSnap = shopRef.get().await()
                if (!shopSnap.exists()) {
                    return Result.failure(IllegalStateException("Shop not found."))
                }
                val isActive = shopStatus == "ACTIVE"
                val ownerId = shopSnap.getString("ownerId").orEmpty()
                val existingShopId = CustomerAuthValidator.normalizeShopId(shopSnap.getString("shopId").orEmpty())
                val shopName = shopSnap.getString("shopName").orEmpty().trim().takeIf { it.length >= 2 } ?: "Shop"
                val category = shopSnap.getString("category").orEmpty().trim().takeIf { it.length >= 2 } ?: "General"
                val verificationStatus = shopSnap.getString("verificationStatus").orEmpty().ifBlank { "PENDING_APPROVAL" }
                val productsSnap = db.collection("products").whereEqualTo("shopDocId", shopDocId).get().await()
                db.runBatch { batch ->
                    batch.update(
                        shopRef,
                        mapOf(
                            "shopStatus" to shopStatus,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                    if (Regex("^ABZ-SHOP-[0-9]+$").matches(existingShopId)) {
                        batch.set(
                            db.collection("shopDirectory").document(existingShopId),
                            mapOf(
                                "shopId" to existingShopId,
                                "shopDocId" to shopDocId,
                                "shopName" to shopName.take(100),
                                "category" to category.take(60),
                                "verificationStatus" to verificationStatus,
                                "shopStatus" to shopStatus,
                                "updatedAt" to FieldValue.serverTimestamp(),
                            ),
                        )
                    }
                    productsSnap.documents.forEach { prodDoc ->
                        batch.update(
                            prodDoc.reference,
                            mapOf(
                                "shopActive" to isActive,
                                "updatedAt" to FieldValue.serverTimestamp(),
                            ),
                        )
                    }
                    batch.enqueueNotification(
                        userId = ownerId,
                        title = if (isActive) "Shop Reactivated" else "Shop Suspended",
                        message = if (isActive) {
                            "Your shop has been reactivated by Admin."
                        } else {
                            "Your shop has been suspended. Your products are currently unavailable to customers."
                        },
                        type = "SHOP_STATUS",
                    )
                }.await()
                Result.success(Unit)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IllegalStateException(CustomerAuthValidator.mapFirebaseException(e), e))
        }
    }

    suspend fun setAccountStatus(targetUid: String, accountStatus: String): Result<Unit> {
        return try {
            requireUserId()
            try {
                functions.getHttpsCallable("setAccountStatus")
                    .call(hashMapOf("targetUid" to targetUid, "accountStatus" to accountStatus))
                    .await()
                Result.success(Unit)
            } catch (fnErr: FirebaseFunctionsException) {
                if (fnErr.code != FirebaseFunctionsException.Code.NOT_FOUND) throw fnErr
                val userRef = db.collection("users").document(targetUid)
                val userSnap = userRef.get().await()
                if (!userSnap.exists()) {
                    return Result.failure(IllegalStateException("User not found."))
                }
                val partnerRef = db.collection("deliveryPartners").document(targetUid)
                val partnerExists = runCatching { partnerRef.get().await().exists() }.getOrDefault(false)
                val isActive = accountStatus == "ACTIVE"
                db.runBatch { batch ->
                    batch.update(
                        userRef,
                        mapOf(
                            "accountStatus" to accountStatus,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                    if (partnerExists) {
                        batch.update(
                            partnerRef,
                            mapOf(
                                "accountStatus" to accountStatus,
                                "updatedAt" to FieldValue.serverTimestamp(),
                            ),
                        )
                    }
                    batch.enqueueNotification(
                        userId = targetUid,
                        title = if (isActive) "Account Reactivated" else "Account Suspended",
                        message = if (isActive) {
                            "Your account has been reactivated by Admin."
                        } else {
                            "Your account has been suspended by Admin."
                        },
                        type = "ACCOUNT_STATUS",
                    )
                }.await()
                Result.success(Unit)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IllegalStateException(CustomerAuthValidator.mapFirebaseException(e), e))
        }
    }

    private suspend fun findMatchingShopByShopId(normalizedShopId: String): DocumentSnapshot? {
        if (normalizedShopId.isBlank()) return null
        val exact = runCatching {
            db.collection("shops")
                .whereEqualTo("shopId", normalizedShopId)
                .limit(5)
                .get()
                .await()
                .documents
        }.getOrDefault(emptyList())
        if (exact.isNotEmpty()) {
            return exact.firstOrNull {
                it.getString("verificationStatus") == "VERIFIED" &&
                    it.getString("shopStatus") == "ACTIVE"
            } ?: exact.first()
        }
        val allShops = runCatching {
            db.collection("shops").get().await().documents
        }.getOrDefault(emptyList())
        val matched = allShops.filter {
            CustomerAuthValidator.normalizeShopId(it.getString("shopId").orEmpty()) == normalizedShopId
        }
        return matched.firstOrNull {
            it.getString("verificationStatus") == "VERIFIED" &&
                it.getString("shopStatus") == "ACTIVE"
        } ?: matched.firstOrNull()
    }

    suspend fun approveDeliveryPartner(partnerId: String): Result<Unit> {
        return try {
            requireUserId()
            try {
                functions.getHttpsCallable("approveDeliveryPartner")
                    .call(hashMapOf("partnerId" to partnerId))
                    .await()
                Result.success(Unit)
            } catch (fnErr: FirebaseFunctionsException) {
                if (fnErr.code != FirebaseFunctionsException.Code.NOT_FOUND &&
                    fnErr.code != FirebaseFunctionsException.Code.UNIMPLEMENTED) throw fnErr
                val partnerRef = db.collection("deliveryPartners").document(partnerId)
                val partnerSnap = partnerRef.get().await()
                if (!partnerSnap.exists()) {
                    return Result.failure(IllegalStateException("Delivery partner registration not found."))
                }
                val currentShopId = CustomerAuthValidator.normalizeShopId(
                    partnerSnap.getString("linkedShopId").orEmpty()
                )
                val matchedShop = findMatchingShopByShopId(currentShopId)
                val isVerifiedActiveShop = matchedShop != null &&
                    matchedShop.getString("verificationStatus") == "VERIFIED" &&
                    matchedShop.getString("shopStatus") == "ACTIVE"
                val updates = mutableMapOf<String, Any>(
                    "verificationStatus" to "VERIFIED",
                    "accountStatus" to "ACTIVE",
                    "rejectionReason" to FieldValue.delete(),
                    "approvedAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                if (currentShopId.isNotBlank()) {
                    updates["linkedShopId"] = currentShopId
                }
                if (isVerifiedActiveShop && matchedShop != null) {
                    updates["linkedShopDocId"] = matchedShop.id
                    updates["linkedShopName"] = matchedShop.getString("shopName").orEmpty().trim()
                    updates["shopOwnerId"] = matchedShop.getString("ownerId").orEmpty().trim().ifBlank { matchedShop.id }
                }
                db.runBatch { batch ->
                    batch.update(partnerRef, updates)
                    batch.enqueueNotification(
                        userId = partnerId,
                        title = "Delivery Account Approved",
                        message = "Congratulations! Your delivery partner account has been approved by Admin. You can now receive deliveries.",
                        type = "DELIVERY_VERIFIED",
                    )
                }.await()
                Result.success(Unit)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IllegalStateException(CustomerAuthValidator.mapFirebaseException(e), e))
        }
    }

    suspend fun updateDeliveryPartnerShopId(partnerId: String, shopId: String): Result<String> {
        return try {
            requireUserId()
            val cleanPartnerId = partnerId.trim()
            if (cleanPartnerId.isEmpty()) {
                return Result.failure(IllegalArgumentException("Invalid delivery partner ID."))
            }
            val shopErr = CustomerAuthValidator.validateShopOwnerUniqueId(shopId)
            if (shopErr != null) {
                return Result.failure(IllegalArgumentException(shopErr))
            }
            val normalizedShopId = CustomerAuthValidator.normalizeShopId(shopId)
            try {
                val res = functions.getHttpsCallable("updateDeliveryPartnerShopId")
                    .call(hashMapOf("partnerId" to cleanPartnerId, "shopId" to normalizedShopId))
                    .await()
                val data = res.getData() as? Map<*, *>
                val savedId = CustomerAuthValidator.normalizeShopId(
                    (data?.get("linkedShopId") as? String).orEmpty()
                ).ifBlank { normalizedShopId }
                return Result.success(savedId)
            } catch (fnErr: FirebaseFunctionsException) {
                if (fnErr.code != FirebaseFunctionsException.Code.NOT_FOUND &&
                    fnErr.code != FirebaseFunctionsException.Code.UNIMPLEMENTED) throw fnErr
            }

            val partnerRef = db.collection("deliveryPartners").document(cleanPartnerId)
            val partnerSnap = partnerRef.get().await()
            if (!partnerSnap.exists()) {
                return Result.failure(IllegalStateException("Delivery partner not found."))
            }
            val matchedShop = findMatchingShopByShopId(normalizedShopId)
            val isVerifiedActiveShop = matchedShop != null &&
                matchedShop.getString("verificationStatus") == "VERIFIED" &&
                matchedShop.getString("shopStatus") == "ACTIVE"

            val updates = mapOf(
                "linkedShopId" to normalizedShopId,
                "linkedShopDocId" to if (isVerifiedActiveShop && matchedShop != null) matchedShop.id else "",
                "linkedShopName" to if (isVerifiedActiveShop && matchedShop != null) matchedShop.getString("shopName").orEmpty().trim() else "",
                "shopOwnerId" to if (isVerifiedActiveShop && matchedShop != null) {
                    matchedShop.getString("ownerId").orEmpty().trim().ifBlank { matchedShop.id }
                } else "",
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            db.runBatch { batch ->
                batch.update(partnerRef, updates)
                batch.enqueueNotification(
                    userId = cleanPartnerId,
                    title = "Assigned Shop ID Updated",
                    message = "Admin updated your assigned Shop ID to $normalizedShopId.",
                    type = "PARTNER_SHOP_UPDATED",
                )
            }.await()
            Result.success(normalizedShopId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IllegalStateException(CustomerAuthValidator.mapFirebaseException(e), e))
        }
    }

    suspend fun assignOrderToDeliveryPartner(
        orderId: String,
        partnerId: String,
    ): Result<Unit> {
        return try {
            requireUserId()
            val cleanOrderId = orderId.trim()
            val cleanPartnerId = partnerId.trim()
            if (cleanOrderId.isEmpty()) {
                return Result.failure(IllegalArgumentException("Invalid order ID."))
            }
            if (cleanPartnerId.isEmpty()) {
                return Result.failure(IllegalArgumentException("Please select a delivery partner."))
            }

            val orderRef = db.collection("orders").document(cleanOrderId)
            val orderSnap = orderRef.get().await()
            if (!orderSnap.exists()) {
                return Result.failure(IllegalStateException("Order not found."))
            }
            val currentStatus = orderSnap.getString("orderStatus").orEmpty().ifBlank { "PLACED" }
            if (currentStatus == "DELIVERED" || currentStatus == "CANCELLED") {
                return Result.failure(
                    IllegalStateException("Completed or cancelled orders cannot be assigned.")
                )
            }

            val partnerSnap = db.collection("deliveryPartners").document(cleanPartnerId).get().await()
            if (!partnerSnap.exists()) {
                return Result.failure(IllegalStateException("Selected delivery partner was not found."))
            }
            val partnerVerification = partnerSnap.getString("verificationStatus").orEmpty()
            val partnerAccount = partnerSnap.getString("accountStatus").orEmpty()
            if (partnerVerification != "VERIFIED" || partnerAccount != "ACTIVE") {
                return Result.failure(
                    IllegalStateException("Only Admin-approved, active delivery partners can be assigned to orders.")
                )
            }

            val orderShopId = CustomerAuthValidator.normalizeShopId(orderSnap.getString("shopId").orEmpty())
            val partnerShopId = CustomerAuthValidator.normalizeShopId(partnerSnap.getString("linkedShopId").orEmpty())
            if (orderShopId.isBlank() || partnerShopId != orderShopId) {
                return Result.failure(
                    IllegalStateException(
                        "Delivery partner is associated with ${partnerShopId.ifBlank { "no shop" }} and cannot be assigned to ${orderShopId.ifBlank { "this order" }}."
                    )
                )
            }

            val nextStatus = if (currentStatus == "PLACED") "CONFIRMED" else currentStatus
            orderRef
                .update(
                    mapOf(
                        "deliveryPartnerId" to cleanPartnerId,
                        "orderStatus" to nextStatus,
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

    suspend fun rejectDeliveryPartner(partnerId: String, reason: String): Result<Unit> {
        return try {
            requireUserId()
            val cleanReason = reason.trim().take(300)
            try {
                functions.getHttpsCallable("rejectDeliveryPartner")
                    .call(hashMapOf("partnerId" to partnerId, "reason" to cleanReason))
                    .await()
                Result.success(Unit)
            } catch (fnErr: FirebaseFunctionsException) {
                if (fnErr.code != FirebaseFunctionsException.Code.NOT_FOUND) throw fnErr
                val partnerRef = db.collection("deliveryPartners").document(partnerId)
                val partnerSnap = partnerRef.get().await()
                if (!partnerSnap.exists()) {
                    return Result.failure(IllegalStateException("Delivery partner not found."))
                }
                db.runBatch { batch ->
                    batch.update(
                        partnerRef,
                        mapOf(
                            "verificationStatus" to "REJECTED",
                            "rejectionReason" to cleanReason,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                    batch.enqueueNotification(
                        userId = partnerId,
                        title = "Delivery Registration Rejected",
                        message = "Reason: $cleanReason",
                        type = "DELIVERY_REJECTED",
                    )
                }.await()
                Result.success(Unit)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IllegalStateException(CustomerAuthValidator.mapFirebaseException(e), e))
        }
    }

    suspend fun setProductStatus(productId: String, productStatus: String): Result<Unit> {
        return try {
            requireUserId()
            db.collection("products").document(productId)
                .update(
                    mapOf(
                        "productStatus" to productStatus,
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

    suspend fun addCategory(categoryName: String): Result<Unit> {
        return try {
            requireUserId()
            val clean = categoryName.trim()
            if (clean.length < 2 || clean.length > 60) {
                return Result.failure(IllegalArgumentException("Category name must be 2 to 60 characters."))
            }
            val ref = db.collection("categories").document()
            ref.set(
                mapOf(
                    "categoryId" to ref.id,
                    "categoryName" to clean,
                    "categoryStatus" to "ACTIVE",
                    "createdAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "categories")
            Result.failure(e)
        }
    }

    suspend fun toggleCategoryStatus(categoryId: String, newStatus: String): Result<Unit> {
        return try {
            requireUserId()
            val cleanId = categoryId.trim()
            if (cleanId.isEmpty()) {
                return Result.failure(IllegalArgumentException("Invalid category ID."))
            }
            db.collection("categories").document(cleanId)
                .update("categoryStatus", newStatus)
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "categories/$categoryId")
            Result.failure(e)
        }
    }

    suspend fun updateCategory(categoryId: String, categoryName: String): Result<Unit> {
        return try {
            requireUserId()
            val cleanId = categoryId.trim()
            val cleanName = categoryName.trim()
            if (cleanId.isEmpty()) {
                return Result.failure(IllegalArgumentException("Invalid category ID."))
            }
            if (cleanName.length < 2 || cleanName.length > 60) {
                return Result.failure(IllegalArgumentException("Category name must be 2 to 60 characters."))
            }
            db.collection("categories").document(cleanId)
                .update("categoryName", cleanName)
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "categories/$categoryId")
            Result.failure(e)
        }
    }

    suspend fun syncVerifiedShopsDirectory(shops: List<Shop>) {
        if (auth.currentUser == null || shops.isEmpty()) return
        val shopIdRegex = Regex("^ABZ-SHOP-[0-9]+$")
        val batchOps = mutableListOf<Pair<String, Map<String, Any>>>()
        for (shop in shops) {
            val normalizedId = CustomerAuthValidator.normalizeShopId(shop.shopId)
            if (!shopIdRegex.matches(normalizedId)) continue
            val docId = shop.shopDocId.trim().ifBlank { shop.ownerId.trim() }
            if (docId.isBlank()) continue
            val safeName = shop.shopName.trim().takeIf { it.length >= 2 }?.take(100) ?: "Shop"
            val safeCategory = shop.category.trim().takeIf { it.length >= 2 }?.take(60) ?: "General"
            val safeVerification = shop.verificationStatus.trim().ifBlank { "PENDING_APPROVAL" }
            val safeStatus = shop.shopStatus.trim().ifBlank { "ACTIVE" }

            val existingDir = runCatching {
                db.collection("shopDirectory").document(normalizedId).get().await()
            }.getOrNull()

            val needsSync = existingDir == null || !existingDir.exists() ||
                existingDir.getString("shopDocId") != docId ||
                existingDir.getString("shopName") != safeName ||
                existingDir.getString("category") != safeCategory ||
                existingDir.getString("verificationStatus") != safeVerification ||
                existingDir.getString("shopStatus") != safeStatus

            if (needsSync) {
                batchOps.add(
                    normalizedId to mapOf(
                        "shopId" to normalizedId,
                        "shopDocId" to docId,
                        "shopName" to safeName,
                        "category" to safeCategory,
                        "verificationStatus" to safeVerification,
                        "shopStatus" to safeStatus,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
            }
        }
        if (batchOps.isEmpty()) return
        batchOps.chunked(400).forEach { chunk ->
            val batchRes = runCatching {
                db.runBatch { batch ->
                    chunk.forEach { (id, payload) ->
                        batch.set(db.collection("shopDirectory").document(id), payload)
                    }
                }.await()
            }
            if (batchRes.isFailure) {
                chunk.forEach { (id, payload) ->
                    runCatching {
                        db.collection("shopDirectory").document(id).set(payload).await()
                    }
                }
            }
        }
    }

    suspend fun deleteCategory(categoryId: String): Result<Unit> {
        return try {
            requireUserId()
            val cleanId = categoryId.trim()
            if (cleanId.isEmpty()) {
                return Result.failure(IllegalArgumentException("Invalid category ID."))
            }
            db.collection("categories").document(cleanId)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "categories/$categoryId")
            Result.failure(e)
        }
    }
}
