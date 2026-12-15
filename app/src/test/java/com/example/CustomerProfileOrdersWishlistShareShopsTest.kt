package com.example

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.core.ProductShareUtils
import com.example.data.AuthRepository
import com.example.data.MarketplaceRepository
import com.example.model.Order
import com.example.model.OrderStatus
import com.example.model.Product
import com.example.model.Shop
import com.example.model.UserProfile
import com.example.model.UserRole
import com.example.model.VerificationStatus
import com.example.model.WishlistItem
import com.example.ui.customer.CustomerDashboardScreen
import com.example.ui.customer.CustomerViewModel
import com.example.ui.theme.ArunBazaarTheme
import com.google.firebase.FirebaseApp
import com.google.firebase.Timestamp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h915dp")
class CustomerProfileOrdersWishlistShareShopsTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var context: Context

    private val customerProfile = UserProfile(
        uid = "cust_42",
        fullName = "Ananya Verma",
        email = "ananya@arunbazaar.in",
        phone = "9876543210",
        address = "18 MG Road",
        pinCode = "791111",
        role = UserRole.CUSTOMER.name,
    )

    private val shopWithLogo = Shop(
        shopId = "ABZ-SHOP-10001",
        ownerId = "owner_logo",
        shopName = "Ziro Silk Emporium",
        shopAddress = "10 Old Ziro Market",
        pinCode = "791120",
        phone = "9811122233",
        category = "Fashion",
        openingTime = "00:00",
        closingTime = "23:59",
        workingDays = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"),
        verificationStatus = VerificationStatus.VERIFIED.name,
        shopStatus = "ACTIVE",
        logoUrl = "https://res.cloudinary.com/demo/image/upload/shop_logo.jpg",
    )

    private val shopWithoutLogo = Shop(
        shopId = "ABZ-SHOP-10002",
        ownerId = "owner_default",
        shopName = "Tawang Tea House",
        shopAddress = "5 Monastery Road",
        pinCode = "790104",
        phone = "9811122244",
        category = "Groceries",
        openingTime = "09:00",
        closingTime = "21:00",
        workingDays = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat"),
        verificationStatus = VerificationStatus.VERIFIED.name,
        shopStatus = "ACTIVE",
        logoUrl = "",
    )

    private val productOne = Product(
        productId = "prod_silk_101",
        shopDocId = shopWithLogo.ownerId,
        shopId = shopWithLogo.shopId,
        shopName = shopWithLogo.shopName,
        shopVerified = true,
        shopActive = true,
        productName = "Handloom Apatani Shawl",
        brandName = "Ziro Looms",
        description = "Authentic handwoven wool-silk shawl crafted in Ziro Valley.",
        price = 2500.0,
        discount = 20.0,
        stock = 8L,
        category = "Fashion",
        imageUrls = listOf("https://res.cloudinary.com/demo/image/upload/shawl.jpg"),
        productStatus = "ACTIVE",
        moderationStatus = "APPROVED",
        rating = 4.7,
        reviewCount = 34,
        createdAt = Timestamp(1_730_000_200L, 0),
    )

    private val productTwo = Product(
        productId = "prod_tea_202",
        shopDocId = shopWithoutLogo.ownerId,
        shopId = shopWithoutLogo.shopId,
        shopName = shopWithoutLogo.shopName,
        shopVerified = true,
        shopActive = true,
        productName = "Organic Highland Green Tea",
        brandName = "Tawang Harvest",
        description = "Fresh high-altitude spring harvest loose leaf tea.",
        price = 500.0,
        discount = 10.0,
        stock = 14L,
        category = "Groceries",
        imageUrls = listOf("https://res.cloudinary.com/demo/image/upload/tea.jpg"),
        productStatus = "ACTIVE",
        moderationStatus = "APPROVED",
        rating = 4.4,
        reviewCount = 19,
        createdAt = Timestamp(1_730_000_100L, 0),
    )

    private val sampleOrder = Order(
        orderId = "ord_99887766",
        customerId = customerProfile.uid,
        customerName = customerProfile.fullName,
        shopId = shopWithLogo.shopId,
        shopName = shopWithLogo.shopName,
        deliveryAddress = "18 MG Road, 791111",
        items = listOf(
            mapOf(
                "productId" to productOne.productId,
                "productName" to productOne.productName,
                "quantity" to 1L,
                "unitPrice" to productOne.discountedPrice,
            )
        ),
        totalAmount = 2000.0,
        orderStatus = OrderStatus.PACKED.name,
    )

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }
        ProductShareUtils.shareLauncherOverride = null
    }

    @After
    fun tearDown() {
        ProductShareUtils.shareLauncherOverride = null
    }

    @Test
    fun `customer profile displays side by side My Orders and Wishlist cards and opens full screens`() {
        val wishlistFlow = MutableStateFlow(
            listOf(
                WishlistItem(
                    wishlistId = "${customerProfile.uid}_${productOne.productId}",
                    userId = customerProfile.uid,
                    productId = productOne.productId,
                    shopId = productOne.shopId,
                    productName = productOne.productName,
                )
            )
        )

        val vm = CustomerViewModel(
            marketplaceRepository = MarketplaceRepository(context),
            authRepository = AuthRepository(context),
            currentUserId = customerProfile.uid,
            activeProductsFlowProvider = { flowOf(listOf(productOne, productTwo)) },
            verifiedShopsFlowProvider = { flowOf(listOf(shopWithLogo, shopWithoutLogo)) },
            activeCategoriesFlowProvider = { flowOf(emptyList()) },
            customerOrdersFlowProvider = { flowOf(listOf(sampleOrder)) },
            notificationsFlowProvider = { flowOf(emptyList()) },
            wishlistFlowProvider = { wishlistFlow },
            wishlistToggleExecutor = { product, shouldSave ->
                wishlistFlow.value = if (shouldSave) {
                    wishlistFlow.value + WishlistItem(
                        wishlistId = "${customerProfile.uid}_${product.productId}",
                        userId = customerProfile.uid,
                        productId = product.productId,
                        shopId = product.shopId,
                        productName = product.productName,
                    )
                } else {
                    wishlistFlow.value.filterNot { it.productId == product.productId }
                }
                Result.success(Unit)
            },
        )

        composeRule.setContent {
            ArunBazaarTheme {
                CustomerDashboardScreen(
                    profile = customerProfile,
                    viewModel = vm,
                    onSignOut = {},
                )
            }
        }
        composeRule.waitForIdle()

        // Navigate to Profile tab
        composeRule.onNodeWithTag("nav_customer_profile").performClick()
        composeRule.waitForIdle()

        // Side-by-side quick cards with live counts
        composeRule.onNodeWithTag("profile_my_orders_card").assertIsDisplayed()
        composeRule.onNodeWithTag("profile_wishlist_card").assertIsDisplayed()
        composeRule.onNodeWithText("My Orders").assertIsDisplayed()
        composeRule.onNodeWithText("1 Order").assertIsDisplayed()
        composeRule.onNodeWithText("1 Saved").assertIsDisplayed()

        // Open full-screen My Orders from Profile
        composeRule.onNodeWithTag("profile_my_orders_card").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("customer_my_orders_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("my_orders_card_${sampleOrder.orderId}").assertIsDisplayed()
        composeRule.onNodeWithText("Cash on Delivery").assertIsDisplayed()
        composeRule.onNodeWithText("Pay on Delivery").assertIsDisplayed()

        // Tap order -> full-screen Order Detail screen
        composeRule.onNodeWithTag("my_orders_card_${sampleOrder.orderId}").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("order_detail_screen").assertIsDisplayed()
        composeRule.onNodeWithText("Cash on Delivery").assertIsDisplayed()
        composeRule.onAllNodesWithText(shopWithLogo.shopId, substring = true).assertCountEquals(0)

        // Back to My Orders -> Back to Profile
        composeRule.onNodeWithTag("detail_back_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("customer_my_orders_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("detail_back_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("customer_profile_header_card").assertIsDisplayed()

        // Open full-screen Wishlist from Profile
        composeRule.onNodeWithTag("profile_wishlist_card").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("customer_wishlist_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("wishlist_product_card_${productOne.productId}").assertIsDisplayed()

        // Add wishlisted product to cart & remove from wishlist
        composeRule.onNodeWithTag("wishlist_add_to_cart_${productOne.productId}").performClick()
        composeRule.waitForIdle()
        assertEquals(1, vm.cartItems.value.sumOf { it.quantity })

        composeRule.onNodeWithTag("wishlist_remove_${productOne.productId}").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Your wishlist is empty").assertIsDisplayed()

        composeRule.onNodeWithTag("detail_back_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("0 Saved").assertIsDisplayed()
    }

    @Test
    fun `product share buttons emit native share intent on home cards filtered cards and details`() {
        val capturedIntents = mutableListOf<Intent>()
        ProductShareUtils.shareLauncherOverride = { _, intent, _ ->
            capturedIntents.add(intent)
        }

        val vm = CustomerViewModel(
            marketplaceRepository = MarketplaceRepository(context),
            authRepository = AuthRepository(context),
            currentUserId = customerProfile.uid,
            activeProductsFlowProvider = { flowOf(listOf(productOne, productTwo)) },
            verifiedShopsFlowProvider = { flowOf(listOf(shopWithLogo, shopWithoutLogo)) },
            activeCategoriesFlowProvider = { flowOf(emptyList()) },
            customerOrdersFlowProvider = { flowOf(emptyList()) },
            notificationsFlowProvider = { flowOf(emptyList()) },
            wishlistFlowProvider = { flowOf(emptyList()) },
        )

        composeRule.setContent {
            ArunBazaarTheme {
                CustomerDashboardScreen(
                    profile = customerProfile,
                    viewModel = vm,
                    onSignOut = {},
                )
            }
        }
        composeRule.waitForIdle()

        // 1. Share from Home product card
        composeRule.onNodeWithTag("share_home_product_product_card_${productOne.productId}").performClick()
        composeRule.waitForIdle()
        assertEquals(1, capturedIntents.size)
        assertEquals(Intent.ACTION_SEND, capturedIntents[0].action)
        val expectedUrl1 = ProductShareUtils.buildProductShareUrl(productOne.productId)
        assertTrue(capturedIntents[0].getStringExtra(Intent.EXTRA_TEXT).orEmpty().contains(expectedUrl1))

        // 2. Filter via search and share from ProductMarketplaceCard
        composeRule.onNodeWithTag("customer_search_input").performTextInput("Tea")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("share_product_${productTwo.productId}").performClick()
        composeRule.waitForIdle()
        assertEquals(2, capturedIntents.size)
        val expectedUrl2 = ProductShareUtils.buildProductShareUrl(productTwo.productId)
        assertTrue(capturedIntents[1].getStringExtra(Intent.EXTRA_TEXT).orEmpty().contains(expectedUrl2))

        // 3. Open Product Details and share from top-right product image overlay Share button
        composeRule.onNodeWithTag("product_card_${productTwo.productId}").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("product_detail_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("product_image_action_overlay").assertIsDisplayed()
        composeRule.onNodeWithTag("detail_share_button").performClick()
        composeRule.waitForIdle()
        assertEquals(3, capturedIntents.size)
        val detailShareText = capturedIntents[2].getStringExtra(Intent.EXTRA_TEXT).orEmpty()
        assertTrue(detailShareText.contains(productTwo.productName))
        assertTrue(detailShareText.contains("450"))
        assertTrue(detailShareText.contains(productTwo.imageUrls.first()))
        assertTrue(detailShareText.contains(expectedUrl2))
        assertEquals(
            productTwo.imageUrls.first(),
            capturedIntents[2].getStringExtra(ProductShareUtils.EXTRA_PRODUCT_IMAGE_URL),
        )
    }

    @Test
    fun `deep link url parsing and dashboard navigation opens product details directly`() {
        val httpsIntent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("https://apbazaar-9c3e3.web.app/product/${productOne.productId}")
        )
        assertEquals(productOne.productId, ProductShareUtils.extractProductIdFromIntent(httpsIntent))

        val customSchemeIntent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("arunbazaar://product/${productTwo.productId}")
        )
        assertEquals(productTwo.productId, ProductShareUtils.extractProductIdFromIntent(customSchemeIntent))

        val invalidIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://otherdomain.example/product/123"))
        assertNull(ProductShareUtils.extractProductIdFromIntent(invalidIntent))

        val vm = CustomerViewModel(
            marketplaceRepository = MarketplaceRepository(context),
            authRepository = AuthRepository(context),
            currentUserId = customerProfile.uid,
            activeProductsFlowProvider = { flowOf(listOf(productOne, productTwo)) },
            verifiedShopsFlowProvider = { flowOf(listOf(shopWithLogo, shopWithoutLogo)) },
            activeCategoriesFlowProvider = { flowOf(emptyList()) },
            customerOrdersFlowProvider = { flowOf(emptyList()) },
            notificationsFlowProvider = { flowOf(emptyList()) },
            wishlistFlowProvider = { flowOf(emptyList()) },
        )

        var handled = false
        composeRule.setContent {
            ArunBazaarTheme {
                CustomerDashboardScreen(
                    profile = customerProfile,
                    viewModel = vm,
                    onSignOut = {},
                    deepLinkProductId = productTwo.productId,
                    onDeepLinkHandled = { handled = true },
                )
            }
        }
        composeRule.waitForIdle()

        assertTrue("deep link callback should be invoked", handled)
        composeRule.onNodeWithTag("product_detail_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("product_detail_name").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(productTwo.productName).assertIsDisplayed()
    }

    @Test
    fun `verified shops listing and shop detail screen display shop logos with fallback and verified metadata`() {
        val vm = CustomerViewModel(
            marketplaceRepository = MarketplaceRepository(context),
            authRepository = AuthRepository(context),
            currentUserId = customerProfile.uid,
            activeProductsFlowProvider = { flowOf(listOf(productOne, productTwo)) },
            verifiedShopsFlowProvider = { flowOf(listOf(shopWithLogo, shopWithoutLogo)) },
            activeCategoriesFlowProvider = { flowOf(emptyList()) },
            customerOrdersFlowProvider = { flowOf(emptyList()) },
            notificationsFlowProvider = { flowOf(emptyList()) },
            wishlistFlowProvider = { flowOf(emptyList()) },
        )

        composeRule.setContent {
            ArunBazaarTheme {
                CustomerDashboardScreen(
                    profile = customerProfile,
                    viewModel = vm,
                    onSignOut = {},
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("chip_verified_shops").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("verified_shops_list").assertIsDisplayed()
        composeRule.onNodeWithTag("verified_shop_logo_${shopWithLogo.ownerId}").assertIsDisplayed()
        composeRule.onNodeWithTag("verified_shop_logo_${shopWithoutLogo.ownerId}").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("${shopWithLogo.shopName} logo").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("${shopWithoutLogo.shopName} logo").assertIsDisplayed()
        composeRule.onAllNodesWithText("VERIFIED SHOP ✓").assertCountEquals(2)
        composeRule.onAllNodesWithText(shopWithLogo.shopId, substring = true).assertCountEquals(0)
        composeRule.onAllNodesWithText(shopWithoutLogo.shopId, substring = true).assertCountEquals(0)
        composeRule.onNodeWithText("Fashion • 00:00 - 23:59").assertIsDisplayed()

        // Tap verified shop card -> full-screen Shop Detail with logo & products, still hiding internal Shop ID
        composeRule.onNodeWithTag("verified_shop_card_${shopWithLogo.ownerId}").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("shop_detail_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("shop_detail_logo").assertIsDisplayed()
        composeRule.onAllNodesWithText(shopWithLogo.shopId, substring = true).assertCountEquals(0)
        composeRule.onNodeWithText("Category: Fashion").assertIsDisplayed()
        composeRule.onNodeWithText("Timings: 00:00 - 23:59").assertIsDisplayed()
        composeRule.onNodeWithText(productOne.productName).assertIsDisplayed()

        // Open product detail from shop detail -> shows logo, shop name, OPEN NOW, clickable shop profile, and NO Shop ID
        composeRule.onNodeWithTag("product_card_${productOne.productId}").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("product_detail_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("product_detail_shop_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("product_detail_shop_name", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("OPEN NOW", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onAllNodesWithText(shopWithLogo.shopId, substring = true).assertCountEquals(0)
        composeRule.onAllNodesWithTag("product_detail_shop_id").assertCountEquals(0)
    }
}
