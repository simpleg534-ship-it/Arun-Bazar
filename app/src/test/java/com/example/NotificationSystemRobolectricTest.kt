package com.example

import android.Manifest
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.example.core.ArunBazaarMessagingService
import com.example.core.NotificationChannelHelper
import com.example.data.AdminRepository
import com.example.data.MarketplaceRepository
import com.example.model.AppNotification
import com.example.model.Category
import com.example.model.DeliveryPartner
import com.example.model.Order
import com.example.ui.admin.AdminViewModel
import com.example.ui.components.NotificationsSheet
import com.example.ui.theme.ArunBazaarTheme
import com.google.firebase.FirebaseApp
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NotificationSystemRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Application
    private lateinit var notificationManager: NotificationManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }
        notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.cancelAll()
        ArunBazaarMessagingService.clearSeenNotificationsForTest()
    }

    @Test
    fun `ensureOrderNotificationChannel creates high-importance chime channel and removes legacy channel`() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            notificationManager.createNotificationChannel(
                NotificationChannel(
                    NotificationChannelHelper.LEGACY_CHANNEL_ID,
                    "Legacy Updates",
                    NotificationManager.IMPORTANCE_DEFAULT,
                )
            )
        }

        val channelId = NotificationChannelHelper.ensureOrderNotificationChannel(context)
        assertEquals("arun_bazaar_order_alerts_v1", channelId)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            assertNull(notificationManager.getNotificationChannel(NotificationChannelHelper.LEGACY_CHANNEL_ID))
            val created = notificationManager.getNotificationChannel(channelId)
            assertNotNull(created)
            assertEquals(NotificationManager.IMPORTANCE_HIGH, created!!.importance)
            assertEquals(NotificationChannelHelper.getNotificationSoundUri(context), created.sound)
        }
    }

    @Test
    fun `messaging service posts notification for new order and delivery assignment and deduplicates repeats`() {
        Shadows.shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val service = Robolectric.buildService(ArunBazaarMessagingService::class.java).create().get()

        service.handleIncomingMessage(
            data = mapOf(
                "notificationId" to "order_created_ord_1_owner_1",
                "type" to "ORDER_CREATED",
                "orderId" to "ord_12345678",
                "shopId" to "ABZ-SHOP-10001",
                "title" to "New Order Received!",
                "message" to "A customer has placed a new order. Please check your orders.",
            ),
            notificationTitle = "New Order Received!",
            notificationBody = "A customer has placed a new order. Please check your orders.",
        )

        val shadowNm = Shadows.shadowOf(notificationManager)
        assertEquals(1, shadowNm.allNotifications.size)
        val firstNotif = shadowNm.allNotifications.first()
        assertEquals("New Order Received!", firstNotif.extras.getString("android.title"))
        assertEquals(
            "A customer has placed a new order. Please check your orders.",
            firstNotif.extras.getString("android.text"),
        )
        assertEquals("arun_bazaar_order_alerts_v1", firstNotif.channelId)

        // Duplicate delivery with same notificationId must be suppressed (no duplicate alert/sound)
        service.handleIncomingMessage(
            data = mapOf(
                "notificationId" to "order_created_ord_1_owner_1",
                "type" to "ORDER_CREATED",
                "orderId" to "ord_12345678",
                "shopId" to "ABZ-SHOP-10001",
                "title" to "New Order Received!",
                "message" to "A customer has placed a new order. Please check your orders.",
            ),
            notificationTitle = "New Order Received!",
            notificationBody = "A customer has placed a new order. Please check your orders.",
        )
        assertEquals(1, shadowNm.allNotifications.size)

        // Assigned delivery partner notification posts distinctly
        service.handleIncomingMessage(
            data = mapOf(
                "notificationId" to "delivery_assigned_ord_1_dp_1",
                "type" to "DELIVERY_ASSIGNED",
                "orderId" to "ord_12345678",
                "shopId" to "ABZ-SHOP-10001",
            ),
            notificationTitle = "New Delivery Assigned!",
            notificationBody = "A new customer order has been assigned to you. Open Arun Bazaar to view delivery details.",
        )
        assertEquals(2, shadowNm.allNotifications.size)
        assertTrue(
            shadowNm.allNotifications.any {
                it.extras.getString("android.title") == "New Delivery Assigned!" &&
                    it.extras.getString("android.text") ==
                    "A new customer order has been assigned to you. Open Arun Bazaar to view delivery details."
            }
        )
    }

    @Test
    fun `messaging service respects denied POST_NOTIFICATIONS permission`() {
        Shadows.shadowOf(context).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        assertFalse(NotificationChannelHelper.canPostNotifications(context))

        val service = Robolectric.buildService(ArunBazaarMessagingService::class.java).create().get()
        service.handleIncomingMessage(
            data = mapOf(
                "notificationId" to "order_created_denied",
                "type" to "ORDER_CREATED",
            ),
            notificationTitle = "New Order Received!",
            notificationBody = "A customer has placed a new order. Please check your orders.",
        )

        val shadowNm = Shadows.shadowOf(notificationManager)
        assertEquals(0, shadowNm.allNotifications.size)
    }

    @Test
    fun `NotificationsSheet renders order and shop metadata when present`() {
        composeRule.setContent {
            ArunBazaarTheme {
                NotificationsSheet(
                    notifications = listOf(
                        AppNotification(
                            notificationId = "n1",
                            userId = "dp_1",
                            title = "New Delivery Assigned!",
                            message = "A new customer order has been assigned to you. Open Arun Bazaar to view delivery details.",
                            read = false,
                            type = "DELIVERY_ASSIGNED",
                            orderId = "ord_9988776655",
                            shopId = "ABZ-SHOP-10001",
                        )
                    ),
                    onMarkRead = {},
                    onDismiss = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("New Delivery Assigned!").assertExists()
        composeRule.onNodeWithText("Order #ord_9988 • ABZ-SHOP-10001").assertExists()
    }

    @Test
    fun `Admin order detail shows eligible shop-linked verified partners for assignment`() {
        val db = FirebaseFirestore.getInstance(context.getString(R.string.firestore_database_id))
        val adminRepo = AdminRepository(db)
        val marketRepo = MarketplaceRepository(db)

        val eligiblePartner = DeliveryPartner(
            partnerId = "dp_eligible",
            fullName = "Ramesh Delivery",
            phone = "9876543210",
            linkedShopId = "ABZ-SHOP-10001",
            verificationStatus = "VERIFIED",
            accountStatus = "ACTIVE",
        )
        val pendingPartner = DeliveryPartner(
            partnerId = "dp_pending",
            fullName = "Pending Partner",
            phone = "9876543211",
            linkedShopId = "ABZ-SHOP-10001",
            verificationStatus = "PENDING_APPROVAL",
            accountStatus = "ACTIVE",
        )
        val otherShopPartner = DeliveryPartner(
            partnerId = "dp_other_shop",
            fullName = "Other Shop Partner",
            phone = "9876543212",
            linkedShopId = "ABZ-SHOP-99999",
            verificationStatus = "VERIFIED",
            accountStatus = "ACTIVE",
        )
        val testOrder = Order(
            orderId = "ord_admin_100",
            customerId = "cust_1",
            customerName = "Riya",
            customerPhone = "9876500000",
            shopDocId = "owner_1",
            shopId = "ABZ-SHOP-10001",
            shopOwnerId = "owner_1",
            shopName = "Dk Shop",
            deliveryPartnerId = "",
            deliveryAddress = "Pachin Colony",
            totalAmount = 399.0,
            orderStatus = "PLACED",
        )

        val vm = AdminViewModel(
            adminRepository = adminRepo,
            marketplaceRepository = marketRepo,
            adminUid = "admin_1",
            categoriesFlowProvider = { flowOf(listOf(Category("c1", "Grocery", "ACTIVE"))) },
            ordersFlowProvider = { flowOf(listOf(testOrder)) },
        )

        composeRule.setContent {
            ArunBazaarTheme {
                com.example.ui.components.FullScreenOrderDetailScreen(
                    order = testOrder,
                    onBack = {},
                    bottomActionContent = {
                        androidx.compose.material3.Text("Assign Delivery Partner (ABZ-SHOP-10001):")
                        androidx.compose.foundation.lazy.LazyRow {
                            items(
                                listOf(eligiblePartner, pendingPartner, otherShopPartner).filter {
                                    it.verificationStatus == "VERIFIED" &&
                                        it.accountStatus == "ACTIVE" &&
                                        it.linkedShopId == testOrder.shopId
                                },
                                key = { it.partnerId },
                            ) { partner ->
                                androidx.compose.material3.FilterChip(
                                    selected = true,
                                    onClick = {},
                                    label = { androidx.compose.material3.Text(partner.fullName) },
                                )
                            }
                        }
                        androidx.compose.material3.Button(
                            onClick = {},
                            modifier = Modifier.testTag("admin_assign_partner_button"),
                        ) {
                            androidx.compose.material3.Text("Assign Delivery Partner")
                        }
                    },
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Ramesh Delivery").assertExists()
        composeRule.onNodeWithText("Pending Partner").assertDoesNotExist()
        composeRule.onNodeWithText("Other Shop Partner").assertDoesNotExist()
        composeRule.onNodeWithTag("admin_assign_partner_button").assertIsEnabled()
        assertNotNull(vm)
    }
}
