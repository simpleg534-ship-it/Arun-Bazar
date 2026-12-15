package com.example

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import com.example.core.UiState
import com.example.data.AuthRepository
import com.example.data.CloudinaryService
import com.example.data.DeliveryRepository
import com.example.data.MarketplaceRepository
import com.example.data.ShopOwnerRepository
import com.example.model.DeliveryPartner
import com.example.model.Order
import com.example.model.Shop
import com.example.model.UserProfile
import com.example.ui.admin.AdminUsersAndPartnersTab
import com.example.ui.auth.CustomerAuthValidator
import com.example.ui.auth.DeliveryRegistrationScreen
import com.example.ui.delivery.DeliveryDashboardScreen
import com.example.ui.delivery.DeliveryViewModel
import com.example.ui.shop.ShopOwnerViewModel
import com.example.ui.shop.ShopUniqueIdCard
import com.example.ui.theme.ArunBazaarTheme
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.functions.FirebaseFunctions
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ShopIdAndDeliveryRegistrationRobolectricTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }
        ShadowToast.reset()
    }

    @Test
    fun `ShopUniqueIdCard displays permanent Shop ID and Copy ID copies to clipboard with Toast`() {
        val approvedShop = Shop(
            shopId = "ABZ-SHOP-10001",
            ownerId = "owner_1",
            shopName = "Arun Fresh Mart",
            verificationStatus = "VERIFIED",
            shopStatus = "ACTIVE",
        )

        composeRule.setContent {
            ArunBazaarTheme {
                ShopUniqueIdCard(shop = approvedShop, isOpenNow = true)
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("shop_owner_unique_id_text").assertTextEquals("ABZ-SHOP-10001")
        composeRule.onNodeWithTag("copy_shop_id_button").performClick()
        composeRule.waitForIdle()

        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val copied = clipboard.primaryClip?.getItemAt(0)?.text?.toString()
        assertEquals("ABZ-SHOP-10001", copied)
        assertEquals("Shop ID copied successfully", ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun `ShopUniqueIdCard Share ID launches Android native share sheet containing Shop ID`() {
        val approvedShop = Shop(
            shopId = "ABZ-SHOP-10042",
            ownerId = "owner_42",
            shopName = "Himalaya Organics",
            verificationStatus = "VERIFIED",
            shopStatus = "ACTIVE",
        )

        composeRule.setContent {
            ArunBazaarTheme {
                ShopUniqueIdCard(shop = approvedShop, isOpenNow = true)
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("share_shop_id_button").performClick()
        composeRule.waitForIdle()

        val startedIntent = shadowOf(composeRule.activity).nextStartedActivity
        assertNotNull("Expected share chooser Intent", startedIntent)
        assertEquals(Intent.ACTION_CHOOSER, startedIntent.action)
        @Suppress("DEPRECATION")
        val targetIntent = startedIntent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
        assertNotNull("Expected wrapped ACTION_SEND intent", targetIntent)
        assertEquals(Intent.ACTION_SEND, targetIntent?.action)
        assertEquals("text/plain", targetIntent?.type)
        val sharedText = targetIntent?.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
        assertTrue(sharedText.contains("ABZ-SHOP-10042"))
        assertTrue(sharedText.contains("Himalaya Organics"))
    }

    @Test
    fun `DeliveryRegistrationScreen omits Verify button, enforces mandatory Shop ID format, and submits Shop ID text`() {
        var submittedShopId: String? = null
        var submittedName: String? = null

        composeRule.setContent {
            ArunBazaarTheme {
                DeliveryRegistrationScreen(
                    isBusy = false,
                    authError = null,
                    onBack = {},
                    onCreateAccount = { fullName, _, _, _, _, shopId, _, _ ->
                        submittedName = fullName
                        submittedShopId = shopId
                    },
                    onNavigateToLogin = {},
                    onClearFeedback = {},
                )
            }
        }
        composeRule.waitForIdle()

        // Verify button and live verified preview card must NOT exist
        assertEquals(0, composeRule.onAllNodesWithTag("delivery_reg_verify_shop_button").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("delivery_reg_verified_shop_card").fetchSemanticsNodes().size)

        // Fill required personal fields
        composeRule.onNodeWithTag("delivery_reg_name_input").performScrollTo().performTextInput("Ravi Kumar")
        composeRule.onNodeWithTag("delivery_reg_email_input").performScrollTo().performTextInput("ravi@arunbazaar.in")
        composeRule.onNodeWithTag("delivery_reg_phone_input").performScrollTo().performTextInput("9876543210")
        composeRule.onNodeWithTag("delivery_reg_address_input").performScrollTo().performTextInput("12 MG Road, Bengaluru")
        composeRule.onNodeWithTag("delivery_reg_vehicle_input").performScrollTo().performTextInput("Bike")
        composeRule.onNodeWithTag("delivery_reg_password_input").performScrollTo().performTextInput("Partner2026")
        composeRule.onNodeWithTag("delivery_reg_confirm_password_input").performScrollTo().performTextInput("Partner2026")

        // 1. Empty Shop ID blocks submission
        composeRule.onNodeWithTag("delivery_reg_submit_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertNull(submittedShopId)

        // 2. Invalid Shop ID format blocks submission
        composeRule.onNodeWithTag("delivery_reg_shop_id_input").performScrollTo().performTextInput("INVALID-123")
        composeRule.onNodeWithTag("delivery_reg_submit_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertNull(submittedShopId)

        // 3. Valid-format Shop ID (entered lowercase, any ABZ-SHOP-XXXXX) succeeds without live lookup
        composeRule.onNodeWithTag("delivery_reg_shop_id_input").performScrollTo().performTextReplacement("abz-shop-55555")
        composeRule.onNodeWithTag("delivery_reg_submit_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals("Ravi Kumar", submittedName)
        assertEquals("ABZ-SHOP-55555", submittedShopId)
    }

    @Test
    fun `DeliveryDashboardScreen displays Assigned Shop ID on Dashboard, TopAppBar, Profile, and Pending Gate`() {
        val db = FirebaseFirestore.getInstance()
        val auth = FirebaseAuth.getInstance()
        val functions = FirebaseFunctions.getInstance("asia-south1")
        val verifiedPartner = DeliveryPartner(
            partnerId = "dp_1",
            fullName = "Suresh Das",
            phone = "9876543211",
            address = "45 Market Street, Kolkata",
            linkedShopId = "ABZ-SHOP-10001",
            linkedShopDocId = "",
            linkedShopName = "",
            vehicleType = "Scooter",
            verificationStatus = "VERIFIED",
            accountStatus = "ACTIVE",
        )
        val viewModel = DeliveryViewModel(
            deliveryRepository = DeliveryRepository(db, auth, functions),
            marketplaceRepository = MarketplaceRepository(db, auth),
            authRepository = AuthRepository(db = db, auth = auth),
            partnerId = "dp_1",
            partnerFlowProvider = { flowOf(verifiedPartner) },
            assignedOrdersFlowProvider = {
                flowOf(
                    listOf(
                        Order(orderId = "ord_own", shopId = "ABZ-SHOP-10001", customerName = "Customer A", orderStatus = "OUT_FOR_DELIVERY", deliveryPartnerId = "dp_1"),
                        Order(orderId = "ord_other", shopId = "ABZ-SHOP-99999", customerName = "Customer B", orderStatus = "OUT_FOR_DELIVERY", deliveryPartnerId = "dp_1"),
                    )
                )
            },
            notificationsFlowProvider = { flowOf(emptyList()) },
        )

        composeRule.setContent {
            ArunBazaarTheme {
                DeliveryDashboardScreen(
                    profile = UserProfile(uid = "dp_1", fullName = "Suresh Das", phone = "9876543211"),
                    viewModel = viewModel,
                    onSignOut = {},
                )
            }
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("delivery_dashboard_assigned_shop_id").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()

        // TopBar and Dashboard banner show assigned Shop ID even when linkedShopName is blank
        composeRule.onNodeWithTag("delivery_topbar_shop_id").assertTextContains("ABZ-SHOP-10001", substring = true)
        composeRule.onNodeWithTag("delivery_dashboard_assigned_shop_id").assertIsDisplayed()
        composeRule.onNode(
            hasText("Assigned Shop ID: ABZ-SHOP-10001") and hasAnyAncestor(hasTestTag("delivery_dashboard_assigned_shop_id"))
        ).assertIsDisplayed()

        // Cross-shop order ord_other is filtered out; ord_own is displayed
        composeRule.onNodeWithTag("delivery_order_card_ord_own").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("delivery_order_card_ord_other").fetchSemanticsNodes().size)

        // Profile tab displays Assigned Shop ID
        composeRule.onNodeWithText("Profile").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("delivery_profile_assigned_shop_id").assertIsDisplayed()
        composeRule.onNodeWithTag("delivery_profile_assigned_shop_id").assertTextEquals("Assigned Shop ID: ABZ-SHOP-10001")
    }

    @Test
    fun `DeliveryDashboardScreen Pending Gate shows Assigned Shop ID and blocks orders`() {
        val db = FirebaseFirestore.getInstance()
        val auth = FirebaseAuth.getInstance()
        val functions = FirebaseFunctions.getInstance("asia-south1")
        val pendingPartner = DeliveryPartner(
            partnerId = "dp_pending",
            fullName = "Pending Partner",
            phone = "9876543219",
            address = "10 Lake Road",
            linkedShopId = "ABZ-SHOP-10001",
            vehicleType = "Bike",
            verificationStatus = "PENDING_APPROVAL",
            accountStatus = "ACTIVE",
        )
        val viewModel = DeliveryViewModel(
            deliveryRepository = DeliveryRepository(db, auth, functions),
            marketplaceRepository = MarketplaceRepository(db, auth),
            authRepository = AuthRepository(db = db, auth = auth),
            partnerId = "dp_pending",
            partnerFlowProvider = { flowOf(pendingPartner) },
            assignedOrdersFlowProvider = {
                flowOf(listOf(Order(orderId = "ord_1", shopId = "ABZ-SHOP-10001", orderStatus = "OUT_FOR_DELIVERY")))
            },
            notificationsFlowProvider = { flowOf(emptyList()) },
        )

        composeRule.setContent {
            ArunBazaarTheme {
                DeliveryDashboardScreen(
                    profile = UserProfile(uid = "dp_pending", fullName = "Pending Partner", phone = "9876543219"),
                    viewModel = viewModel,
                    onSignOut = {},
                )
            }
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("delivery_gate_assigned_shop_id").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Approval Pending").assertIsDisplayed()
        composeRule.onNodeWithTag("delivery_gate_assigned_shop_id").assertTextEquals("Assigned Shop ID: ABZ-SHOP-10001")
        val ordersState = viewModel.assignedOrders.value as UiState.Success
        assertTrue(ordersState.data.isEmpty())
    }

    @Test
    fun `AdminUsersAndPartnersTab displays partner Shop ID and lets Admin edit and save a new Shop ID`() {
        var updatedPartnerId: String? = null
        var updatedShopId: String? = null
        val partner = DeliveryPartner(
            partnerId = "partner_1",
            fullName = "Suresh Das",
            phone = "9876543211",
            address = "45 Market Street, Kolkata",
            linkedShopId = "ABZ-SHOP-10001",
            linkedShopDocId = "owner_1",
            linkedShopName = "Arun Fresh Mart",
            shopOwnerId = "owner_1",
            vehicleType = "Scooter",
            verificationStatus = "PENDING_APPROVAL",
            accountStatus = "ACTIVE",
        )
        val shops = listOf(
            Shop(shopDocId = "owner_1", shopId = "ABZ-SHOP-10001", ownerId = "owner_1", shopName = "Arun Fresh Mart", verificationStatus = "VERIFIED", shopStatus = "ACTIVE"),
            Shop(shopDocId = "owner_2", shopId = "ABZ-SHOP-10002", ownerId = "owner_2", shopName = "Ziro Organics", verificationStatus = "VERIFIED", shopStatus = "ACTIVE"),
        )
        val users = listOf(
            UserProfile(uid = "owner_1", fullName = "Deepak Kumar", role = "SHOP_OWNER", phone = "9800000001"),
            UserProfile(uid = "owner_2", fullName = "Meera Devi", role = "SHOP_OWNER", phone = "9800000002"),
        )

        composeRule.setContent {
            ArunBazaarTheme {
                AdminUsersAndPartnersTab(
                    users = users,
                    partners = listOf(partner),
                    isBusy = false,
                    onApprovePartner = {},
                    onRejectPartner = {},
                    onToggleAccount = { _, _ -> },
                    shops = shops,
                    onUpdatePartnerShopId = { pid, sid ->
                        updatedPartnerId = pid
                        updatedShopId = sid
                    },
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Delivery Partners (1)").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Suresh Das").assertIsDisplayed()
        composeRule.onNodeWithTag("partner_shop_id_partner_1").assertTextEquals("Assigned Shop ID: ABZ-SHOP-10001")
        composeRule.onNodeWithTag("partner_shop_owner_name_partner_1").assertTextEquals("Shop Owner Name: Deepak Kumar")
        composeRule.onNodeWithTag("edit_partner_shop_id_partner_1").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("admin_edit_partner_shop_id_input").performTextReplacement("abz-shop-10002")
        composeRule.onNodeWithTag("admin_save_partner_shop_id_button").performClick()
        composeRule.waitForIdle()

        assertEquals("partner_1", updatedPartnerId)
        assertEquals("ABZ-SHOP-10002", updatedShopId)
    }

    @Test
    fun `AdminUsersAndPartnersTab updates Shop Owner Name dynamically, handles missing owner gracefully, and keeps Edit Shop ID single-line horizontal`() {
        var usersState by mutableStateOf(
            listOf(
                UserProfile(uid = "owner_1", fullName = "Deepak Kumar", role = "SHOP_OWNER", phone = "9800000001"),
            )
        )
        val partners = listOf(
            DeliveryPartner(
                partnerId = "p_linked",
                fullName = "Del",
                phone = "9863979584",
                address = "Pachin Colony",
                linkedShopId = "ABZ-SHOP-10001",
                linkedShopDocId = "owner_1",
                linkedShopName = "Dk Shop",
                shopOwnerId = "owner_1",
                vehicleType = "Scooter",
                verificationStatus = "PENDING_APPROVAL",
                accountStatus = "ACTIVE",
            ),
            DeliveryPartner(
                partnerId = "p_missing_owner",
                fullName = "Orphan Partner",
                phone = "9863979585",
                address = "Sector 2",
                linkedShopId = "ABZ-SHOP-99999",
                vehicleType = "Bike",
                verificationStatus = "VERIFIED",
                accountStatus = "ACTIVE",
            ),
        )
        val shops = listOf(
            Shop(shopDocId = "owner_1", shopId = "ABZ-SHOP-10001", ownerId = "owner_1", shopName = "Dk Shop", verificationStatus = "VERIFIED", shopStatus = "ACTIVE"),
        )

        composeRule.setContent {
            ArunBazaarTheme {
                Box(modifier = Modifier.width(320.dp)) {
                    AdminUsersAndPartnersTab(
                        users = usersState,
                        partners = partners,
                        isBusy = false,
                        onApprovePartner = {},
                        onRejectPartner = {},
                        onToggleAccount = { _, _ -> },
                        shops = shops,
                        onUpdatePartnerShopId = { _, _ -> },
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Delivery Partners (2)").performClick()
        composeRule.waitForIdle()

        // Linked partner displays real owner name below Assigned Shop ID
        val shopIdBounds = composeRule.onNodeWithTag("partner_shop_id_p_linked").fetchSemanticsNode().boundsInRoot
        val ownerNameNode = composeRule.onNodeWithTag("partner_shop_owner_name_p_linked")
        ownerNameNode.assertTextEquals("Shop Owner Name: Deepak Kumar")
        val ownerNameBounds = ownerNameNode.fetchSemanticsNode().boundsInRoot
        assertTrue("Shop Owner Name should appear below Assigned Shop ID", ownerNameBounds.top >= shopIdBounds.bottom - 1f)

        // Missing shop/owner info falls back cleanly without hardcoded placeholders
        composeRule.onNodeWithTag("partner_shop_owner_name_p_missing_owner").performScrollTo()
        composeRule.onNodeWithTag("partner_shop_owner_name_p_missing_owner").assertTextEquals("Shop Owner Name: Not available")

        // Scroll back to linked pending card and verify Edit Shop ID icon & text stay single-line and horizontal even at 320dp
        composeRule.onNodeWithTag("edit_partner_shop_id_p_linked").performScrollTo()
        composeRule.waitForIdle()
        val editButtonBounds = composeRule.onNodeWithTag("edit_partner_shop_id_p_linked").fetchSemanticsNode().boundsInRoot
        assertTrue("Edit Shop ID button should stay compact single-row height", editButtonBounds.height < 160f)

        val editTextNode = composeRule.onNode(
            hasText("Edit Shop ID") and hasAnyAncestor(hasTestTag("edit_partner_shop_id_p_linked")),
            useUnmergedTree = true,
        )
        val editIconNode = composeRule.onNode(
            hasContentDescription("Edit Shop ID") and hasAnyAncestor(hasTestTag("edit_partner_shop_id_p_linked")),
            useUnmergedTree = true,
        )
        val textLayoutResults = mutableListOf<TextLayoutResult>()
        val getTextLayoutAction = editTextNode.fetchSemanticsNode().config.getOrNull(SemanticsActions.GetTextLayoutResult)
        assertNotNull(getTextLayoutAction)
        getTextLayoutAction?.action?.invoke(textLayoutResults)
        assertTrue("Expected text layout result for Edit Shop ID", textLayoutResults.isNotEmpty())
        assertEquals("Edit Shop ID text must not wrap vertically", 1, textLayoutResults.first().lineCount)

        val iconBounds = editIconNode.fetchSemanticsNode().boundsInRoot
        val textBounds = editTextNode.fetchSemanticsNode().boundsInRoot
        assertTrue("Edit icon must sit to the left of Edit Shop ID text", iconBounds.right <= textBounds.left + 1f)
        val iconCenterY = (iconBounds.top + iconBounds.bottom) / 2f
        val textCenterY = (textBounds.top + textBounds.bottom) / 2f
        assertTrue("Edit icon and Edit Shop ID text must be horizontally aligned", kotlin.math.abs(iconCenterY - textCenterY) < 12f)

        // Updating shop owner profile name automatically updates the displayed Shop Owner Name
        usersState = listOf(
            UserProfile(uid = "owner_1", fullName = "Deepak Sharma", role = "SHOP_OWNER", phone = "9800000001"),
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("partner_shop_owner_name_p_linked").assertTextEquals("Shop Owner Name: Deepak Sharma")
    }

    @Test
    fun `ShopOwnerViewModel rejects order processing when shop is not VERIFIED and ACTIVE`() {
        val db = FirebaseFirestore.getInstance()
        val auth = FirebaseAuth.getInstance()
        val functions = FirebaseFunctions.getInstance("asia-south1")
        val pendingShop = Shop(
            shopDocId = "owner_pending",
            ownerId = "owner_pending",
            shopId = "",
            shopName = "Pending Mart",
            verificationStatus = "PENDING_APPROVAL",
            shopStatus = "ACTIVE",
        )
        val viewModel = ShopOwnerViewModel(
            shopOwnerRepository = ShopOwnerRepository(db, auth, functions),
            marketplaceRepository = MarketplaceRepository(db, auth),
            authRepository = AuthRepository(db = db, auth = auth),
            cloudinaryService = CloudinaryService(context),
            ownerId = "owner_pending",
            shopFlowProvider = { flowOf(pendingShop) },
            productsFlowProvider = { flowOf(emptyList()) },
            ordersFlowProvider = { flowOf(emptyList()) },
            notificationsFlowProvider = { flowOf(emptyList()) },
            categoriesFlowProvider = { flowOf(emptyList()) },
        )

        composeRule.setContent {
            ArunBazaarTheme {
                val state by viewModel.shopState.collectAsStateWithLifecycle()
                assertNotNull(state)
            }
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            viewModel.shopState.value is UiState.Success
        }

        assertTrue(viewModel.deliveryPartners.value.isEmpty())
        viewModel.updateOrderStatus("ord_1", "OUT_FOR_DELIVERY", "dp_1")
        assertTrue(viewModel.statusMessage.value.orEmpty().contains("Only verified, active shops", ignoreCase = true))
        assertNull(CustomerAuthValidator.validateShopOwnerUniqueId("ABZ-SHOP-10001"))
    }
}
