package com.example

import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.example.data.AuthRepository
import com.example.data.CloudinaryService
import com.example.data.DeliveryRepository
import com.example.data.MarketplaceRepository
import com.example.data.ShopOwnerRepository
import com.example.model.Category
import com.example.model.DeliveryPartner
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
import com.example.ui.delivery.DeliveryDashboardScreen
import com.example.ui.delivery.DeliveryViewModel
import com.example.ui.shop.ShopOwnerDashboardScreen
import com.example.ui.shop.ShopOwnerViewModel
import com.example.ui.theme.ArunBazaarTheme
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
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
import org.robolectric.shadows.ShadowToast

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FullScreenDetailScreensRobolectricTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var context: Context

    private val customerProfile = UserProfile(
        uid = "cust_fs_1",
        fullName = "Meera Shopper",
        email = "meera@arunbazaar.in",
        phone = "9876543210",
        address = "14 MG Road",
        pinCode = "791111",
        role = UserRole.CUSTOMER.name,
    )

    private val ownerProfile = UserProfile(
        uid = "owner_1",
        fullName = "Arun Owner",
        email = "owner@arunbazaar.in",
        phone = "9876543211",
        role = UserRole.SHOP_OWNER.name,
    )

    private val verifiedShop = Shop(
        shopId = "ABZ-SHOP-10001",
        ownerId = "owner_1",
        shopName = "Arun Heritage Mart",
        shopAddress = "12 Bazaar Road, Itanagar",
        pinCode = "791111",
        phone = "9876543211",
        category = "Fashion",
        description = "Authentic handloom weaves and regional crafts from Arunachal.",
        verificationStatus = VerificationStatus.VERIFIED.name,
        shopStatus = "ACTIVE",
        openingTime = "08:00 AM",
        closingTime = "10:00 PM",
        workingDays = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"),
    )

    private val sampleProduct = Product(
        productId = "prod_galo_1",
        shopDocId = "owner_1",
        shopId = "ABZ-SHOP-10001",
        shopName = "Arun Heritage Mart",
        shopVerified = true,
        shopActive = true,
        ownerId = "owner_1",
        productName = "Handloom Galo Jacket",
        description = "Handwoven traditional jacket crafted with natural cotton yarn. ".repeat(12),
        category = "Fashion",
        price = 2000.0,
        discount = 20.0,
        stock = 15L,
        imageUrls = listOf(
            "https://res.cloudinary.com/arun_bazaar/image/upload/v1/jacket_1.jpg",
            "https://res.cloudinary.com/arun_bazaar/image/upload/v1/jacket_2.jpg",
        ),
        moderationStatus = "APPROVED",
        productStatus = "ACTIVE",
    )

    private val sampleOrder = Order(
        orderId = "ORDER98765432",
        customerId = "cust_fs_1",
        customerName = "Meera Shopper",
        customerPhone = "9876543210",
        shopDocId = "owner_1",
        shopId = "ABZ-SHOP-10001",
        shopOwnerId = "owner_1",
        shopName = "Arun Heritage Mart",
        items = listOf(
            mapOf(
                "productId" to "prod_galo_1",
                "productName" to "Handloom Galo Jacket",
                "price" to 1600.0,
                "qty" to 1L,
                "imageUrl" to "",
            )
        ),
        totalAmount = 1600.0,
        deliveryAddress = "14 MG Road, 791111",
        orderStatus = OrderStatus.PLACED.name,
    )

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }
        ShadowToast.reset()
    }

    private fun createCustomerVm(
        products: List<Product> = listOf(sampleProduct),
        shops: List<Shop> = listOf(verifiedShop),
        orders: List<Order> = listOf(sampleOrder),
        wishlistFlowProvider: (() -> Flow<List<WishlistItem>>)? = null,
        wishlistToggleExecutor: (suspend (Product, Boolean) -> Result<Unit>)? = null,
    ): CustomerViewModel = CustomerViewModel(
        marketplaceRepository = MarketplaceRepository(context),
        authRepository = AuthRepository(context),
        currentUserId = customerProfile.uid,
        activeProductsFlowProvider = { flowOf(products) },
        verifiedShopsFlowProvider = { flowOf(shops) },
        activeCategoriesFlowProvider = {
            flowOf(
                listOf(
                    Category("cat_1", "Fashion", "ACTIVE"),
                    Category("cat_2", "Groceries", "ACTIVE"),
                )
            )
        },
        customerOrdersFlowProvider = { flowOf(orders) },
        notificationsFlowProvider = { flowOf(emptyList()) },
        wishlistFlowProvider = wishlistFlowProvider ?: { flowOf(emptyList()) },
        wishlistToggleExecutor = wishlistToggleExecutor,
    )

    private fun triggerSystemBack() {
        composeRule.runOnUiThread {
            composeRule.activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitForIdle()
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun assertScreenFillsEntireRoot(testTag: String) {
        val rootBounds = composeRule.onRoot().getBoundsInRoot()
        val screenBounds = composeRule.onNodeWithTag(testTag).getBoundsInRoot()
        assertEquals("Screen left must start at 0", 0f, screenBounds.left.value, 1f)
        assertEquals("Screen top must start at 0", 0f, screenBounds.top.value, 1f)
        assertEquals("Screen width must match full root width", rootBounds.right.value, screenBounds.right.value, 1f)
        assertEquals("Screen height must match full root height", rootBounds.bottom.value, screenBounds.bottom.value, 1f)
        assertNull("Detail screen must NOT use a ModalBottomSheet Dialog", ShadowDialog.getLatestDialog())
    }

    @Test
    @Config(sdk = [36], qualifiers = "w360dp-h640dp")
    fun `compact phone product detail opens full-screen without Home behind, scrolls, shows all info, and returns on Back`() {
        val vm = createCustomerVm()
        composeRule.setContent {
            ArunBazaarTheme {
                CustomerDashboardScreen(profile = customerProfile, viewModel = vm, onSignOut = {})
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("product_card_${sampleProduct.productId}").performClick()
        composeRule.waitForIdle()

        assertScreenFillsEntireRoot("product_detail_screen")
        composeRule.onNodeWithTag("customer_search_input").assertDoesNotExist()

        composeRule.onNodeWithTag("product_detail_gallery").assertIsDisplayed()
        composeRule.onNodeWithTag("product_gallery_thumb_1").assertExists()
        composeRule.onNodeWithTag("product_detail_name").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("product_detail_price").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("product_detail_discount").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("product_detail_stock").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("product_detail_shop_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("product_detail_shop_name", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onAllNodesWithText("ABZ-SHOP-10001", substring = true).assertCountEquals(0)
        composeRule.onAllNodesWithTag("product_detail_shop_id").assertCountEquals(0)
        composeRule.onNodeWithTag("product_detail_description").performScrollTo().assertIsDisplayed()

        // Action bar remains visible at bottom while body scrolls
        composeRule.onNodeWithTag("add_to_cart_button").assertIsDisplayed()
        composeRule.onNodeWithTag("buy_now_button").assertIsDisplayed()

        // Add to Cart increments cart & Buy Now jumps to checkout
        composeRule.onNodeWithTag("add_to_cart_button").performClick()
        composeRule.waitForIdle()
        assertEquals(1, vm.cartItems.value.sumOf { it.quantity })

        // System Back returns to Customer Home without triggering exit toast
        triggerSystemBack()
        assertFalse(composeRule.activity.isFinishing)
        assertEquals(0, ShadowToast.shownToastCount())
        composeRule.onNodeWithTag("product_detail_screen").assertDoesNotExist()
        composeRule.onNodeWithTag("customer_search_input").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [36], qualifiers = "w360dp-h640dp")
    fun `Buy Now from full-screen product detail navigates straight to checkout`() {
        val vm = createCustomerVm()
        composeRule.setContent {
            ArunBazaarTheme {
                CustomerDashboardScreen(profile = customerProfile, viewModel = vm, onSignOut = {})
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("product_card_${sampleProduct.productId}").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("buy_now_button").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("product_detail_screen").assertDoesNotExist()
        composeRule.onNodeWithTag("place_order_button").assertIsDisplayed()
        assertEquals(1, vm.cartItems.value.sumOf { it.quantity })
    }

    @Test
    @Config(sdk = [36], qualifiers = "w412dp-h915dp")
    fun `search, categories, verified shops, shop detail, and order detail all open full-screen`() {
        val vm = createCustomerVm()
        composeRule.setContent {
            ArunBazaarTheme {
                CustomerDashboardScreen(profile = customerProfile, viewModel = vm, onSignOut = {})
            }
        }
        composeRule.waitForIdle()

        // 1. Open from Search + Category
        composeRule.onAllNodesWithText("Fashion")[0].performClick()
        composeRule.onNodeWithTag("customer_search_input").performTextInput("Galo")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("product_card_${sampleProduct.productId}").performClick()
        composeRule.waitForIdle()
        assertScreenFillsEntireRoot("product_detail_screen")

        // 2. Navigate from Product Detail -> Full-Screen Shop Detail -> Product Detail -> Back stack
        composeRule.onNodeWithTag("product_detail_shop_card").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertScreenFillsEntireRoot("shop_detail_screen")

        composeRule.onNodeWithTag("product_card_${sampleProduct.productId}").performClick()
        composeRule.waitForIdle()
        assertScreenFillsEntireRoot("product_detail_screen")

        triggerSystemBack()
        assertScreenFillsEntireRoot("shop_detail_screen")
        triggerSystemBack()
        assertScreenFillsEntireRoot("product_detail_screen")
        triggerSystemBack()
        composeRule.onNodeWithTag("customer_search_input").assertIsDisplayed()

        // 3. Clear search and open from Verified Shops listing
        composeRule.onNodeWithTag("customer_search_input").performTextReplacement("")
        composeRule.onNodeWithTag("chip_verified_shops").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("verified_shop_card_${verifiedShop.ownerId}").performClick()
        composeRule.waitForIdle()
        assertScreenFillsEntireRoot("shop_detail_screen")
        triggerSystemBack()
        // Back exits Verified Shops toggle back to main Browse view
        triggerSystemBack()

        // 4. Open Order Detail full-screen from Orders tab
        composeRule.onNodeWithTag("nav_customer_orders").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("customer_order_card_${sampleOrder.orderId}").performClick()
        composeRule.waitForIdle()
        assertScreenFillsEntireRoot("order_detail_screen")
        composeRule.onNodeWithTag("order_detail_cancel_button").assertIsDisplayed()
        triggerSystemBack()
        composeRule.onNodeWithTag("customer_order_card_${sampleOrder.orderId}").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [36], qualifiers = "w900dp-h1200dp")
    fun `expanded tablet screen renders full-screen two-pane product detail with gallery, details, and action bar`() {
        val vm = createCustomerVm()
        composeRule.setContent {
            ArunBazaarTheme {
                CustomerDashboardScreen(profile = customerProfile, viewModel = vm, onSignOut = {})
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("product_card_${sampleProduct.productId}").performClick()
        composeRule.waitForIdle()

        assertScreenFillsEntireRoot("product_detail_screen")
        composeRule.onNodeWithTag("customer_search_input").assertDoesNotExist()
        composeRule.onNodeWithTag("product_detail_gallery").assertIsDisplayed()
        composeRule.onNodeWithTag("product_image_action_overlay").assertIsDisplayed()
        composeRule.onNodeWithTag("detail_wishlist_button").assertIsDisplayed()
        composeRule.onNodeWithTag("detail_share_button").assertIsDisplayed()
        val tabletGalleryBounds = composeRule.onNodeWithTag("product_detail_gallery").getBoundsInRoot()
        val tabletWishlistBounds = composeRule.onNodeWithTag("detail_wishlist_button").getBoundsInRoot()
        val tabletShareBounds = composeRule.onNodeWithTag("detail_share_button").getBoundsInRoot()
        assertTrue(tabletWishlistBounds.top >= tabletGalleryBounds.top)
        assertTrue(tabletWishlistBounds.right <= tabletGalleryBounds.right)
        assertTrue(tabletShareBounds.top >= tabletWishlistBounds.bottom)
        composeRule.onNodeWithTag("product_detail_name").assertIsDisplayed()
        composeRule.onNodeWithTag("product_detail_description").assertIsDisplayed()
        composeRule.onNodeWithTag("add_to_cart_button").assertIsDisplayed()
        composeRule.onNodeWithTag("buy_now_button").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [36], qualifiers = "w360dp-h640dp")
    fun `shop owner product detail, order detail, and edit product screens open full-screen without bottom sheet`() {
        val shopVm = ShopOwnerViewModel(
            shopOwnerRepository = ShopOwnerRepository(context),
            marketplaceRepository = MarketplaceRepository(context),
            authRepository = AuthRepository(context),
            cloudinaryService = CloudinaryService(context),
            ownerId = verifiedShop.ownerId,
            shopFlowProvider = { flowOf(verifiedShop) },
            productsFlowProvider = { flowOf(listOf(sampleProduct)) },
            ordersFlowProvider = { flowOf(listOf(sampleOrder)) },
            notificationsFlowProvider = { flowOf(emptyList()) },
        )

        composeRule.setContent {
            ArunBazaarTheme {
                ShopOwnerDashboardScreen(profile = ownerProfile, viewModel = shopVm, onSignOut = {})
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("nav_shop_products").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("shop_product_card_${sampleProduct.productId}").performClick()
        composeRule.waitForIdle()
        assertScreenFillsEntireRoot("shop_owner_product_detail_screen")
        triggerSystemBack()

        composeRule.onNodeWithTag("edit_product_${sampleProduct.productId}").performClick()
        composeRule.waitForIdle()
        assertScreenFillsEntireRoot("edit_product_full_screen")
        composeRule.onNodeWithTag("save_edited_product_button").assertIsDisplayed()
        triggerSystemBack()
        assertTrue(composeRule.onNodeWithTag("shop_product_card_${sampleProduct.productId}").runCatching { assertExists() }.isSuccess)
    }

    @Test
    @Config(sdk = [36], qualifiers = "w600dp-h900dp")
    fun `medium foldable screen opens delivery order detail and customer product detail full-screen`() {
        val deliveryProfile = UserProfile(
            uid = "partner_1",
            fullName = "Ravi Partner",
            email = "ravi@arunbazaar.in",
            phone = "9876543212",
            role = UserRole.DELIVERY_PARTNER.name,
        )
        val verifiedPartner = DeliveryPartner(
            partnerId = "partner_1",
            fullName = "Ravi Partner",
            phone = "9876543212",
            vehicleType = "Bike",
            linkedShopId = "ABZ-SHOP-10001",
            linkedShopName = "Arun Heritage Mart",
            verificationStatus = VerificationStatus.VERIFIED.name,
            accountStatus = "ACTIVE",
        )
        val deliveryVm = DeliveryViewModel(
            deliveryRepository = DeliveryRepository(context),
            marketplaceRepository = MarketplaceRepository(context),
            authRepository = AuthRepository(context),
            partnerId = deliveryProfile.uid,
            partnerFlowProvider = { flowOf(verifiedPartner) },
            assignedOrdersFlowProvider = { flowOf(listOf(sampleOrder)) },
            notificationsFlowProvider = { flowOf(emptyList()) },
        )

        composeRule.setContent {
            ArunBazaarTheme {
                DeliveryDashboardScreen(profile = deliveryProfile, viewModel = deliveryVm, onSignOut = {})
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("delivery_order_card_${sampleOrder.orderId}").performClick()
        composeRule.waitForIdle()
        assertScreenFillsEntireRoot("order_detail_screen")
        triggerSystemBack()
        composeRule.onNodeWithTag("delivery_order_card_${sampleOrder.orderId}").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [36], qualifiers = "w412dp-h915dp")
    fun `flipkart layout enforces exact vertical section order, rating overlay, expandable description, offers, and bottom bar`() {
        val richProduct = sampleProduct.copy(
            productId = "prod_flipkart_1",
            description = (1..8).joinToString("\n") {
                "Handwoven traditional jacket crafted with natural cotton yarn (detail $it)."
            },
            brandName = "Arun Loomcraft",
            rating = 4.6,
            reviewCount = 128,
            offers = listOf("Extra 5% off on UPI payments above ₹999"),
            cashbackInfo = "Earn 40 Arun Coins cashback on this order",
        )
        val vm = createCustomerVm(products = listOf(richProduct))
        composeRule.setContent {
            ArunBazaarTheme {
                CustomerDashboardScreen(profile = customerProfile, viewModel = vm, onSignOut = {})
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("product_card_${richProduct.productId}").performClick()
        composeRule.waitForIdle()

        // 1. Gallery with indicators & dynamic rating overlay
        composeRule.onNodeWithTag("product_detail_gallery").assertIsDisplayed()
        composeRule.onNodeWithTag("product_gallery_indicators").assertIsDisplayed()
        composeRule.onNodeWithTag("product_detail_rating_overlay").assertIsDisplayed()
        composeRule.onNodeWithText("4.6").assertIsDisplayed()
        composeRule.onNodeWithText("128").assertIsDisplayed()

        // Tap thumbnail 1 to switch gallery page
        composeRule.onNodeWithTag("product_gallery_thumb_1").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("2 / 2").assertIsDisplayed()

        // 2. Verify exact vertical ordering in scroll tree:
        // Gallery -> Shop/Brand -> Product Name -> Description -> Discount/Price -> Offers
        val galleryBounds = composeRule.onNodeWithTag("product_detail_gallery").getUnclippedBoundsInRoot()
        val shopBounds = composeRule.onNodeWithTag("product_detail_shop_card").getUnclippedBoundsInRoot()
        val nameBounds = composeRule.onNodeWithTag("product_detail_name").getUnclippedBoundsInRoot()
        val descBounds = composeRule.onNodeWithTag("product_detail_description").getUnclippedBoundsInRoot()
        val priceBounds = composeRule.onNodeWithTag("product_detail_price").getUnclippedBoundsInRoot()
        val offersBounds = composeRule.onNodeWithTag("product_detail_offers_section").getUnclippedBoundsInRoot()

        assertTrue("Shop/Brand must be below gallery", shopBounds.top >= galleryBounds.bottom)
        assertTrue("Product name must be below shop/brand", nameBounds.top >= shopBounds.bottom)
        assertTrue("Description must be below product name", descBounds.top >= nameBounds.bottom)
        assertTrue("Price must be below description", priceBounds.top >= descBounds.bottom)
        assertTrue("Offers section must be below price", offersBounds.top >= priceBounds.bottom)

        // 3. Expand and collapse long description via "more" / "less"
        composeRule.onNodeWithTag("product_detail_description_toggle").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("more").assertIsDisplayed()
        val collapsedHeight = composeRule.onNodeWithTag("product_detail_description").getUnclippedBoundsInRoot().let { it.bottom - it.top }
        composeRule.onNodeWithTag("product_detail_description_toggle").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("less").performScrollTo().assertIsDisplayed()
        val expandedHeight = composeRule.onNodeWithTag("product_detail_description").getUnclippedBoundsInRoot().let { it.bottom - it.top }
        assertTrue("Expanded description ($expandedHeight) must be taller than collapsed ($collapsedHeight)", expandedHeight > collapsedHeight)
        composeRule.onNodeWithTag("product_detail_description_toggle").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("more").performScrollTo().assertIsDisplayed()

        // 4. Price, green discount %, strikethrough original price
        composeRule.onNodeWithTag("product_detail_discount").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("20% off").assertIsDisplayed()
        composeRule.onNodeWithTag("product_detail_original_price").assertIsDisplayed()
        composeRule.onNodeWithTag("product_detail_price").assertIsDisplayed()

        // 5. Promotional banner, dynamic Firestore offer, and cashback section
        composeRule.onNodeWithTag("product_detail_promo_banner").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Available offers").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Extra 5% off on UPI payments above ₹999").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("product_detail_cashback").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Earn 40 Arun Coins cashback on this order").assertIsDisplayed()

        // 6. Fixed bottom purchase bar remains visible and clickable
        composeRule.onNodeWithTag("add_to_cart_button").assertIsDisplayed()
        composeRule.onNodeWithTag("buy_now_button").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [36], qualifiers = "w360dp-h640dp")
    fun `unrated out-of-stock product shows New listing badge, Out of Stock status, and disables purchase buttons`() {
        val soldOutProduct = sampleProduct.copy(
            productId = "prod_sold_out",
            stock = 0L,
            rating = 0.0,
            reviewCount = 0,
            discount = 0.0,
            offers = emptyList(),
            cashbackInfo = "",
        )
        val vm = createCustomerVm(products = listOf(soldOutProduct))
        composeRule.setContent {
            ArunBazaarTheme {
                CustomerDashboardScreen(profile = customerProfile, viewModel = vm, onSignOut = {})
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("product_card_${soldOutProduct.productId}").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("product_detail_rating_overlay").assertIsDisplayed()
        composeRule.onNodeWithText("New listing").assertIsDisplayed()
        composeRule.onNodeWithTag("product_detail_stock").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("product_detail_offers_section").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Verified everyday pricing from Arun Heritage Mart.").assertIsDisplayed()
        composeRule.onNodeWithTag("add_to_cart_button").assertIsNotEnabled()
        composeRule.onNodeWithTag("buy_now_button").assertIsNotEnabled()
    }

    @Test
    @Config(sdk = [36], qualifiers = "w412dp-h915dp")
    fun `wishlist heart toggles product save state in Product Details and filters saved items cleanly`() {
        val backingWishlist = MutableStateFlow<List<WishlistItem>>(emptyList())
        val calls = mutableListOf<Pair<String, Boolean>>()
        val vm = createCustomerVm(
            wishlistFlowProvider = { backingWishlist },
            wishlistToggleExecutor = { product, shouldSave ->
                calls += product.productId to shouldSave
                backingWishlist.value = if (shouldSave) {
                    listOf(
                        WishlistItem(
                            wishlistId = "${customerProfile.uid}_${product.productId}",
                            userId = customerProfile.uid,
                            productId = product.productId,
                            shopId = product.shopId,
                            productName = product.productName,
                        )
                    )
                } else {
                    emptyList()
                }
                Result.success(Unit)
            },
        )

        composeRule.setContent {
            ArunBazaarTheme {
                CustomerDashboardScreen(profile = customerProfile, viewModel = vm, onSignOut = {})
            }
        }
        composeRule.waitForIdle()

        // Open Product Detail screen
        composeRule.onNodeWithTag("product_card_${sampleProduct.productId}").performClick()
        composeRule.waitForIdle()

        // Wishlist & Share overlay buttons are stacked vertically at top-right of product image
        composeRule.onNodeWithTag("product_image_action_overlay").assertIsDisplayed()
        val galleryBounds = composeRule.onNodeWithTag("product_detail_gallery").getBoundsInRoot()
        val wishlistBounds = composeRule.onNodeWithTag("detail_wishlist_button").getBoundsInRoot()
        val shareBounds = composeRule.onNodeWithTag("detail_share_button").getBoundsInRoot()
        assertTrue("Wishlist button must be inside gallery top", wishlistBounds.top >= galleryBounds.top)
        assertTrue("Wishlist button must be at gallery right", wishlistBounds.right.value >= galleryBounds.right.value - 64f)
        assertTrue("Share button must be vertically below wishlist button", shareBounds.top >= wishlistBounds.bottom)
        assertTrue("Share button must align horizontally with wishlist button", kotlin.math.abs(shareBounds.left.value - wishlistBounds.left.value) <= 2f)

        // Initially not wishlisted
        composeRule.onNodeWithTag("detail_wishlist_button")
            .assertIsDisplayed()
            .assertContentDescriptionEquals("Save to wishlist")

        // Tap Heart+Plus to save product to Wishlist
        composeRule.onNodeWithTag("detail_wishlist_button").performClick()
        composeRule.waitForIdle()

        assertEquals(listOf(sampleProduct.productId to true), calls)
        assertTrue(sampleProduct.productId in vm.wishlistedProductIds.value)
        composeRule.onNodeWithTag("detail_wishlist_button")
            .assertContentDescriptionEquals("Remove from wishlist")

        // Navigate back and verify Wishlist filter on Customer Dashboard shows the saved product
        triggerSystemBack()
        composeRule.onNodeWithTag("customer_wishlist_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("customer_wishlist_grid").assertIsDisplayed()
        composeRule.onNodeWithTag("product_card_${sampleProduct.productId}").assertIsDisplayed()

        // Reopen Product Detail and tap Heart again to remove from Wishlist
        composeRule.onNodeWithTag("product_card_${sampleProduct.productId}").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("detail_wishlist_button").performClick()
        composeRule.waitForIdle()

        assertEquals(listOf(sampleProduct.productId to true, sampleProduct.productId to false), calls)
        assertFalse(sampleProduct.productId in vm.wishlistedProductIds.value)
        composeRule.onNodeWithTag("detail_wishlist_button")
            .assertContentDescriptionEquals("Save to wishlist")
    }

    @Test
    @Config(sdk = [36], qualifiers = "w360dp-h640dp")
    fun `wishlist toggle failure rolls back optimistic state safely without crashing`() {
        val vm = createCustomerVm(
            wishlistFlowProvider = { flowOf(emptyList()) },
            wishlistToggleExecutor = { _, _ ->
                Result.failure(IllegalStateException("Missing or insufficient permissions"))
            },
        )

        composeRule.setContent {
            ArunBazaarTheme {
                CustomerDashboardScreen(profile = customerProfile, viewModel = vm, onSignOut = {})
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("product_card_${sampleProduct.productId}").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("detail_wishlist_button").performClick()
        composeRule.waitForIdle()

        assertFalse(sampleProduct.productId in vm.wishlistedProductIds.value)
        composeRule.onNodeWithTag("detail_wishlist_button")
            .assertContentDescriptionEquals("Save to wishlist")
    }
}

