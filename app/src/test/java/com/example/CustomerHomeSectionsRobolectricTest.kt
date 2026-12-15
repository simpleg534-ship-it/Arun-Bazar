package com.example

import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.data.AuthRepository
import com.example.data.MarketplaceRepository
import com.example.model.Category
import com.example.model.Order
import com.example.model.OrderStatus
import com.example.model.Product
import com.example.model.Shop
import com.example.model.UserProfile
import com.example.model.UserRole
import com.example.model.VerificationStatus
import com.example.ui.customer.CustomerDashboardScreen
import com.example.ui.customer.CustomerHomeProductSelector
import com.example.ui.customer.CustomerViewModel
import com.example.ui.theme.ArunBazaarTheme
import com.google.firebase.FirebaseApp
import com.google.firebase.Timestamp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CustomerHomeSectionsRobolectricTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var context: Context

    private val customerProfile = UserProfile(
        uid = "cust_home_1",
        fullName = "Meera Shopper",
        email = "meera@arunbazaar.in",
        phone = "9876543210",
        role = UserRole.CUSTOMER.name,
    )

    private val activeShop1 = Shop(
        shopId = "ABZ-SHOP-10001",
        ownerId = "owner_1",
        shopName = "Arun Heritage Mart",
        shopAddress = "12 Bazaar Road",
        phone = "9876543211",
        category = "Fashion",
        verificationStatus = VerificationStatus.VERIFIED.name,
        shopStatus = "ACTIVE",
    )

    private val activeShop2 = Shop(
        shopId = "ABZ-SHOP-10002",
        ownerId = "owner_2",
        shopName = "Itanagar Fresh Electronics",
        shopAddress = "88 Zero Point",
        phone = "9876543219",
        category = "Electronics",
        verificationStatus = VerificationStatus.VERIFIED.name,
        shopStatus = "ACTIVE",
    )

    private fun makeProduct(
        id: String,
        name: String,
        price: Double,
        discount: Double,
        stock: Long,
        createdSec: Long,
        shopOwnerId: String = "owner_1",
        shopId: String = "ABZ-SHOP-10001",
        shopName: String = "Arun Heritage Mart",
        category: String = "Fashion",
        productStatus: String = "ACTIVE",
        moderationStatus: String = "APPROVED",
        shopVerified: Boolean = true,
        shopActive: Boolean = true,
    ) = Product(
        productId = id,
        shopDocId = shopOwnerId,
        shopId = shopId,
        shopName = shopName,
        shopVerified = shopVerified,
        shopActive = shopActive,
        ownerId = shopOwnerId,
        productName = name,
        description = "Authentic product description for $name",
        category = category,
        price = price,
        discount = discount,
        stock = stock,
        imageUrls = listOf("https://res.cloudinary.com/arun_bazaar/image/upload/v1/$id.jpg"),
        moderationStatus = moderationStatus,
        productStatus = productStatus,
        createdAt = Timestamp(createdSec, 0),
        updatedAt = Timestamp(createdSec, 0),
    )

    private val catalogProducts = listOf(
        makeProduct("p_old", "Bamboo Lamp Classic", 1200.0, 0.0, 12L, createdSec = 1000L),
        makeProduct("p_mid1", "Organic Assam Tea Box", 500.0, 10.0, 20L, createdSec = 2000L, shopOwnerId = "owner_2", shopId = "ABZ-SHOP-10002", shopName = "Itanagar Fresh Electronics", category = "Groceries"),
        makeProduct("p_mid2", "Galo Traditional Shawl With Very Long Handwoven Title", 2000.0, 25.0, 15L, createdSec = 3000L),
        makeProduct("p_new1", "Handcrafted Cane Basket", 900.0, 15.0, 8L, createdSec = 4000L),
        makeProduct("p_new2", "Wireless Earbuds Pro", 3000.0, 30.0, 25L, createdSec = 5000L, shopOwnerId = "owner_2", shopId = "ABZ-SHOP-10002", shopName = "Itanagar Fresh Electronics", category = "Electronics"),
        makeProduct("p_newest", "Fresh Tribal Silk Stole", 1500.0, 20.0, 4L, createdSec = 6000L),
    )

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }
    }

    @Test
    fun `newly arrived sorts newest-first and suggested excludes deleted disabled out-of-stock and suspended shop products`() {
        val shopsMap = mapOf(
            activeShop1.ownerId to activeShop1,
            activeShop2.ownerId to activeShop2,
        )
        val extraInvalid = listOf(
            makeProduct("p_deleted", "Deleted Item", 500.0, 20.0, 10L, createdSec = 9999L, productStatus = "DELETED"),
            makeProduct("p_disabled", "Disabled Item", 500.0, 20.0, 10L, createdSec = 9998L, productStatus = "DISABLED"),
            makeProduct("p_oos", "Out Of Stock Item", 800.0, 50.0, 0L, createdSec = 9997L),
            makeProduct("p_suspended", "Suspended Shop Item", 700.0, 40.0, 10L, createdSec = 9996L, shopOwnerId = "owner_suspended", shopId = "ABZ-SHOP-99999", shopActive = false),
            makeProduct("p_unlisted_shop", "Stale Suspended Flag", 700.0, 40.0, 10L, createdSec = 9995L, shopOwnerId = "owner_suspended_2", shopId = "ABZ-SHOP-88888", shopActive = true),
        )
        val combined = catalogProducts + extraInvalid

        val newlyArrived = CustomerHomeProductSelector.selectNewlyArrivedProducts(combined, shopsMap)
        assertEquals(
            listOf("p_oos", "p_newest", "p_new2", "p_new1", "p_mid2", "p_mid1", "p_old"),
            newlyArrived.map { it.productId }
        )
        assertFalse(newlyArrived.any { it.productId in setOf("p_deleted", "p_disabled", "p_suspended", "p_unlisted_shop") })

        val priorOrders = listOf(
            Order(
                orderId = "ord_1",
                customerId = customerProfile.uid,
                items = listOf(mapOf("productId" to "p_mid2")),
                orderStatus = OrderStatus.DELIVERED.name,
            )
        )
        val suggested = CustomerHomeProductSelector.selectSuggestedProducts(combined, shopsMap, priorOrders)
        assertFalse("Out-of-stock must be excluded from Suggested For You", suggested.any { it.productId == "p_oos" })
        assertFalse(suggested.any { it.productId in setOf("p_deleted", "p_disabled", "p_suspended", "p_unlisted_shop") })
        assertEquals(6, suggested.size)
        // Popular ordered / high discount items rank at the front of Suggested For You
        assertTrue(suggested.first().productId in setOf("p_mid2", "p_new2"))
    }

    @Test
    @Config(sdk = [36], qualifiers = "w360dp-h640dp")
    fun `home renders 3 equal-width cards side-by-side in both rows and supports independent horizontal and vertical scrolling`() {
        val productsFlow = MutableStateFlow(catalogProducts)
        val vm = CustomerViewModel(
            marketplaceRepository = MarketplaceRepository(context),
            authRepository = AuthRepository(context),
            currentUserId = customerProfile.uid,
            activeProductsFlowProvider = { productsFlow },
            verifiedShopsFlowProvider = { flowOf(listOf(activeShop1, activeShop2)) },
            activeCategoriesFlowProvider = { flowOf(listOf(Category("c1", "Fashion", "ACTIVE"))) },
            customerOrdersFlowProvider = { flowOf(emptyList()) },
            notificationsFlowProvider = { flowOf(emptyList()) },
        )

        composeRule.setContent {
            ArunBazaarTheme {
                CustomerDashboardScreen(profile = customerProfile, viewModel = vm, onSignOut = {})
            }
        }
        composeRule.waitForIdle()

        // Newly Arrived header and 3 equal-width, equal-height cards visible side-by-side
        composeRule.onNodeWithTag("section_newly_arrived").assertIsDisplayed()
        val rootRight = composeRule.onRoot().getBoundsInRoot().right.value
        val card1Bounds = composeRule.onNodeWithTag("product_card_p_newest").getBoundsInRoot()
        val card2Bounds = composeRule.onNodeWithTag("product_card_p_new2").getBoundsInRoot()
        val card3Bounds = composeRule.onNodeWithTag("product_card_p_new1").getBoundsInRoot()

        val w1 = card1Bounds.right.value - card1Bounds.left.value
        val w2 = card2Bounds.right.value - card2Bounds.left.value
        val w3 = card3Bounds.right.value - card3Bounds.left.value
        assertEquals("Cards 1 and 2 must have equal width", w1, w2, 1.5f)
        assertEquals("Cards 2 and 3 must have equal width", w2, w3, 1.5f)
        assertTrue("First 3 cards must fit side-by-side within viewport width", card3Bounds.right.value <= rootRight)

        val h1 = card1Bounds.bottom.value - card1Bounds.top.value
        val h2 = card2Bounds.bottom.value - card2Bounds.top.value
        val h3 = card3Bounds.bottom.value - card3Bounds.top.value
        assertEquals("Cards in row must have consistent height", h1, h2, 1.5f)
        assertEquals("Cards in row must have consistent height", h2, h3, 1.5f)

        // Verify required product details on card (discount %, selling price, strikethrough original, shop, stock)
        composeRule.onNodeWithText("Fresh Tribal Silk Stole").assertIsDisplayed()
        composeRule.onAllNodesWithText("20% OFF", substring = true)[0].assertIsDisplayed()
        composeRule.onAllNodesWithText("Only 4 left")[0].assertIsDisplayed()

        // Horizontal scroll Newly Arrived row independently to oldest card (p_old)
        composeRule.onNodeWithTag("newly_arrived_row")
            .performScrollToNode(hasTestTag("product_card_p_old"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("product_card_p_old").assertIsDisplayed()

        // Newly arrived scroll did not move Suggested For You row away from its first card
        composeRule.onNodeWithTag("customer_home_feed")
            .performScrollToNode(hasTestTag("section_suggested_for_you"))
        composeRule.onNodeWithTag("section_suggested_for_you").assertIsDisplayed()
        composeRule.onNodeWithTag("customer_home_feed")
            .performScrollToNode(hasTestTag("suggested_for_you_row"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("suggested_product_card_p_new2").assertIsDisplayed()

        // Independent horizontal scroll on Suggested For You row
        composeRule.onNodeWithTag("suggested_for_you_row")
            .performScrollToNode(hasTestTag("suggested_product_card_p_old"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("suggested_product_card_p_old").assertIsDisplayed()

        // Vertical scroll of the whole home screen reveals Explore All Products below
        composeRule.onNodeWithTag("customer_home_feed")
            .performScrollToNode(hasTestTag("section_explore_all"))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("section_explore_all").assertIsDisplayed()

        // Live Firestore update: publishing a newer product automatically puts it at the top of Newly Arrived
        val brandNew = makeProduct("p_live_top", "Live Instant Jacket", 2500.0, 10.0, 9L, createdSec = 9000L)
        productsFlow.value = catalogProducts + brandNew
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("customer_home_feed").performScrollToIndex(0)
        composeRule.onNodeWithTag("newly_arrived_row").performScrollToIndex(0)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("product_card_p_live_top").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [36], qualifiers = "w412dp-h915dp")
    fun `standard phone screen shows Newly Arrived above Suggested For You simultaneously`() {
        val vm = CustomerViewModel(
            marketplaceRepository = MarketplaceRepository(context),
            authRepository = AuthRepository(context),
            currentUserId = customerProfile.uid,
            activeProductsFlowProvider = { flowOf(catalogProducts) },
            verifiedShopsFlowProvider = { flowOf(listOf(activeShop1, activeShop2)) },
            activeCategoriesFlowProvider = { flowOf(emptyList()) },
            customerOrdersFlowProvider = { flowOf(emptyList()) },
            notificationsFlowProvider = { flowOf(emptyList()) },
        )

        composeRule.setContent {
            ArunBazaarTheme {
                CustomerDashboardScreen(profile = customerProfile, viewModel = vm, onSignOut = {})
            }
        }
        shadowOf(Looper.getMainLooper()).idle()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("section_newly_arrived").assertIsDisplayed()
        composeRule.onNodeWithTag("section_suggested_for_you").assertIsDisplayed()
        val arrivedTop = composeRule.onNodeWithTag("section_newly_arrived").getBoundsInRoot().top.value
        val suggestedTop = composeRule.onNodeWithTag("section_suggested_for_you").getBoundsInRoot().top.value
        assertTrue("Newly Arrived must appear above Suggested For You", arrivedTop < suggestedTop)
    }

    @Test
    @Config(sdk = [36], qualifiers = "w360dp-h640dp")
    fun `tapping product in Suggested For You opens full-screen Product Details without bottom sheet`() {
        val vm = CustomerViewModel(
            marketplaceRepository = MarketplaceRepository(context),
            authRepository = AuthRepository(context),
            currentUserId = customerProfile.uid,
            activeProductsFlowProvider = { flowOf(catalogProducts) },
            verifiedShopsFlowProvider = { flowOf(listOf(activeShop1, activeShop2)) },
            activeCategoriesFlowProvider = { flowOf(emptyList()) },
            customerOrdersFlowProvider = { flowOf(emptyList()) },
            notificationsFlowProvider = { flowOf(emptyList()) },
        )

        composeRule.setContent {
            ArunBazaarTheme {
                CustomerDashboardScreen(profile = customerProfile, viewModel = vm, onSignOut = {})
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("customer_home_feed")
            .performScrollToNode(hasTestTag("suggested_for_you_row"))
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("suggested_product_card_p_new2").performClick()
        composeRule.waitForIdle()

        val rootBounds = composeRule.onRoot().getBoundsInRoot()
        val detailBounds = composeRule.onNodeWithTag("product_detail_screen").getBoundsInRoot()
        assertEquals(rootBounds.bottom.value, detailBounds.bottom.value, 1f)
        assertNull("Product detail must not open as ModalBottomSheet Dialog", ShadowDialog.getLatestDialog())
        composeRule.onNodeWithTag("add_to_cart_button").assertIsDisplayed()
        composeRule.onNodeWithTag("buy_now_button").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [36], qualifiers = "w412dp-h915dp")
    fun `empty and error states render cleanly on customer home`() {
        val emptyVm = CustomerViewModel(
            marketplaceRepository = MarketplaceRepository(context),
            authRepository = AuthRepository(context),
            currentUserId = customerProfile.uid,
            activeProductsFlowProvider = { flowOf(emptyList()) },
            verifiedShopsFlowProvider = { flowOf(emptyList()) },
            activeCategoriesFlowProvider = { flowOf(emptyList()) },
            customerOrdersFlowProvider = { flowOf(emptyList()) },
            notificationsFlowProvider = { flowOf(emptyList()) },
        )
        val errorVm = CustomerViewModel(
            marketplaceRepository = MarketplaceRepository(context),
            authRepository = AuthRepository(context),
            currentUserId = customerProfile.uid,
            activeProductsFlowProvider = { flow { throw IllegalStateException("Network offline") } },
            verifiedShopsFlowProvider = { flowOf(emptyList()) },
            activeCategoriesFlowProvider = { flowOf(emptyList()) },
            customerOrdersFlowProvider = { flowOf(emptyList()) },
            notificationsFlowProvider = { flowOf(emptyList()) },
        )

        val showError = androidx.compose.runtime.mutableStateOf(false)
        composeRule.setContent {
            ArunBazaarTheme {
                CustomerDashboardScreen(
                    profile = customerProfile,
                    viewModel = if (showError.value) errorVm else emptyVm,
                    onSignOut = {},
                )
            }
        }
        shadowOf(Looper.getMainLooper()).idle()
        composeRule.waitForIdle()
        composeRule.waitUntil(3000L) {
            composeRule.onAllNodesWithText("No matching products").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("No matching products").assertIsDisplayed()

        composeRule.runOnUiThread { showError.value = true }
        shadowOf(Looper.getMainLooper()).idle()
        composeRule.waitForIdle()
        composeRule.waitUntil(3000L) {
            composeRule.onAllNodesWithText("Network offline").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Network offline").assertIsDisplayed()
    }
}
