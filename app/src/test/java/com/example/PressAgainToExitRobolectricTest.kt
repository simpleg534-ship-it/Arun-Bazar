package com.example

import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.data.AdminRepository
import com.example.data.AuthRepository
import com.example.data.CloudinaryService
import com.example.data.DeliveryRepository
import com.example.data.MarketplaceRepository
import com.example.data.ShopOwnerRepository
import com.example.model.DeliveryPartner
import com.example.model.Shop
import com.example.model.UserProfile
import com.example.model.UserRole
import com.example.model.VerificationStatus
import com.example.ui.admin.AdminDashboardScreen
import com.example.ui.admin.AdminViewModel
import com.example.ui.customer.CustomerDashboardScreen
import com.example.ui.customer.CustomerViewModel
import com.example.ui.delivery.DeliveryDashboardScreen
import com.example.ui.delivery.DeliveryViewModel
import com.example.ui.shop.ShopOwnerDashboardScreen
import com.example.ui.shop.ShopOwnerViewModel
import com.example.ui.theme.ArunBazaarTheme
import com.google.firebase.FirebaseApp
import java.time.Duration
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowSystemClock
import org.robolectric.shadows.ShadowToast

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PressAgainToExitRobolectricTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var context: Context

    private val customerProfile = UserProfile(
        uid = "cust_1",
        fullName = "Meera Shopper",
        email = "meera@arunbazaar.in",
        phone = "9876543210",
        role = UserRole.CUSTOMER.name,
    )

    private val shopOwnerProfile = UserProfile(
        uid = "owner_1",
        fullName = "Arun Owner",
        email = "owner@arunbazaar.in",
        phone = "9876543211",
        role = UserRole.SHOP_OWNER.name,
    )

    private val deliveryProfile = UserProfile(
        uid = "partner_1",
        fullName = "Ravi Partner",
        email = "ravi@arunbazaar.in",
        phone = "9876543212",
        role = UserRole.DELIVERY_PARTNER.name,
    )

    private val adminProfile = UserProfile(
        uid = "admin_1",
        fullName = "Vikram Admin",
        email = "admin@arunbazaar.in",
        phone = "9876543213",
        role = UserRole.ADMIN.name,
    )

    private val verifiedShop = Shop(
        shopId = "ABZ-SHOP-10001",
        ownerId = "owner_1",
        shopName = "Arun Heritage Mart",
        shopAddress = "12 Bazaar Road",
        phone = "9876543211",
        category = "Fashion",
        verificationStatus = VerificationStatus.VERIFIED.name,
        shopStatus = "ACTIVE",
    )

    private val pendingShop = verifiedShop.copy(
        verificationStatus = VerificationStatus.PENDING_APPROVAL.name,
    )

    private val verifiedPartner = DeliveryPartner(
        partnerId = "partner_1",
        fullName = "Ravi Partner",
        phone = "9876543212",
        vehicleType = "Bike",
        linkedShopId = "ABZ-SHOP-10001",
        linkedShopName = "Arun Heritage Mart",
        verificationStatus = VerificationStatus.VERIFIED.name,
        accountStatus = "ACTIVE",
    )

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }
        ShadowToast.reset()
        ShadowSystemClock.advanceBy(Duration.ofSeconds(10))
    }

    private fun triggerSystemBack() {
        composeRule.runOnUiThread {
            composeRule.activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitForIdle()
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun assertDoubleBackWithTimerResetExitsApp() {
        val initialToastCount = ShadowToast.shownToastCount()

        // 1st Back press on root screen -> Toast shown, activity stays open
        triggerSystemBack()
        assertFalse("Activity must not exit on first Back press", composeRule.activity.isFinishing)
        assertEquals(initialToastCount + 1, ShadowToast.shownToastCount())
        assertEquals("Press again to exit", ShadowToast.getTextOfLatestToast())

        // Wait more than 2 seconds -> timer resets, next Back press shows Toast again
        ShadowSystemClock.advanceBy(Duration.ofMillis(2100))
        triggerSystemBack()
        assertFalse("Activity must not exit when >2s elapsed between Back presses", composeRule.activity.isFinishing)
        assertEquals(initialToastCount + 2, ShadowToast.shownToastCount())
        assertEquals("Press again to exit", ShadowToast.getTextOfLatestToast())

        // Press Back again within 2 seconds -> activity exits
        ShadowSystemClock.advanceBy(Duration.ofMillis(500))
        triggerSystemBack()
        assertTrue("Activity must exit on second Back press within 2 seconds", composeRule.activity.isFinishing)
    }

    @Test
    fun `customer portal requires double back within 2s on root and navigates back from nested tab`() {
        val vm = CustomerViewModel(
            marketplaceRepository = MarketplaceRepository(context),
            authRepository = AuthRepository(context),
            currentUserId = customerProfile.uid,
            activeProductsFlowProvider = { flowOf(emptyList()) },
            verifiedShopsFlowProvider = { flowOf(listOf(verifiedShop)) },
            activeCategoriesFlowProvider = { flowOf(emptyList()) },
            customerOrdersFlowProvider = { flowOf(emptyList()) },
            notificationsFlowProvider = { flowOf(emptyList()) },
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

        // Navigate to nested Orders tab
        composeRule.onNodeWithTag("nav_customer_orders").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("No orders yet").assertExists()

        // First Back from nested tab navigates back to root Shop tab without Toast or finishing
        triggerSystemBack()
        assertFalse(composeRule.activity.isFinishing)
        assertEquals(0, ShadowToast.shownToastCount())
        composeRule.onNodeWithTag("customer_search_input").assertExists()

        // On root Shop tab: first press -> Toast, >2s -> resets Toast, <=2s -> exits
        assertDoubleBackWithTimerResetExitsApp()
    }

    @Test
    fun `customer portal notifications sheet closes on Back without triggering exit toast`() {
        val vm = CustomerViewModel(
            marketplaceRepository = MarketplaceRepository(context),
            authRepository = AuthRepository(context),
            currentUserId = customerProfile.uid,
            activeProductsFlowProvider = { flowOf(emptyList()) },
            verifiedShopsFlowProvider = { flowOf(emptyList()) },
            activeCategoriesFlowProvider = { flowOf(emptyList()) },
            customerOrdersFlowProvider = { flowOf(emptyList()) },
            notificationsFlowProvider = { flowOf(emptyList()) },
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

        composeRule.onNodeWithTag("notifications_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("No notifications yet").assertExists()

        // On a real device, a ModalBottomSheet Dialog window receives Back before the Activity.
        composeRule.runOnUiThread {
            val sheetDialog = ShadowDialog.getLatestDialog()
            sheetDialog?.onBackPressed()
        }
        composeRule.waitForIdle()
        shadowOf(Looper.getMainLooper()).idle()
        assertFalse(composeRule.activity.isFinishing)
        assertEquals(0, ShadowToast.shownToastCount())
        composeRule.onNodeWithText("No notifications yet").assertDoesNotExist()
    }

    @Test
    fun `shop owner portal requires double back within 2s on root and navigates back from nested tab`() {
        val vm = ShopOwnerViewModel(
            shopOwnerRepository = ShopOwnerRepository(context),
            marketplaceRepository = MarketplaceRepository(context),
            authRepository = AuthRepository(context),
            cloudinaryService = CloudinaryService(context),
            ownerId = shopOwnerProfile.uid,
            shopFlowProvider = { flowOf(verifiedShop) },
            productsFlowProvider = { flowOf(emptyList()) },
            ordersFlowProvider = { flowOf(emptyList()) },
            notificationsFlowProvider = { flowOf(emptyList()) },
        )

        composeRule.setContent {
            ArunBazaarTheme {
                ShopOwnerDashboardScreen(
                    profile = shopOwnerProfile,
                    viewModel = vm,
                    onSignOut = {},
                )
            }
        }
        composeRule.waitForIdle()

        // Navigate to nested Upload tab
        composeRule.onNodeWithTag("nav_shop_upload").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("publish_product_button").assertExists()

        // First Back from nested tab navigates back to root Overview tab without Toast
        triggerSystemBack()
        assertFalse(composeRule.activity.isFinishing)
        assertEquals(0, ShadowToast.shownToastCount())

        // On root Overview tab: first press -> Toast, >2s -> resets Toast, <=2s -> exits
        assertDoubleBackWithTimerResetExitsApp()
    }

    @Test
    fun `shop owner pending status gate screen supports press again to exit`() {
        val vm = ShopOwnerViewModel(
            shopOwnerRepository = ShopOwnerRepository(context),
            marketplaceRepository = MarketplaceRepository(context),
            authRepository = AuthRepository(context),
            cloudinaryService = CloudinaryService(context),
            ownerId = shopOwnerProfile.uid,
            shopFlowProvider = { flowOf(pendingShop) },
            productsFlowProvider = { flowOf(emptyList()) },
            ordersFlowProvider = { flowOf(emptyList()) },
            notificationsFlowProvider = { flowOf(emptyList()) },
        )

        composeRule.setContent {
            ArunBazaarTheme {
                ShopOwnerDashboardScreen(
                    profile = shopOwnerProfile,
                    viewModel = vm,
                    onSignOut = {},
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Approval Pending").assertExists()
        assertDoubleBackWithTimerResetExitsApp()
    }

    @Test
    fun `delivery partner portal requires double back within 2s on root and navigates back from nested tab`() {
        val vm = DeliveryViewModel(
            deliveryRepository = DeliveryRepository(context),
            marketplaceRepository = MarketplaceRepository(context),
            authRepository = AuthRepository(context),
            partnerId = deliveryProfile.uid,
            partnerFlowProvider = { flowOf(verifiedPartner) },
            assignedOrdersFlowProvider = { flowOf(emptyList()) },
            notificationsFlowProvider = { flowOf(emptyList()) },
        )

        composeRule.setContent {
            ArunBazaarTheme {
                DeliveryDashboardScreen(
                    profile = deliveryProfile,
                    viewModel = vm,
                    onSignOut = {},
                )
            }
        }
        composeRule.waitForIdle()

        // Navigate to nested Completed tab
        composeRule.onNodeWithText("Completed").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("No completed deliveries").assertExists()

        // First Back from nested tab navigates back to root Assigned tab without Toast
        triggerSystemBack()
        assertFalse(composeRule.activity.isFinishing)
        assertEquals(0, ShadowToast.shownToastCount())
        composeRule.onNodeWithText("No active deliveries").assertExists()

        // On root Assigned tab: first press -> Toast, >2s -> resets Toast, <=2s -> exits
        assertDoubleBackWithTimerResetExitsApp()
    }

    @Test
    fun `admin portal requires double back within 2s on root and navigates back from nested tab`() {
        val vm = AdminViewModel(
            adminRepository = AdminRepository(context),
            marketplaceRepository = MarketplaceRepository(context),
            adminUid = adminProfile.uid,
            categoriesFlowProvider = { flowOf(emptyList()) },
            ordersFlowProvider = { flowOf(emptyList()) },
        )

        composeRule.setContent {
            ArunBazaarTheme {
                AdminDashboardScreen(
                    profile = adminProfile,
                    viewModel = vm,
                    onSignOut = {},
                )
            }
        }
        composeRule.waitForIdle()

        // Navigate to nested More tab
        composeRule.onNodeWithTag("nav_admin_more").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Manage Categories").assertExists()

        // First Back from nested tab navigates back to root Overview tab without Toast
        triggerSystemBack()
        assertFalse(composeRule.activity.isFinishing)
        assertEquals(0, ShadowToast.shownToastCount())

        // On root Overview tab: first press -> Toast, >2s -> resets Toast, <=2s -> exits
        assertDoubleBackWithTimerResetExitsApp()
    }
}
