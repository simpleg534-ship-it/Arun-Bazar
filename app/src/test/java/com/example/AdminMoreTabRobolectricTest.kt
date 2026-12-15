package com.example

import android.content.Context
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.data.AdminRepository
import com.example.data.MarketplaceRepository
import com.example.model.Category
import com.example.model.Order
import com.example.model.UserProfile
import com.example.model.UserRole
import com.example.ui.admin.AdminDashboardScreen
import com.example.ui.admin.AdminViewModel
import com.example.ui.theme.ArunBazaarTheme
import com.google.firebase.FirebaseApp
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AdminMoreTabRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context

    private val adminProfile = UserProfile(
        uid = "admin_test_uid",
        fullName = "Test Admin",
        email = "admin@arunbazaar.in",
        phone = "9876543210",
        role = UserRole.ADMIN.name,
    )

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }
    }

    private fun createVm(
        categoriesFlowProvider: (() -> Flow<List<Category>>)? = null,
        ordersFlowProvider: (() -> Flow<List<Order>>)? = null,
    ): AdminViewModel = AdminViewModel(
        adminRepository = AdminRepository(context),
        marketplaceRepository = MarketplaceRepository(context),
        adminUid = adminProfile.uid,
        categoriesFlowProvider = categoriesFlowProvider,
        ordersFlowProvider = ordersFlowProvider,
    )

    private fun setDashboardContent(vm: AdminViewModel) {
        composeRule.setContent {
            ArunBazaarTheme {
                AdminDashboardScreen(
                    profile = adminProfile,
                    viewModel = vm,
                    onSignOut = {},
                )
            }
        }
    }

    @Test
    fun `More tab displays loading indicators safely before Firestore streams emit`() {
        val pendingCategories = MutableSharedFlow<List<Category>>()
        val pendingOrders = MutableSharedFlow<List<Order>>()
        val vm = createVm(
            categoriesFlowProvider = { pendingCategories },
            ordersFlowProvider = { pendingOrders },
        )

        setDashboardContent(vm)
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("nav_admin_more").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Manage Categories").assertExists()
        composeRule.onNodeWithText("Loading categories...").assertExists()
        composeRule.onNodeWithTag("admin_more_list").performScrollToNode(hasText("Loading recent orders..."))
        composeRule.onNodeWithText("Recent Marketplace Orders (0)").assertExists()
        composeRule.onNodeWithText("Loading recent orders...").assertExists()
    }

    @Test
    fun `More tab displays empty states safely when Firestore data is empty`() {
        val vm = createVm(
            categoriesFlowProvider = { flowOf(emptyList()) },
            ordersFlowProvider = { flowOf(emptyList()) },
        )

        setDashboardContent(vm)
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("nav_admin_more").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Manage Categories").assertExists()
        composeRule.onNodeWithText("No categories yet").assertExists()
        composeRule.onNodeWithTag("admin_more_list").performScrollToNode(hasText("No marketplace orders yet"))
        composeRule.onNodeWithText("Recent Marketplace Orders (0)").assertExists()
        composeRule.onNodeWithText("No marketplace orders yet").assertExists()
    }

    @Test
    fun `More tab displays error banners and recovers on Retry click`() {
        val catAttempt = AtomicInteger(0)
        val orderAttempt = AtomicInteger(0)
        val vm = createVm(
            categoriesFlowProvider = {
                flow {
                    if (catAttempt.incrementAndGet() == 1) {
                        throw IllegalStateException("Simulated categories stream failure")
                    }
                    emit(listOf(Category(categoryId = "cat_1", categoryName = "Groceries", categoryStatus = "ACTIVE")))
                }
            },
            ordersFlowProvider = {
                flow {
                    if (orderAttempt.incrementAndGet() == 1) {
                        throw IllegalStateException("Simulated orders stream failure")
                    }
                    emit(
                        listOf(
                            Order(
                                orderId = "ORD12345678",
                                shopName = "Arun Mart",
                                customerName = "Riya",
                                totalAmount = 499.0,
                                orderStatus = "CONFIRMED",
                            )
                        )
                    )
                }
            },
        )

        setDashboardContent(vm)
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("nav_admin_more").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("admin_categories_retry_button").assertExists()
        composeRule.onNodeWithTag("admin_more_list").performScrollToNode(hasTestTag("admin_orders_retry_button"))
        composeRule.onNodeWithTag("admin_orders_retry_button").assertExists()

        composeRule.onNodeWithTag("admin_orders_retry_button").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("admin_more_list").performScrollToNode(hasText("Groceries"))
        composeRule.onNodeWithText("Groceries").assertExists()
        composeRule.onNodeWithTag("admin_more_list").performScrollToNode(hasText("#ORD12345 • Arun Mart"))
        composeRule.onNodeWithText("Recent Marketplace Orders (1)").assertExists()
        composeRule.onNodeWithText("#ORD12345 • Arun Mart").assertExists()
    }

    @Test
    fun `More tab handles duplicate blank IDs and NaN amounts without LazyColumn key crash`() {
        val malformedCategories = listOf(
            Category(categoryId = "", categoryName = "Vegetables", categoryStatus = "ACTIVE"),
            Category(categoryId = "", categoryName = "Fruits", categoryStatus = ""),
            Category(categoryId = "dup", categoryName = "Dairy", categoryStatus = "DISABLED"),
            Category(categoryId = "dup", categoryName = "", categoryStatus = "ACTIVE"),
        )
        val malformedOrders = listOf(
            Order(orderId = "", shopName = "", customerName = "", totalAmount = Double.NaN, orderStatus = ""),
            Order(orderId = "", shopName = "Fresh Shop", customerName = "Aman", totalAmount = Double.POSITIVE_INFINITY, orderStatus = "PACKED"),
            Order(orderId = "dup", shopName = "City Store", customerName = "Neha", totalAmount = 250.0, orderStatus = "DELIVERED"),
            Order(orderId = "dup", shopName = "Spice Hub", customerName = "Kabir", totalAmount = 120.0, orderStatus = "PLACED"),
        )
        val vm = createVm(
            categoriesFlowProvider = { flowOf(malformedCategories) },
            ordersFlowProvider = { flowOf(malformedOrders) },
        )

        setDashboardContent(vm)
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("nav_admin_more").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Vegetables").assertExists()
        composeRule.onNodeWithTag("admin_more_list").performScrollToNode(hasText("Recent Marketplace Orders (4)"))
        composeRule.onNodeWithText("Recent Marketplace Orders (4)").assertExists()

        // Scroll through the LazyColumn so every category and order row key is composed.
        composeRule.onNodeWithTag("admin_more_list").performScrollToNode(hasText("#ORDER • Shop"))
        composeRule.waitForIdle()
        composeRule.onNodeWithText("#ORDER • Shop").assertExists()

        composeRule.onNodeWithTag("admin_more_list").performScrollToNode(hasText("#dup • Spice Hub"))
        composeRule.waitForIdle()
        composeRule.onNodeWithText("#dup • Spice Hub").assertExists()
    }

    @Test
    fun `repeatedly tapping More and switching across all admin tabs does not crash`() {
        val vm = createVm(
            categoriesFlowProvider = {
                flowOf(
                    listOf(
                        Category(categoryId = "cat_1", categoryName = "Electronics", categoryStatus = "ACTIVE"),
                        Category(categoryId = "cat_2", categoryName = "Bakery", categoryStatus = "ACTIVE"),
                    )
                )
            },
            ordersFlowProvider = {
                flowOf(
                    listOf(
                        Order(
                            orderId = "order_abc_1",
                            shopName = "Sunrise Bakery",
                            customerName = "Anita",
                            totalAmount = 320.0,
                            orderStatus = "DELIVERED",
                        )
                    )
                )
            },
        )

        setDashboardContent(vm)
        composeRule.waitForIdle()

        repeat(5) {
            composeRule.onNodeWithTag("nav_admin_more").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("nav_admin_more").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Manage Categories").assertExists()
            composeRule.onNodeWithTag("admin_more_list").performScrollToNode(hasText("Recent Marketplace Orders (1)"))
            composeRule.onNodeWithText("Recent Marketplace Orders (1)").assertExists()

            composeRule.onNodeWithTag("nav_admin_overview").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Marketplace Overview").assertExists()

            composeRule.onNodeWithTag("nav_admin_shops").performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("nav_admin_users").performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("nav_admin_products").performClick()
            composeRule.waitForIdle()
        }

        composeRule.onNodeWithTag("nav_admin_more").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Electronics").assertExists()
        composeRule.onNodeWithTag("admin_more_list").performScrollToNode(hasText("#order_ab • Sunrise Bakery"))
        composeRule.onNodeWithText("#order_ab • Sunrise Bakery").assertExists()
    }
}
