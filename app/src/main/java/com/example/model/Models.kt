package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class UserRole {
    CUSTOMER,
    SHOP_OWNER,
    DELIVERY_PARTNER,
    ADMIN;

    companion object {
        fun fromRaw(raw: String?): UserRole =
            entries.firstOrNull { it.name == raw } ?: CUSTOMER
    }
}

enum class VerificationStatus {
    PENDING_APPROVAL,
    VERIFIED,
    REJECTED;

    companion object {
        fun fromRaw(raw: String?): VerificationStatus =
            entries.firstOrNull { it.name == raw } ?: PENDING_APPROVAL
    }
}

enum class OrderStatus(val label: String) {
    PLACED("Placed"),
    CONFIRMED("Confirmed"),
    PACKED("Packed"),
    OUT_FOR_DELIVERY("Out for Delivery"),
    DELIVERED("Delivered"),
    CANCELLED("Cancelled");

    companion object {
        fun fromRaw(raw: String?): OrderStatus =
            entries.firstOrNull { it.name == raw } ?: PLACED
    }
}

enum class PaymentMethod(val label: String, val subtitle: String) {
    UPI("UPI Payment", "Pay via Google Pay, PhonePe, Paytm, or BHIM"),
    RAZORPAY("Razorpay", "UPI, Debit/Credit Cards, Net Banking & Wallets"),
    COD("Cash on Delivery", "Pay in cash when your order is delivered");

    companion object {
        fun fromRaw(raw: String?): PaymentMethod =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: COD
    }
}

enum class PaymentStatus(val label: String) {
    PENDING("Pending"),
    PROCESSING("Processing"),
    PAID("Paid"),
    FAILED("Failed"),
    CANCELLED("Cancelled");

    companion object {
        fun fromRaw(raw: String?): PaymentStatus =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: PENDING
    }
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    val uid: String = "",
    val fullName: String = "",
    val email: String = "",
    val phone: String = "",
    val role: String = UserRole.CUSTOMER.name,
    val accountStatus: String = "ACTIVE",
    val address: String = "",
    val pinCode: String = "",
    val photoUrl: String = "",
    val fcmToken: String = "",
    val fcmTokens: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class Shop(
    val shopDocId: String = "",
    val shopId: String = "",
    val ownerId: String = "",
    val shopName: String = "",
    val shopAddress: String = "",
    val pinCode: String = "",
    val phone: String = "",
    val category: String = "",
    val description: String = "",
    val verificationStatus: String = VerificationStatus.PENDING_APPROVAL.name,
    val rejectionReason: String = "",
    val shopStatus: String = "ACTIVE",
    val manuallyClosed: Boolean = false,
    val openingTime: String = "09:00 AM",
    val closingTime: String = "09:00 PM",
    val workingDays: List<String> = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat"),
    val weeklyHoliday: String = "Sunday",
    val logoUrl: String = "",
    val photoUrl: String = "",
    val approvedAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val resolvedLogoUrl: String
        get() = logoUrl.trim().ifBlank { photoUrl.trim() }
}

@Keep
@IgnoreExtraProperties
data class Product(
    val productId: String = "",
    val shopDocId: String = "",
    val shopId: String = "",
    val shopName: String = "",
    val shopVerified: Boolean = false,
    val shopActive: Boolean = false,
    val ownerId: String = "",
    val productName: String = "",
    val description: String = "",
    val category: String = "",
    val categoryId: String = "",
    val categoryName: String = "",
    val price: Double = 0.0,
    val discount: Double = 0.0,
    val stock: Long = 0L,
    val imageUrls: List<String> = emptyList(),
    val imagePublicIds: List<String> = emptyList(),
    val moderationStatus: String = "PENDING",
    val productStatus: String = "ACTIVE",
    val brandName: String = "",
    val rating: Double = 0.0,
    val reviewCount: Int = 0,
    val offers: List<String> = emptyList(),
    val cashbackInfo: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val discountedPrice: Double
        get() = if (discount > 0.0) price * (1.0 - (discount / 100.0)) else price

    val resolvedCategoryName: String
        get() = categoryName.trim().ifBlank { category.trim() }

    val resolvedImagePublicIds: List<String>
        get() = imagePublicIds
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .ifEmpty {
                imageUrls.mapNotNull { url ->
                    com.example.data.CloudinaryService.extractPublicIdFromUrl(url).takeIf { it.isNotBlank() }
                }
            }
}

@Keep
@IgnoreExtraProperties
data class DeliveryPartner(
    val partnerId: String = "",
    val fullName: String = "",
    val phone: String = "",
    val email: String = "",
    val address: String = "",
    val linkedShopId: String = "",
    val linkedShopDocId: String = "",
    val linkedShopName: String = "",
    val shopOwnerId: String = "",
    val vehicleType: String = "",
    val vehicleNumber: String = "",
    val verificationStatus: String = VerificationStatus.PENDING_APPROVAL.name,
    val rejectionReason: String = "",
    val accountStatus: String = "ACTIVE",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class OrderItem(
    val productId: String = "",
    val productName: String = "",
    val price: Double = 0.0,
    val qty: Long = 1L,
    val imageUrl: String = "",
)

@Keep
@IgnoreExtraProperties
data class Order(
    val orderId: String = "",
    val customerId: String = "",
    val customerName: String = "",
    val customerPhone: String = "",
    val shopDocId: String = "",
    val shopId: String = "",
    val shopOwnerId: String = "",
    val shopName: String = "",
    val deliveryPartnerId: String = "",
    val items: List<Map<String, Any>> = emptyList(),
    val totalAmount: Double = 0.0,
    val orderAmount: Double = 0.0,
    val paymentMethod: String = PaymentMethod.COD.name,
    val paymentStatus: String = PaymentStatus.PENDING.name,
    val paymentId: String = "",
    val razorpayOrderId: String = "",
    val idempotencyKey: String = "",
    val deliveryAddress: String = "",
    val orderStatus: String = OrderStatus.PLACED.name,
    val paymentTimestamp: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val resolvedOrderAmount: Double
        get() = if (orderAmount > 0.0) orderAmount else totalAmount
}

@Keep
@IgnoreExtraProperties
data class AppNotification(
    val notificationId: String = "",
    val userId: String = "",
    val title: String = "",
    val message: String = "",
    val read: Boolean = false,
    val type: String = "SYSTEM",
    val orderId: String = "",
    val shopId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class Category(
    val categoryId: String = "",
    val categoryName: String = "",
    val categoryStatus: String = "ACTIVE",
    @ServerTimestamp val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class WishlistItem(
    val wishlistId: String = "",
    val userId: String = "",
    val productId: String = "",
    val shopId: String = "",
    val productName: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
)

data class CartItem(
    val product: Product,
    val quantity: Int = 1,
)
