package com.example

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.data.AuthRepository
import com.example.data.DeliveryRepository
import com.example.data.MarketplaceRepository
import com.example.data.PaymentGateway
import com.example.data.PaymentVerificationOutcome
import com.example.data.RazorpayCheckoutBridge
import com.example.data.RazorpayOrderSession
import com.example.data.RazorpaySdkResult
import com.example.model.CartItem
import com.example.model.Category
import com.example.model.DeliveryPartner
import com.example.model.Order
import com.example.model.PaymentMethod
import com.example.model.PaymentStatus
import com.example.model.Product
import com.example.model.Shop
import com.example.model.UserProfile
import com.example.model.UserRole
import com.example.model.VerificationStatus
import com.example.ui.customer.CustomerDashboardScreen
import com.example.ui.customer.CustomerViewModel
import com.example.ui.delivery.DeliveryDashboardScreen
import com.example.ui.delivery.DeliveryViewModel
import com.example.ui.theme.ArunBazaarTheme
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h640dp")
class CustomerPaymentFlowRobolectricTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var context: Context

    private val customerProfile = UserProfile(
        uid = "cust_pay_1",
        fullName = "Kiran Customer",
        email = "kiran@arunbazaar.in",
        phone = "9876543210",
        address = "22 Naharlagun Market",
        pinCode = "791110",
        role = UserRole.CUSTOMER.name,
    )

    private val verifiedShop = Shop(
        shopId = "ABZ-SHOP-10001",
        ownerId = "owner_1",
        shopName = "Arun Heritage Mart",
        shopAddress = "12 Bazaar Road",
        pinCode = "791111",
        phone = "9876543211",
        category = "Grocery",
        verificationStatus = VerificationStatus.VERIFIED.name,
        shopStatus = "ACTIVE",
        openingTime = "00:00",
        closingTime = "23:59",
        shopDocId = "owner_1",
    )

    private val sampleProduct = Product(
        productId = "prod_pay_1",
        productName = "Bamboo Craft Basket",
        categoryId = "cat_1",
        categoryName = "Crafts",
        price = 500.0,
        discount = 10.0, // discountedPrice = 450.0
        stock = 8L,
        shopId = "ABZ-SHOP-10001",
        shopDocId = "owner_1",
        ownerId = "owner_1",
        shopName = "Arun Heritage Mart",
        shopVerified = true,
        shopActive = true,
        productStatus = "ACTIVE",
        moderationStatus = "APPROVED",
    )

    private class FakePaymentGateway : PaymentGateway {
        var codCalls = 0
        var razorpayCreateCalls = 0
        var razorpayVerifyCalls = 0
        var statusUpdateCalls = 0
        var lastCreatedMethod: PaymentMethod? = null
        var lastIdempotencyKey = ""

        var codDeferred: CompletableDeferred<Result<List<String>>>? = null
        var codResult: Result<List<String>> = Result.success(listOf("ord_cod_1001"))

        var nextSessionId = "rzp_sess_1"
        var nextRazorpayOrderId = "order_rzp_123"
        var razorpayCreateError: Throwable? = null
        var razorpayVerifyResult: Result<PaymentVerificationOutcome> = Result.success(
            PaymentVerificationOutcome(
                verified = true,
                paymentMethod = PaymentMethod.RAZORPAY,
                paymentStatus = PaymentStatus.PAID,
                paymentId = "pay_rzp_confirmed_1",
                orderIds = listOf("ord_rzp_1001"),
                orderAmount = 450.0,
                message = "Payment verified and order confirmed.",
            )
        )

        override suspend fun placeCodOrder(
            customer: UserProfile,
            cartItems: List<CartItem>,
            shopsByDocId: Map<String, Shop>,
            deliveryAddress: String,
            idempotencyKey: String,
        ): Result<List<String>> {
            codCalls += 1
            lastIdempotencyKey = idempotencyKey
            codDeferred?.let { return it.await() }
            return codResult
        }

        override suspend fun createRazorpayOrder(
            cartItems: List<CartItem>,
            deliveryAddress: String,
            idempotencyKey: String,
            paymentMethod: PaymentMethod,
        ): Result<RazorpayOrderSession> {
            razorpayCreateCalls += 1
            lastCreatedMethod = paymentMethod
            lastIdempotencyKey = idempotencyKey
            razorpayCreateError?.let { return Result.failure(it) }
            return Result.success(
                RazorpayOrderSession(
                    sessionId = if (paymentMethod == PaymentMethod.UPI) "upi_sess_1" else nextSessionId,
                    razorpayOrderId = if (paymentMethod == PaymentMethod.UPI) "order_upi_rzp_1" else nextRazorpayOrderId,
                    amountPaise = 45000L,
                    orderAmount = 450.0,
                    currency = "INR",
                    keyId = "rzp_test_key_only_for_test",
                    customerName = "Kiran Customer",
                    customerEmail = "kiran@arunbazaar.in",
                    customerPhone = "9876543210",
                    paymentMethod = paymentMethod,
                )
            )
        }

        override suspend fun verifyRazorpayPayment(
            sessionId: String,
            razorpayOrderId: String,
            razorpayPaymentId: String,
            razorpaySignature: String,
        ): Result<PaymentVerificationOutcome> {
            razorpayVerifyCalls += 1
            return razorpayVerifyResult
        }

        override suspend fun updatePaymentSessionStatus(
            sessionId: String,
            status: PaymentStatus,
            reason: String,
        ): Result<Unit> {
            statusUpdateCalls += 1
            return Result.success(Unit)
        }
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }
        RazorpayCheckoutBridge.checkoutLauncherOverride = null
    }

    @After
    fun tearDown() {
        RazorpayCheckoutBridge.checkoutLauncherOverride = null
    }

    private fun buildViewModel(
        gateway: PaymentGateway,
        orders: MutableStateFlow<List<Order>> = MutableStateFlow(emptyList()),
    ): CustomerViewModel {
        return CustomerViewModel(
            marketplaceRepository = MarketplaceRepository(context),
            authRepository = AuthRepository(context),
            currentUserId = customerProfile.uid,
            activeProductsFlowProvider = { flowOf(listOf(sampleProduct)) },
            verifiedShopsFlowProvider = { flowOf(listOf(verifiedShop)) },
            activeCategoriesFlowProvider = { flowOf(listOf(Category(categoryId = "cat_1", categoryName = "Crafts", categoryStatus = "ACTIVE"))) },
            customerOrdersFlowProvider = { orders },
            notificationsFlowProvider = { flowOf(emptyList()) },
            wishlistFlowProvider = { flowOf(emptyList()) },
            paymentGateway = gateway,
        )
    }

    @Test
    fun cartScreen_displaysAllPaymentMethods_andPlacesCodOrderWithoutDuplicateSubmission() {
        val gateway = FakePaymentGateway()
        val deferred = CompletableDeferred<Result<List<String>>>()
        gateway.codDeferred = deferred
        val vm = buildViewModel(gateway)
        vm.addToCart(sampleProduct)

        composeRule.setContent {
            ArunBazaarTheme {
                CustomerDashboardScreen(profile = customerProfile, viewModel = vm)
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("nav_customer_cart").performClick()
        composeRule.waitForIdle()

        // Place order button and total stay visible even on compact 360x640 viewport
        composeRule.onNodeWithTag("place_order_button").assertIsDisplayed()
        composeRule.onNodeWithTag("checkout_total_amount").assertIsDisplayed()

        composeRule.onNodeWithTag("payment_option_UPI").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("payment_option_RAZORPAY").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("payment_option_COD").performScrollTo().assertIsDisplayed()

        // Switching methods updates selection, then switch back to COD
        composeRule.onNodeWithTag("payment_option_UPI").performClick()
        composeRule.waitForIdle()
        assertEquals(PaymentMethod.UPI, vm.selectedPaymentMethod.value)

        composeRule.onNodeWithTag("payment_option_COD").performClick()
        composeRule.waitForIdle()
        assertEquals(PaymentMethod.COD, vm.selectedPaymentMethod.value)

        // Tap Place Order twice quickly while deferred is pending
        composeRule.onNodeWithTag("place_order_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("payment_processing_screen").assertIsDisplayed()
        vm.startCheckout(customerProfile, "22 Naharlagun Market")
        assertEquals(1, gateway.codCalls)
        assertTrue(gateway.lastIdempotencyKey.isNotBlank())

        // Complete COD order -> PaymentSuccessScreen with PENDING status & cart cleared
        deferred.complete(Result.success(listOf("ord_cod_1001")))
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("payment_success_screen").assertIsDisplayed()
        composeRule.onNodeWithText("PENDING").assertIsDisplayed()
        composeRule.onNodeWithText("Cash on Delivery").assertIsDisplayed()
        assertTrue(vm.cartItems.value.isEmpty())
    }

    @Test
    fun razorpayCheckout_successVerifiesSignatureAndConfirmsOrder_cancellationAllowsMethodSwitch() {
        val gateway = FakePaymentGateway()
        var launchedOrderId = ""
        RazorpayCheckoutBridge.checkoutLauncherOverride = { session ->
            launchedOrderId = session.razorpayOrderId
            Result.success(Unit)
        }
        val vm = buildViewModel(gateway)
        vm.addToCart(sampleProduct)

        composeRule.setContent {
            ArunBazaarTheme {
                CustomerDashboardScreen(profile = customerProfile, viewModel = vm)
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("nav_customer_cart").performClick()
        composeRule.waitForIdle()

        // 1) Select Razorpay and test cancellation -> Failure screen & retry/switch
        composeRule.onNodeWithTag("payment_option_RAZORPAY").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("place_order_button").performClick()
        composeRule.waitForIdle()

        assertEquals(1, gateway.razorpayCreateCalls)
        assertEquals(PaymentMethod.RAZORPAY, gateway.lastCreatedMethod)
        assertEquals("order_rzp_123", launchedOrderId)

        // Simulate user cancelling Razorpay sheet
        RazorpayCheckoutBridge.emitError(
            errorCode = com.razorpay.Checkout.PAYMENT_CANCELED,
            description = "Payment cancelled by user",
            razorpayOrderId = "order_rzp_123",
        )
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("payment_failure_screen").assertIsDisplayed()
        assertFalse("Cart must remain intact after cancelled payment", vm.cartItems.value.isEmpty())

        // Retry with Razorpay and succeed via SDK callback -> backend verification -> PAID
        composeRule.onNodeWithTag("payment_failure_retry_button").performClick()
        composeRule.waitForIdle()

        RazorpayCheckoutBridge.emitSuccess(
            razorpayPaymentId = "pay_rzp_confirmed_1",
            razorpayOrderId = "order_rzp_123",
            razorpaySignature = "sig_valid_hmac",
        )
        composeRule.waitForIdle()

        assertEquals(1, gateway.razorpayVerifyCalls)
        composeRule.onNodeWithTag("payment_success_screen").assertIsDisplayed()
        composeRule.onNodeWithText("PAID").assertIsDisplayed()
        composeRule.onNodeWithText("pay_rzp_confirmed_1").assertIsDisplayed()
        assertTrue(vm.cartItems.value.isEmpty())
    }

    @Test
    fun upiCheckout_usesRazorpayUpiConfig_requiresBackendVerification_andHandlesCancelAndFailureGracefully() {
        val upiOptions = RazorpayCheckoutBridge.buildCheckoutOptions(
            RazorpayOrderSession(
                sessionId = "upi_sess_1",
                razorpayOrderId = "order_upi_rzp_1",
                amountPaise = 45000L,
                orderAmount = 450.0,
                keyId = "rzp_test_key_only_for_test",
                paymentMethod = PaymentMethod.UPI,
            )
        )
        val displayConfig = upiOptions.getJSONObject("config").getJSONObject("display")
        assertFalse(displayConfig.getJSONObject("preferences").getBoolean("show_default_blocks"))
        assertEquals("upi", displayConfig.getJSONObject("blocks").getJSONObject("upi").getJSONArray("instruments").getJSONObject(0).getString("method"))

        val rzpOptions = RazorpayCheckoutBridge.buildCheckoutOptions(
            RazorpayOrderSession(
                sessionId = "rzp_sess_1",
                razorpayOrderId = "order_rzp_123",
                amountPaise = 45000L,
                orderAmount = 450.0,
                keyId = "rzp_test_key_only_for_test",
                paymentMethod = PaymentMethod.RAZORPAY,
            )
        )
        assertFalse(rzpOptions.has("config"))

        val gateway = FakePaymentGateway()
        var launchedMethod: PaymentMethod? = null
        RazorpayCheckoutBridge.checkoutLauncherOverride = { session ->
            launchedMethod = session.paymentMethod
            Result.success(Unit)
        }
        val vm = buildViewModel(gateway)
        vm.addToCart(sampleProduct)

        composeRule.setContent {
            ArunBazaarTheme {
                CustomerDashboardScreen(profile = customerProfile, viewModel = vm)
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("nav_customer_cart").performClick()
        composeRule.waitForIdle()

        // 1) Select UPI and launch checkout -> routes to Razorpay with UPI config
        composeRule.onNodeWithTag("payment_option_UPI").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("place_order_button").performClick()
        composeRule.waitForIdle()

        assertEquals(1, gateway.razorpayCreateCalls)
        assertEquals(PaymentMethod.UPI, gateway.lastCreatedMethod)
        assertEquals(PaymentMethod.UPI, launchedMethod)

        // 2) User cancels UPI app inside Razorpay -> failure screen, zero verification calls, cart intact
        RazorpayCheckoutBridge.emitError(
            errorCode = com.razorpay.Checkout.PAYMENT_CANCELED,
            description = "UPI payment cancelled by customer",
            razorpayOrderId = "order_upi_rzp_1",
        )
        composeRule.waitForIdle()

        assertEquals(0, gateway.razorpayVerifyCalls)
        assertEquals(1, gateway.statusUpdateCalls)
        composeRule.onNodeWithTag("payment_failure_screen").assertIsDisplayed()
        composeRule.onNodeWithText("UPI Payment Cancelled").assertIsDisplayed()
        assertFalse("Cart must NOT be cleared on cancelled UPI", vm.cartItems.value.isEmpty())

        // 3) Retry UPI, SDK returns success, but backend verification rejects -> failure screen, cart intact
        gateway.razorpayVerifyResult = Result.success(
            PaymentVerificationOutcome(
                verified = false,
                paymentMethod = PaymentMethod.UPI,
                paymentStatus = PaymentStatus.FAILED,
                message = "UPI signature could not be verified on server.",
            )
        )
        composeRule.onNodeWithTag("payment_failure_retry_button").performClick()
        composeRule.waitForIdle()

        RazorpayCheckoutBridge.emitSuccess(
            razorpayPaymentId = "pay_upi_unverified_1",
            razorpayOrderId = "order_upi_rzp_1",
            razorpaySignature = "bad_sig",
        )
        composeRule.waitForIdle()

        assertEquals(1, gateway.razorpayVerifyCalls)
        composeRule.onNodeWithTag("payment_failure_screen").assertIsDisplayed()
        assertFalse("Cart must NOT be cleared on unverified UPI", vm.cartItems.value.isEmpty())

        // 4) Retry UPI with server verification succeeding -> Success screen shows UPI Payment + PAID
        gateway.razorpayVerifyResult = Result.success(
            PaymentVerificationOutcome(
                verified = true,
                paymentMethod = PaymentMethod.UPI,
                paymentStatus = PaymentStatus.PAID,
                paymentId = "pay_upi_confirmed_1",
                orderIds = listOf("ord_upi_1001"),
                orderAmount = 450.0,
                message = "UPI payment verified and order confirmed.",
            )
        )
        composeRule.onNodeWithTag("payment_failure_retry_button").performClick()
        composeRule.waitForIdle()

        RazorpayCheckoutBridge.emitSuccess(
            razorpayPaymentId = "pay_upi_confirmed_1",
            razorpayOrderId = "order_upi_rzp_1",
            razorpaySignature = "valid_upi_sig",
        )
        composeRule.waitForIdle()

        assertEquals(2, gateway.razorpayVerifyCalls)
        composeRule.onNodeWithTag("payment_success_screen").assertIsDisplayed()
        composeRule.onNodeWithText("UPI Payment").assertIsDisplayed()
        composeRule.onNodeWithText("PAID").assertIsDisplayed()
        composeRule.onNodeWithText("pay_upi_confirmed_1").assertIsDisplayed()
        assertTrue(vm.cartItems.value.isEmpty())
    }

    @Test
    fun customerOrdersAndDeliveryDashboard_displayAccuratePaymentDetailsAndCodCollectionPrompt() {
        val upiOrder = Order(
            orderId = "ord_upi_view_1",
            customerId = customerProfile.uid,
            customerName = customerProfile.fullName,
            customerPhone = customerProfile.phone,
            shopDocId = "owner_1",
            shopId = "ABZ-SHOP-10001",
            shopName = "Arun Heritage Mart",
            items = listOf(
                mapOf(
                    "productId" to "prod_pay_1",
                    "productName" to "Bamboo Craft Basket",
                    "price" to 450.0,
                    "qty" to 1L,
                )
            ),
            totalAmount = 450.0,
            orderAmount = 450.0,
            paymentMethod = "UPI",
            paymentStatus = "PAID",
            paymentId = "pay_upi_view_777",
            deliveryAddress = "22 Naharlagun Market",
            orderStatus = "PLACED",
        )

        val gateway = FakePaymentGateway()
        val ordersFlow = MutableStateFlow(listOf(upiOrder))
        val vm = buildViewModel(gateway, ordersFlow)

        composeRule.setContent {
            ArunBazaarTheme {
                CustomerDashboardScreen(profile = customerProfile, viewModel = vm)
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("nav_customer_orders").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("UPI Payment").assertIsDisplayed()
        composeRule.onNodeWithText("PAID").assertIsDisplayed()

        // Tap order -> FullScreenOrderDetailScreen shows UPI Payment + Payment ID
        composeRule.onNodeWithTag("customer_order_card_ord_upi_view_1").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("order_detail_screen").assertIsDisplayed()
        composeRule.onNodeWithText("UPI Payment").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("pay_upi_view_777").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun deliveryDashboard_showsCashCollectionPromptForUnpaidCodOrder() {
        val codOrder = Order(
            orderId = "ord_cod_del_99",
            customerId = customerProfile.uid,
            customerName = customerProfile.fullName,
            customerPhone = customerProfile.phone,
            shopDocId = "owner_1",
            shopId = "ABZ-SHOP-10001",
            shopName = "Arun Heritage Mart",
            deliveryPartnerId = "dp_1",
            items = listOf(
                mapOf(
                    "productId" to "prod_pay_1",
                    "productName" to "Bamboo Craft Basket",
                    "price" to 450.0,
                    "qty" to 1L,
                )
            ),
            totalAmount = 450.0,
            orderAmount = 450.0,
            paymentMethod = "COD",
            paymentStatus = "PENDING",
            deliveryAddress = "22 Naharlagun Market",
            orderStatus = "OUT_FOR_DELIVERY",
        )
        val partner = DeliveryPartner(
            partnerId = "dp_1",
            fullName = "Raju Rider",
            phone = "9876500000",
            linkedShopId = "ABZ-SHOP-10001",
            verificationStatus = "VERIFIED",
            accountStatus = "ACTIVE",
        )
        val dpProfile = UserProfile(
            uid = "dp_1",
            fullName = "Raju Rider",
            role = UserRole.DELIVERY_PARTNER.name,
        )
        val deliveryVm = DeliveryViewModel(
            deliveryRepository = DeliveryRepository(context),
            marketplaceRepository = MarketplaceRepository(context),
            authRepository = AuthRepository(context),
            partnerId = "dp_1",
            partnerFlowProvider = { flowOf(partner) },
            assignedOrdersFlowProvider = { flowOf(listOf(codOrder)) },
            notificationsFlowProvider = { flowOf(emptyList()) },
        )

        composeRule.setContent {
            ArunBazaarTheme {
                DeliveryDashboardScreen(
                    profile = dpProfile,
                    viewModel = deliveryVm,
                    onSignOut = {},
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("delivery_collect_cash_ord_cod_del_99", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Collected & Delivered").performScrollTo().assertIsDisplayed()
    }
}
