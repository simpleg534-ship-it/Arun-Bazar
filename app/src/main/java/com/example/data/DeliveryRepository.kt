package com.example.data

import android.content.Context
import com.example.R
import com.example.core.OperationType
import com.example.core.handleFirestoreError
import com.example.core.unwrapFirestoreStreamError
import com.example.model.DeliveryPartner
import com.example.model.Order
import com.example.model.OrderStatus
import com.example.model.PaymentMethod
import com.example.model.PaymentStatus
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

class DeliveryRepository(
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

    fun observePartnerProfile(partnerId: String): Flow<DeliveryPartner?> =
        db.collection("deliveryPartners").document(partnerId)
            .snapshots()
            .map { snap ->
                if (!snap.exists()) null
                else snap.toObject(
                    DeliveryPartner::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
            }
            .catch { error ->
                val root = unwrapFirestoreStreamError(error)
                if (auth.currentUser?.uid == partnerId) {
                    handleFirestoreError(root, OperationType.GET, "deliveryPartners/$partnerId")
                }
                throw root
            }

    fun observeAssignedOrders(
        partnerId: String,
        linkedShopId: String = "",
    ): Flow<List<Order>> =
        db.collection("orders")
            .whereEqualTo("deliveryPartnerId", partnerId)
            .snapshots()
            .map { snap ->
                val normalizedPartnerShopId = CustomerAuthValidator.normalizeShopId(linkedShopId)
                snap.toObjects(
                    Order::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
                    .filter { order ->
                        normalizedPartnerShopId.isEmpty() ||
                            CustomerAuthValidator.normalizeShopId(order.shopId) == normalizedPartnerShopId
                    }
                    .sortedByDescending { it.createdAt?.seconds ?: 0L }
            }
            .catch { error ->
                val root = unwrapFirestoreStreamError(error)
                if (auth.currentUser?.uid == partnerId) {
                    handleFirestoreError(root, OperationType.LIST, "orders")
                }
                throw root
            }

    suspend fun registerDeliveryPartner(
        fullName: String,
        phone: String,
        email: String,
        address: String,
        vehicleType: String,
        vehicleNumber: String = "",
        shopId: String,
    ): Result<String> {
        return try {
            val uid = requireUserId()
            val shopErr = CustomerAuthValidator.validateShopOwnerUniqueId(shopId)
            if (shopErr != null) {
                return Result.failure(IllegalArgumentException(shopErr))
            }
            val normalizedShopId = CustomerAuthValidator.normalizeShopId(shopId)
            val cleanName = fullName.trim()
            val cleanPhone = phone.trim()
            val cleanEmail = email.trim().ifBlank { auth.currentUser?.email.orEmpty() }
            val cleanAddress = address.trim()
            val cleanVehicleType = vehicleType.trim()
            val cleanVehicleNumber = vehicleNumber.trim().uppercase()

            val payload = hashMapOf(
                "fullName" to cleanName,
                "phone" to cleanPhone,
                "email" to cleanEmail,
                "address" to cleanAddress,
                "vehicleType" to cleanVehicleType,
                "vehicleNumber" to cleanVehicleNumber,
                "shopId" to normalizedShopId,
            )

            try {
                val fnRes = functions.getHttpsCallable("registerDeliveryPartner").call(payload).await()
                val data = fnRes.getData() as? Map<*, *>
                val savedShopId = CustomerAuthValidator.normalizeShopId(
                    (data?.get("linkedShopId") as? String).orEmpty()
                ).ifBlank { normalizedShopId }
                return Result.success(savedShopId)
            } catch (fnErr: FirebaseFunctionsException) {
                val shouldFallback = fnErr.code == FirebaseFunctionsException.Code.NOT_FOUND ||
                    fnErr.code == FirebaseFunctionsException.Code.UNIMPLEMENTED
                if (!shouldFallback) {
                    throw fnErr
                }
            }

            // Save the entered Shop ID directly without querying shops or verifying live
            val userPayload = mapOf(
                "uid" to uid,
                "fullName" to cleanName,
                "email" to cleanEmail,
                "phone" to cleanPhone,
                "role" to UserRole.DELIVERY_PARTNER.name,
                "accountStatus" to "ACTIVE",
                "address" to cleanAddress,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            val partnerPayload = mapOf(
                "partnerId" to uid,
                "fullName" to cleanName,
                "phone" to cleanPhone,
                "email" to cleanEmail,
                "address" to cleanAddress,
                "linkedShopId" to normalizedShopId,
                "linkedShopDocId" to "",
                "linkedShopName" to "",
                "shopOwnerId" to "",
                "vehicleType" to cleanVehicleType,
                "vehicleNumber" to cleanVehicleNumber,
                "verificationStatus" to VerificationStatus.PENDING_APPROVAL.name,
                "accountStatus" to "ACTIVE",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )

            db.runBatch { batch ->
                batch.set(db.collection("users").document(uid), userPayload)
                batch.set(db.collection("deliveryPartners").document(uid), partnerPayload)
            }.await()

            Result.success(normalizedShopId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val uid = auth.currentUser?.uid
            handleFirestoreError(e, OperationType.WRITE, "deliveryPartners/$uid")
            Result.failure(IllegalStateException(CustomerAuthValidator.mapFirebaseException(e), e))
        }
    }

    suspend fun updateDeliveryOrderStatus(orderId: String, orderStatus: String): Result<Unit> {
        return try {
            requireUserId()
            val orderRef = db.collection("orders").document(orderId)
            val updates = mutableMapOf<String, Any>(
                "orderStatus" to orderStatus,
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            if (orderStatus == OrderStatus.DELIVERED.name) {
                val snap = runCatching { orderRef.get().await() }.getOrNull()
                val method = snap?.getString("paymentMethod").orEmpty().ifBlank { PaymentMethod.COD.name }
                if (method.equals(PaymentMethod.COD.name, ignoreCase = true)) {
                    updates["paymentStatus"] = PaymentStatus.PAID.name
                    updates["paymentTimestamp"] = FieldValue.serverTimestamp()
                }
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
}
