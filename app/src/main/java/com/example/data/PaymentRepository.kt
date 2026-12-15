package com.example.data

import android.content.Context
import com.example.model.CartItem
import com.example.model.PaymentMethod
import com.example.model.PaymentStatus
import com.example.model.Shop
import com.example.model.UserProfile
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.functions.FirebaseFunctionsException
import com.google.firebase.functions.functions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

data class RazorpayOrderSession(
    val sessionId: String,
    val razorpayOrderId: String,
    val amountPaise: Long,
    val orderAmount: Double,
    val currency: String = "INR",
    val keyId: String = "",
    val customerName: String = "",
    val customerEmail: String = "",
    val customerPhone: String = "",
    val paymentMethod: PaymentMethod = PaymentMethod.RAZORPAY,
    val alreadyPaid: Boolean = false,
    val orderIds: List<String> = emptyList(),
)

data class PaymentVerificationOutcome(
    val verified: Boolean,
    val alreadyConfirmed: Boolean = false,
    val paymentMethod: PaymentMethod = PaymentMethod.RAZORPAY,
    val paymentStatus: PaymentStatus,
    val paymentId: String = "",
    val orderIds: List<String> = emptyList(),
    val orderAmount: Double = 0.0,
    val message: String = "",
)

interface PaymentGateway {
    suspend fun placeCodOrder(
        customer: UserProfile,
        cartItems: List<CartItem>,
        shopsByDocId: Map<String, Shop>,
        deliveryAddress: String,
        idempotencyKey: String,
    ): Result<List<String>>

    suspend fun createRazorpayOrder(
        cartItems: List<CartItem>,
        deliveryAddress: String,
        idempotencyKey: String,
        paymentMethod: PaymentMethod = PaymentMethod.RAZORPAY,
    ): Result<RazorpayOrderSession>

    suspend fun verifyRazorpayPayment(
        sessionId: String,
        razorpayOrderId: String,
        razorpayPaymentId: String,
        razorpaySignature: String,
    ): Result<PaymentVerificationOutcome>

    suspend fun updatePaymentSessionStatus(
        sessionId: String,
        status: PaymentStatus,
        reason: String = "",
    ): Result<Unit>
}

class PaymentRepository(
    private val marketplaceRepository: MarketplaceRepository,
    private val auth: FirebaseAuth = Firebase.auth,
    private val functions: FirebaseFunctions = Firebase.functions("asia-south1"),
) : PaymentGateway {

    constructor(context: Context, marketplaceRepository: MarketplaceRepository = MarketplaceRepository(context)) : this(
        marketplaceRepository = marketplaceRepository,
        auth = Firebase.auth,
        functions = Firebase.functions("asia-south1"),
    )

    private fun requireUserId(): String =
        auth.currentUser?.uid ?: throw IllegalStateException("Customer must be signed in to complete payment.")

    private fun buildCartPayload(cartItems: List<CartItem>): List<Map<String, Any>> =
        cartItems.map { item ->
            mapOf(
                "productId" to item.product.productId,
                "qty" to item.quantity,
            )
        }

    override suspend fun placeCodOrder(
        customer: UserProfile,
        cartItems: List<CartItem>,
        shopsByDocId: Map<String, Shop>,
        deliveryAddress: String,
        idempotencyKey: String,
    ): Result<List<String>> {
        return marketplaceRepository.placeOrdersByShop(
            customer = customer,
            cartItems = cartItems,
            shopsByDocId = shopsByDocId,
            deliveryAddress = deliveryAddress,
            idempotencyKey = idempotencyKey,
        )
    }

    override suspend fun createRazorpayOrder(
        cartItems: List<CartItem>,
        deliveryAddress: String,
        idempotencyKey: String,
        paymentMethod: PaymentMethod,
    ): Result<RazorpayOrderSession> {
        return try {
            requireUserId()
            require(cartItems.isNotEmpty()) { "Your cart is empty." }
            require(deliveryAddress.trim().length >= 5) { "Please enter a complete delivery address." }

            val resolvedRequestMethod = if (paymentMethod == PaymentMethod.UPI) "UPI" else "RAZORPAY"
            val payload = hashMapOf(
                "items" to buildCartPayload(cartItems),
                "deliveryAddress" to deliveryAddress.trim(),
                "idempotencyKey" to idempotencyKey.trim(),
                "paymentMethod" to resolvedRequestMethod,
            )
            val result = functions.getHttpsCallable("createRazorpayOrder").call(payload).await()
            val data = result.getData() as? Map<*, *>
                ?: throw IllegalStateException("Invalid response from Razorpay order service.")

            val orderIds = (data["orderIds"] as? List<*>)
                ?.mapNotNull { it?.toString()?.trim()?.takeIf { id -> id.isNotBlank() } }
                .orEmpty()

            val returnedMethodRaw = (data["paymentMethod"] as? String)?.trim().orEmpty()
            val resolvedMethod = if (returnedMethodRaw.isNotBlank()) {
                PaymentMethod.fromRaw(returnedMethodRaw)
            } else {
                paymentMethod
            }

            Result.success(
                RazorpayOrderSession(
                    sessionId = (data["sessionId"] as? String).orEmpty(),
                    razorpayOrderId = (data["razorpayOrderId"] as? String).orEmpty(),
                    amountPaise = (data["amountPaise"] as? Number)?.toLong() ?: 0L,
                    orderAmount = (data["orderAmount"] as? Number)?.toDouble() ?: 0.0,
                    currency = (data["currency"] as? String).orEmpty().ifBlank { "INR" },
                    keyId = (data["keyId"] as? String).orEmpty(),
                    customerName = (data["customerName"] as? String).orEmpty(),
                    customerEmail = (data["customerEmail"] as? String).orEmpty(),
                    customerPhone = (data["customerPhone"] as? String).orEmpty(),
                    paymentMethod = resolvedMethod,
                    alreadyPaid = data["alreadyPaid"] as? Boolean ?: false,
                    orderIds = orderIds,
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IllegalStateException(mapPaymentException(e), e))
        }
    }

    override suspend fun verifyRazorpayPayment(
        sessionId: String,
        razorpayOrderId: String,
        razorpayPaymentId: String,
        razorpaySignature: String,
    ): Result<PaymentVerificationOutcome> {
        return try {
            requireUserId()
            val payload = hashMapOf(
                "sessionId" to sessionId.trim(),
                "razorpayOrderId" to razorpayOrderId.trim(),
                "razorpayPaymentId" to razorpayPaymentId.trim(),
                "razorpaySignature" to razorpaySignature.trim(),
            )
            val result = functions.getHttpsCallable("verifyRazorpayPayment").call(payload).await()
            val data = result.getData() as? Map<*, *>
                ?: throw IllegalStateException("Invalid response from payment verification service.")
            Result.success(parseVerificationOutcome(data))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IllegalStateException(mapPaymentException(e), e))
        }
    }

    override suspend fun updatePaymentSessionStatus(
        sessionId: String,
        status: PaymentStatus,
        reason: String,
    ): Result<Unit> {
        if (sessionId.isBlank()) return Result.success(Unit)
        return try {
            requireUserId()
            functions.getHttpsCallable("updatePaymentSessionStatus")
                .call(
                    hashMapOf(
                        "sessionId" to sessionId.trim(),
                        "status" to status.name,
                        "reason" to reason.trim(),
                    )
                )
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IllegalStateException(mapPaymentException(e), e))
        }
    }

    private fun parseVerificationOutcome(data: Map<*, *>): PaymentVerificationOutcome {
        val verified = data["verified"] as? Boolean ?: false
        val alreadyConfirmed = data["alreadyConfirmed"] as? Boolean ?: false
        val methodRaw = (data["paymentMethod"] as? String)?.trim().orEmpty()
        val paymentMethod = if (methodRaw.isNotBlank()) PaymentMethod.fromRaw(methodRaw) else PaymentMethod.RAZORPAY
        val status = PaymentStatus.fromRaw(data["paymentStatus"] as? String)
        val paymentId = (data["paymentId"] as? String).orEmpty()
        val orderAmount = (data["orderAmount"] as? Number)?.toDouble() ?: 0.0
        val message = (data["message"] as? String).orEmpty()
        val orderIds = (data["orderIds"] as? List<*>)
            ?.mapNotNull { it?.toString()?.trim()?.takeIf { id -> id.isNotBlank() } }
            .orEmpty()
        return PaymentVerificationOutcome(
            verified = verified,
            alreadyConfirmed = alreadyConfirmed,
            paymentMethod = paymentMethod,
            paymentStatus = status,
            paymentId = paymentId,
            orderIds = orderIds,
            orderAmount = orderAmount,
            message = message,
        )
    }

    private fun mapPaymentException(error: Exception): String {
        if (error is FirebaseFunctionsException) {
            val detail = error.message?.trim().orEmpty()
            return when (error.code) {
                FirebaseFunctionsException.Code.NOT_FOUND,
                FirebaseFunctionsException.Code.UNIMPLEMENTED ->
                    "Payment verification service is not deployed yet on Firebase project apbazaar-9c3e3 (asia-south1)."
                FirebaseFunctionsException.Code.UNAVAILABLE ->
                    detail.ifBlank { "Payment service is temporarily unavailable. Please check your connection and try again." }
                FirebaseFunctionsException.Code.FAILED_PRECONDITION,
                FirebaseFunctionsException.Code.INVALID_ARGUMENT,
                FirebaseFunctionsException.Code.PERMISSION_DENIED ->
                    detail.ifBlank { "Payment could not be verified. Please try again or choose another payment method." }
                else -> detail.ifBlank { "Payment processing failed. Please try again." }
            }
        }
        return error.localizedMessage ?: "Payment processing failed. Please try again."
    }
}
