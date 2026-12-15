package com.example.data

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import com.example.model.PaymentMethod
import com.razorpay.Checkout
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import org.json.JSONArray
import org.json.JSONObject

sealed interface RazorpaySdkResult {
    data class Success(
        val razorpayPaymentId: String,
        val razorpayOrderId: String,
        val razorpaySignature: String,
    ) : RazorpaySdkResult

    data class Error(
        val errorCode: Int,
        val description: String,
        val razorpayOrderId: String? = null,
        val isCancelled: Boolean = false,
    ) : RazorpaySdkResult
}

object RazorpayCheckoutBridge {
    private val _results = MutableSharedFlow<RazorpaySdkResult>(extraBufferCapacity = 8)
    val results: SharedFlow<RazorpaySdkResult> = _results.asSharedFlow()

    /** Test hook for Robolectric verification without launching native Razorpay WebView. */
    var checkoutLauncherOverride: ((RazorpayOrderSession) -> Result<Unit>)? = null

    fun preloadSafely(@Suppress("UNUSED_PARAMETER") context: Context) {
        // Intentionally skip eager Checkout.preload() at app startup to avoid
        // spawning an idle Chromium WebView renderer process that can crash on low-RAM devices.
        // Checkout.open() initializes the checkout WebView on demand when the user pays.
    }

    internal fun buildCheckoutOptions(session: RazorpayOrderSession): JSONObject = JSONObject().apply {
        put("name", "Arun Bazaar")
        put(
            "description",
            if (session.paymentMethod == PaymentMethod.UPI) {
                "Arun Bazaar UPI Payment"
            } else {
                "Arun Bazaar Order Payment"
            }
        )
        put("currency", session.currency.ifBlank { "INR" })
        put("amount", session.amountPaise)
        put("order_id", session.razorpayOrderId)
        put("theme", JSONObject().apply {
            put("color", "#2874F0")
        })
        put("retry", JSONObject().apply {
            put("enabled", true)
            put("max_count", 2)
        })
        val prefill = JSONObject()
        if (session.customerName.isNotBlank()) prefill.put("name", session.customerName)
        if (session.customerEmail.isNotBlank()) prefill.put("email", session.customerEmail)
        if (session.customerPhone.isNotBlank()) prefill.put("contact", session.customerPhone)
        if (prefill.length() > 0) {
            put("prefill", prefill)
        }
        if (session.paymentMethod == PaymentMethod.UPI) {
            put("config", JSONObject().apply {
                put("display", JSONObject().apply {
                    put("blocks", JSONObject().apply {
                        put("upi", JSONObject().apply {
                            put("name", "Pay using UPI Apps")
                            put("instruments", JSONArray().apply {
                                put(JSONObject().apply {
                                    put("method", "upi")
                                })
                            })
                        })
                    })
                    put("sequence", JSONArray().apply {
                        put("block.upi")
                    })
                    put("preferences", JSONObject().apply {
                        put("show_default_blocks", false)
                    })
                })
            })
        }
    }

    fun launchCheckout(context: Context, session: RazorpayOrderSession): Result<Unit> {
        checkoutLauncherOverride?.let { override ->
            return override(session)
        }

        val activity = context.findActivity()
            ?: return Result.failure(IllegalStateException("Unable to open Razorpay checkout from this screen."))

        return runCatching {
            if (session.keyId.isBlank()) {
                throw IllegalStateException("Razorpay Key ID is missing from server order response.")
            }
            val checkout = Checkout()
            checkout.setKeyID(session.keyId)
            checkout.open(activity, buildCheckoutOptions(session))
        }
    }

    fun emitSuccess(
        razorpayPaymentId: String,
        razorpayOrderId: String,
        razorpaySignature: String,
    ) {
        _results.tryEmit(
            RazorpaySdkResult.Success(
                razorpayPaymentId = razorpayPaymentId,
                razorpayOrderId = razorpayOrderId,
                razorpaySignature = razorpaySignature,
            )
        )
    }

    fun emitError(
        errorCode: Int,
        description: String,
        razorpayOrderId: String? = null,
    ) {
        val cancelled = errorCode == Checkout.PAYMENT_CANCELED ||
            description.contains("cancel", ignoreCase = true)
        _results.tryEmit(
            RazorpaySdkResult.Error(
                errorCode = errorCode,
                description = description,
                razorpayOrderId = razorpayOrderId,
                isCancelled = cancelled,
            )
        )
    }
}

tailrec fun Context?.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
