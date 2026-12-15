package com.example.ui.customer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.UiState
import com.example.core.unwrapFirestoreStreamError
import com.example.data.AuthRepository
import com.example.data.MarketplaceRepository
import com.example.data.PaymentGateway
import com.example.data.PaymentRepository
import com.example.data.PublicCatalogSnapshot
import com.example.data.RazorpayOrderSession
import com.example.data.RazorpaySdkResult
import com.example.model.AppNotification
import com.example.model.CartItem
import com.example.model.Category
import com.example.model.Order
import com.example.model.PaymentMethod
import com.example.model.PaymentStatus
import com.example.model.Product
import com.example.model.Shop
import com.example.model.UserProfile
import com.example.model.WishlistItem
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

sealed interface PaymentUiState {
    data object Idle : PaymentUiState

    data class Processing(
        val method: PaymentMethod,
        val amount: Double,
        val statusLabel: String,
        val detailLabel: String,
    ) : PaymentUiState

    data class AwaitingRazorpay(
        val session: RazorpayOrderSession,
        val amount: Double,
    ) : PaymentUiState

    data class Success(
        val method: PaymentMethod,
        val paymentStatus: PaymentStatus,
        val amount: Double,
        val orderIds: List<String>,
        val paymentId: String = "",
        val message: String,
    ) : PaymentUiState

    data class Failure(
        val method: PaymentMethod,
        val amount: Double,
        val title: String,
        val message: String,
        val isCancelled: Boolean = false,
        val canRetry: Boolean = true,
    ) : PaymentUiState
}

data class CustomerHomeSections(
    val newlyArrived: List<Product> = emptyList(),
    val suggestedForYou: List<Product> = emptyList(),
    val filteredProducts: List<Product> = emptyList(),
)

object CustomerHomeProductSelector {
    fun resolveShop(
        shopsMap: Map<String, Shop>,
        shopKey: String,
        shopId: String = "",
    ): Shop? {
        val cleanKey = shopKey.trim()
        val cleanShopId = shopId.trim()
        if (cleanKey.isNotBlank()) {
            shopsMap[cleanKey]?.let { return it }
        }
        return shopsMap.values.firstOrNull { shop ->
            (cleanKey.isNotBlank() && (
                shop.shopDocId.trim() == cleanKey ||
                    shop.ownerId.trim() == cleanKey ||
                    shop.shopId.trim().equals(cleanKey, ignoreCase = true)
                )) ||
                (cleanShopId.isNotBlank() && shop.shopId.trim().equals(cleanShopId, ignoreCase = true))
        }
    }

    fun isEligibleMarketplaceProduct(
        product: Product,
        shopsMap: Map<String, Shop>,
    ): Boolean {
        if (!product.productStatus.equals("ACTIVE", ignoreCase = true)) return false
        if (!product.moderationStatus.equals("APPROVED", ignoreCase = true)) return false
        if (!product.shopVerified || !product.shopActive) return false
        if (shopsMap.isNotEmpty()) {
            val matchedShop = resolveShop(
                shopsMap = shopsMap,
                shopKey = product.shopDocId.ifBlank { product.ownerId },
                shopId = product.shopId,
            ) ?: return false
            if (!matchedShop.verificationStatus.equals("VERIFIED", ignoreCase = true) ||
                !matchedShop.shopStatus.equals("ACTIVE", ignoreCase = true)
            ) {
                return false
            }
        }
        return true
    }

    fun selectNewlyArrivedProducts(
        products: List<Product>,
        shopsMap: Map<String, Shop>,
    ): List<Product> {
        return products
            .asSequence()
            .filter { isEligibleMarketplaceProduct(it, shopsMap) }
            .sortedWith(
                compareByDescending<Product> { it.createdAt?.seconds ?: 0L }
                    .thenByDescending { it.createdAt?.nanoseconds ?: 0 }
                    .thenByDescending { it.updatedAt?.seconds ?: 0L }
                    .thenBy { it.productId }
            )
            .toList()
    }

    fun resolveCategoryName(
        product: Product,
        activeCategoriesById: Map<String, Category> = emptyMap(),
    ): String {
        val liveName = product.categoryId.trim()
            .takeIf { it.isNotEmpty() }
            ?.let { activeCategoriesById[it]?.categoryName?.trim() }
            ?.takeIf { it.isNotEmpty() }
        return liveName ?: product.resolvedCategoryName
    }

    fun selectSuggestedProducts(
        products: List<Product>,
        shopsMap: Map<String, Shop>,
        orders: List<Order>,
    ): List<Product> {
        val availableProducts = products.filter {
            isEligibleMarketplaceProduct(it, shopsMap) && it.stock > 0L
        }
        if (availableProducts.isEmpty()) return emptyList()

        val orderedProductCounts = mutableMapOf<String, Int>()
        val orderedCategoryCounts = mutableMapOf<String, Int>()
        val categoryByProductId = availableProducts.associate {
            it.productId to it.resolvedCategoryName.lowercase()
        }
        for (order in orders) {
            if (order.orderStatus.equals("CANCELLED", ignoreCase = true)) continue
            for (line in order.items) {
                val productId = line["productId"] as? String ?: continue
                orderedProductCounts[productId] = (orderedProductCounts[productId] ?: 0) + 1
                val cat = categoryByProductId[productId]
                if (!cat.isNullOrBlank()) {
                    orderedCategoryCounts[cat] = (orderedCategoryCounts[cat] ?: 0) + 1
                }
            }
        }

        val newestSeconds = availableProducts.maxOfOrNull { it.createdAt?.seconds ?: 0L } ?: 0L

        return availableProducts.sortedWith(
            compareByDescending<Product> { product ->
                var score = 0.0
                score += product.discount.coerceIn(0.0, 99.0) * 1.5
                score += when {
                    product.stock >= 10L -> 18.0
                    product.stock >= 5L -> 12.0
                    else -> 6.0
                }
                val productHits = orderedProductCounts[product.productId] ?: 0
                val categoryHits = orderedCategoryCounts[product.resolvedCategoryName.lowercase()] ?: 0
                score += productHits * 25.0 + categoryHits * 15.0

                val createdSec = product.createdAt?.seconds ?: 0L
                if (newestSeconds > 0L && createdSec > 0L) {
                    val ageDays = ((newestSeconds - createdSec).coerceAtLeast(0L)) / 86400.0
                    score += (20.0 - ageDays).coerceAtLeast(0.0)
                }
                score
            }
                .thenByDescending { it.discount }
                .thenByDescending { it.stock }
                .thenByDescending { it.createdAt?.seconds ?: 0L }
                .thenByDescending { it.createdAt?.nanoseconds ?: 0 }
                .thenBy { it.productId }
        )
    }
}

class CustomerViewModel(
    private val marketplaceRepository: MarketplaceRepository,
    private val authRepository: AuthRepository,
    private val currentUserId: String,
    private val activeProductsFlowProvider: (() -> Flow<List<Product>>)? = null,
    private val verifiedShopsFlowProvider: (() -> Flow<List<Shop>>)? = null,
    private val activeCategoriesFlowProvider: (() -> Flow<List<Category>>)? = null,
    private val customerOrdersFlowProvider: (() -> Flow<List<Order>>)? = null,
    private val notificationsFlowProvider: (() -> Flow<List<AppNotification>>)? = null,
    private val wishlistFlowProvider: (() -> Flow<List<WishlistItem>>)? = null,
    private val wishlistToggleExecutor: (suspend (Product, Boolean) -> Result<Unit>)? = null,
    private val publicCatalogFallbackFetcher: (suspend () -> Result<PublicCatalogSnapshot>)? = null,
    private val paymentGateway: PaymentGateway? = null,
) : ViewModel() {

    private val resolvedPaymentGateway: PaymentGateway by lazy {
        paymentGateway ?: PaymentRepository(marketplaceRepository)
    }

    private sealed interface CatalogFallbackState {
        data object Idle : CatalogFallbackState
        data object Loading : CatalogFallbackState
        data class Loaded(val snapshot: PublicCatalogSnapshot) : CatalogFallbackState
        data class Failed(val message: String) : CatalogFallbackState
    }

    private sealed interface RawStreamResult<out T> {
        data class Success<T>(val data: T) : RawStreamResult<T>
        data class GuestPermissionDenied(val message: String) : RawStreamResult<Nothing>
        data class Failure(val message: String) : RawStreamResult<Nothing>
    }

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedCategory = MutableStateFlow("All")
    val selectedCategory: StateFlow<String> = _selectedCategory.asStateFlow()

    private val _cartItems = MutableStateFlow<List<CartItem>>(emptyList())
    val cartItems: StateFlow<List<CartItem>> = _cartItems.asStateFlow()

    private val _selectedPaymentMethod = MutableStateFlow(PaymentMethod.COD)
    val selectedPaymentMethod: StateFlow<PaymentMethod> = _selectedPaymentMethod.asStateFlow()

    private val _paymentState = MutableStateFlow<PaymentUiState>(PaymentUiState.Idle)
    val paymentState: StateFlow<PaymentUiState> = _paymentState.asStateFlow()

    private val _wishlistOverrides = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    private val _wishlistPendingIds = MutableStateFlow<Set<String>>(emptySet())
    val wishlistPendingProductIds: StateFlow<Set<String>> = _wishlistPendingIds.asStateFlow()

    private val _actionMessage = MutableStateFlow<String?>(null)
    val actionMessage: StateFlow<String?> = _actionMessage.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val checkoutInFlight = AtomicBoolean(false)
    private var activeIdempotencyKey: String? = null
    private var pendingRazorpaySession: RazorpayOrderSession? = null

    private val _verifiedShopsError = MutableStateFlow<String?>(null)
    val verifiedShopsError: StateFlow<String?> = _verifiedShopsError.asStateFlow()

    private val _fallbackState = MutableStateFlow<CatalogFallbackState>(CatalogFallbackState.Idle)
    private val fallbackAttemptStarted = AtomicBoolean(false)

    private fun triggerPublicCatalogFallbackIfNeeded() {
        if (currentUserId.isNotBlank()) return
        if (!fallbackAttemptStarted.compareAndSet(false, true)) return
        _fallbackState.value = CatalogFallbackState.Loading
        viewModelScope.launch {
            val result = try {
                publicCatalogFallbackFetcher?.invoke()
                    ?: marketplaceRepository.fetchPublicCatalogViaFunction()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
            result.onSuccess { snapshot ->
                _fallbackState.value = CatalogFallbackState.Loaded(snapshot)
            }.onFailure { err ->
                _fallbackState.value = CatalogFallbackState.Failed(
                    err.localizedMessage ?: "getPublicCatalog endpoint unavailable"
                )
            }
        }
    }

    private fun isGuestPermissionDenied(root: Throwable): Boolean =
        currentUserId.isBlank() &&
            root is FirebaseFirestoreException &&
            root.code == FirebaseFirestoreException.Code.PERMISSION_DENIED

    private val rawVerifiedShops: Flow<RawStreamResult<List<Shop>>> =
        (verifiedShopsFlowProvider?.invoke() ?: marketplaceRepository.observeVerifiedShops())
            .map<List<Shop>, RawStreamResult<List<Shop>>> { RawStreamResult.Success(it) }
            .catch { error ->
                val root = unwrapFirestoreStreamError(error)
                if (isGuestPermissionDenied(root)) {
                    triggerPublicCatalogFallbackIfNeeded()
                    emit(RawStreamResult.GuestPermissionDenied(root.message ?: "PERMISSION_DENIED"))
                } else {
                    emit(RawStreamResult.Failure(root.message ?: "Failed to load verified shops"))
                }
            }

    val verifiedShops: StateFlow<List<Shop>> = combine(
        rawVerifiedShops,
        _fallbackState,
    ) { raw, fallback ->
        when (raw) {
            is RawStreamResult.Success -> {
                _verifiedShopsError.value = null
                raw.data
            }
            is RawStreamResult.Failure -> {
                _verifiedShopsError.value = raw.message
                emptyList()
            }
            is RawStreamResult.GuestPermissionDenied -> when (fallback) {
                CatalogFallbackState.Idle,
                CatalogFallbackState.Loading,
                -> {
                    _verifiedShopsError.value = null
                    emptyList()
                }
                is CatalogFallbackState.Loaded -> {
                    _verifiedShopsError.value = null
                    fallback.snapshot.shops
                }
                is CatalogFallbackState.Failed -> {
                    _verifiedShopsError.value =
                        "Verified shops are blocked by live Firestore rules on apbazaar-9c3e3 (${fallback.message}). Deploy updated firestore.rules and Cloud Functions or sign in via Registration."
                    emptyList()
                }
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val shopsMap: StateFlow<Map<String, Shop>> = verifiedShops
        .map { list ->
            list.associateBy { it.shopDocId.ifBlank { it.ownerId }.ifBlank { it.shopId } }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyMap())

    private val rawCategories: Flow<RawStreamResult<List<Category>>> =
        (activeCategoriesFlowProvider?.invoke() ?: marketplaceRepository.observeActiveCategories())
            .map<List<Category>, RawStreamResult<List<Category>>> { RawStreamResult.Success(it) }
            .catch { error ->
                val root = unwrapFirestoreStreamError(error)
                if (isGuestPermissionDenied(root)) {
                    triggerPublicCatalogFallbackIfNeeded()
                    emit(RawStreamResult.GuestPermissionDenied(root.message ?: "PERMISSION_DENIED"))
                } else {
                    emit(RawStreamResult.Failure(root.message ?: "Failed to load categories"))
                }
            }

    val categories: StateFlow<List<Category>> = combine(
        rawCategories,
        _fallbackState,
    ) { raw, fallback ->
        when (raw) {
            is RawStreamResult.Success -> raw.data
            is RawStreamResult.GuestPermissionDenied ->
                (fallback as? CatalogFallbackState.Loaded)?.snapshot?.categories.orEmpty()
            is RawStreamResult.Failure -> emptyList()
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val activeCategoriesById: StateFlow<Map<String, Category>> = categories
        .map { list ->
            list.filter {
                it.categoryId.isNotBlank() &&
                    it.categoryStatus.ifBlank { "ACTIVE" }.equals("ACTIVE", ignoreCase = true)
            }.associateBy { it.categoryId }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyMap())

    private val rawProducts: Flow<RawStreamResult<List<Product>>> =
        (activeProductsFlowProvider?.invoke() ?: marketplaceRepository.observeActiveProducts())
            .map<List<Product>, RawStreamResult<List<Product>>> { RawStreamResult.Success(it) }
            .catch { error ->
                val root = unwrapFirestoreStreamError(error)
                if (isGuestPermissionDenied(root)) {
                    triggerPublicCatalogFallbackIfNeeded()
                    emit(RawStreamResult.GuestPermissionDenied(root.message ?: "PERMISSION_DENIED"))
                } else {
                    emit(RawStreamResult.Failure(root.message ?: "Failed to load products"))
                }
            }

    private val productsStream: StateFlow<UiState<List<Product>>> = combine(
        rawProducts,
        _fallbackState,
    ) { raw, fallback ->
        when (raw) {
            is RawStreamResult.Success -> UiState.Success(raw.data)
            is RawStreamResult.Failure -> UiState.Error(raw.message)
            is RawStreamResult.GuestPermissionDenied -> when (fallback) {
                CatalogFallbackState.Idle,
                CatalogFallbackState.Loading,
                -> UiState.Loading
                is CatalogFallbackState.Loaded -> UiState.Success(fallback.snapshot.products)
                is CatalogFallbackState.Failed -> UiState.Error(
                    "Public catalog is blocked by live Firestore rules on apbazaar-9c3e3 (${fallback.message}). Deploy updated firestore.rules and Cloud Functions or sign in via Registration."
                )
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val allActiveProducts: StateFlow<List<Product>> = productsStream
        .map { state -> (state as? UiState.Success)?.data.orEmpty() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val ordersState: StateFlow<UiState<List<Order>>> = (
        if (currentUserId.isBlank()) {
            flowOf(emptyList())
        } else {
            customerOrdersFlowProvider?.invoke() ?: marketplaceRepository.observeCustomerOrders(currentUserId)
        }
        )
        .map<List<Order>, UiState<List<Order>>> { UiState.Success(it) }
        .catch { error ->
            val root = unwrapFirestoreStreamError(error)
            emit(UiState.Error(root.message ?: "Failed to load orders"))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val homeSectionsState: StateFlow<UiState<CustomerHomeSections>> = combine(
        productsStream,
        shopsMap,
        ordersState,
        activeCategoriesById,
        combine(_searchQuery, _selectedCategory) { q, c -> q to c },
    ) { productsState, currentShopsMap, currentOrdersState, catMap, filterPair ->
        when (productsState) {
            is UiState.Loading -> UiState.Loading
            is UiState.Error -> UiState.Error(productsState.message)
            is UiState.Success -> {
                val products = productsState.data
                val (query, category) = filterPair
                val orders = (currentOrdersState as? UiState.Success)?.data.orEmpty()
                val newlyArrived = CustomerHomeProductSelector.selectNewlyArrivedProducts(products, currentShopsMap)
                val suggested = CustomerHomeProductSelector.selectSuggestedProducts(products, currentShopsMap, orders)
                val selectedActiveCat = catMap.values.firstOrNull {
                    it.categoryName.equals(category, ignoreCase = true)
                }
                val filtered = newlyArrived.filter { p ->
                    val displayCategory = CustomerHomeProductSelector.resolveCategoryName(p, catMap)
                    val matchesQuery = query.isBlank() ||
                        p.productName.contains(query, ignoreCase = true) ||
                        p.shopName.contains(query, ignoreCase = true) ||
                        displayCategory.contains(query, ignoreCase = true) ||
                        p.resolvedCategoryName.contains(query, ignoreCase = true)
                    val matchesCat = category == "All" ||
                        (selectedActiveCat != null && p.categoryId == selectedActiveCat.categoryId) ||
                        displayCategory.equals(category, ignoreCase = true) ||
                        p.resolvedCategoryName.equals(category, ignoreCase = true)
                    matchesQuery && matchesCat
                }
                UiState.Success(
                    CustomerHomeSections(
                        newlyArrived = newlyArrived,
                        suggestedForYou = suggested,
                        filteredProducts = filtered,
                    )
                )
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val productsState: StateFlow<UiState<List<Product>>> = homeSectionsState
        .map { state ->
            when (state) {
                is UiState.Loading -> UiState.Loading
                is UiState.Error -> UiState.Error(state.message)
                is UiState.Success -> UiState.Success(state.data.filteredProducts)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val notifications: StateFlow<List<AppNotification>> = (
        if (currentUserId.isBlank()) {
            flowOf(emptyList())
        } else {
            notificationsFlowProvider?.invoke() ?: marketplaceRepository.observeNotifications(currentUserId)
        }
        )
        .catch { error ->
            unwrapFirestoreStreamError(error)
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val wishlistItems: StateFlow<List<WishlistItem>> = (
        if (currentUserId.isBlank()) {
            flowOf(emptyList())
        } else {
            wishlistFlowProvider?.invoke() ?: marketplaceRepository.observeWishlist(currentUserId)
        }
        )
        .catch { error ->
            unwrapFirestoreStreamError(error)
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val wishlistedProductIds: StateFlow<Set<String>> = combine(
        wishlistItems,
        _wishlistOverrides,
    ) { items, overrides ->
        val savedIds = items.map { it.productId }.filter { it.isNotBlank() }.toMutableSet()
        for ((productId, shouldSave) in overrides) {
            if (shouldSave) savedIds.add(productId) else savedIds.remove(productId)
        }
        savedIds.toSet()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptySet())

    init {
        viewModelScope.launch {
            wishlistItems.collect { items ->
                val currentOverrides = _wishlistOverrides.value
                if (currentOverrides.isNotEmpty()) {
                    val syncedIds = items.map { it.productId }.toSet()
                    val remaining = currentOverrides.filter { (productId, targetSaved) ->
                        (productId in syncedIds) != targetSaved
                    }
                    if (remaining.size != currentOverrides.size) {
                        _wishlistOverrides.value = remaining
                    }
                }
            }
        }
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setSelectedCategory(category: String) {
        _selectedCategory.value = category
    }

    fun clearMessage() {
        _actionMessage.value = null
    }

    suspend fun resolveProductById(productId: String): Result<Product?> {
        val cleanId = productId.trim()
        if (cleanId.isEmpty()) return Result.success(null)
        val local = allActiveProducts.value.firstOrNull { it.productId == cleanId }
            ?: (homeSectionsState.value as? UiState.Success)?.data?.newlyArrived?.firstOrNull { it.productId == cleanId }
            ?: (_fallbackState.value as? CatalogFallbackState.Loaded)?.snapshot?.products?.firstOrNull { it.productId == cleanId }
        if (local != null) return Result.success(local)
        val firestoreRes = marketplaceRepository.fetchActiveProductById(cleanId)
        if (firestoreRes.isSuccess) return firestoreRes
        if (currentUserId.isBlank()) {
            val fallbackRes = publicCatalogFallbackFetcher?.invoke()
                ?: marketplaceRepository.fetchPublicCatalogViaFunction()
            if (fallbackRes.isSuccess) {
                val snap = fallbackRes.getOrThrow()
                _fallbackState.value = CatalogFallbackState.Loaded(snap)
                return Result.success(snap.products.firstOrNull { it.productId == cleanId })
            }
        }
        return firestoreRes
    }

    fun toggleWishlist(product: Product) {
        if (currentUserId.isBlank()) {
            _actionMessage.value = "Please login or register to save items to your wishlist."
            return
        }
        val productId = product.productId.trim()
        if (productId.isEmpty() || productId in _wishlistPendingIds.value) return
        val currentlySaved = productId in wishlistedProductIds.value
        val targetSaved = !currentlySaved

        _wishlistPendingIds.value = _wishlistPendingIds.value + productId
        _wishlistOverrides.value = _wishlistOverrides.value + (productId to targetSaved)

        viewModelScope.launch {
            val result = if (wishlistToggleExecutor != null) {
                wishlistToggleExecutor.invoke(product, targetSaved)
            } else if (targetSaved) {
                marketplaceRepository.addToWishlist(product)
            } else {
                marketplaceRepository.removeFromWishlist(productId)
            }
            _wishlistPendingIds.value = _wishlistPendingIds.value - productId
            result.onSuccess {
                _actionMessage.value = if (targetSaved) {
                    "Saved ${product.productName} to wishlist."
                } else {
                    "Removed ${product.productName} from wishlist."
                }
            }.onFailure { err ->
                _wishlistOverrides.value = _wishlistOverrides.value - productId
                _actionMessage.value = err.localizedMessage ?: "Failed to update wishlist."
            }
        }
    }

    fun addToCart(product: Product) {
        if (product.stock <= 0L) {
            _actionMessage.value = "This item is currently out of stock."
            return
        }
        val current = _cartItems.value.toMutableList()
        val index = current.indexOfFirst { it.product.productId == product.productId }
        if (index >= 0) {
            val existing = current[index]
            if (existing.quantity < product.stock) {
                current[index] = existing.copy(quantity = existing.quantity + 1)
                _actionMessage.value = "Updated quantity in cart."
            } else {
                _actionMessage.value = "Maximum available stock reached."
            }
        } else {
            current.add(CartItem(product = product, quantity = 1))
            _actionMessage.value = "Added ${product.productName} to cart."
        }
        _cartItems.value = current
        invalidateCheckoutSessionOnCartMutation()
    }

    fun buyNow(product: Product): Boolean {
        if (product.stock <= 0L) {
            _actionMessage.value = "This item is currently out of stock."
            return false
        }
        val current = _cartItems.value.toMutableList()
        val index = current.indexOfFirst { it.product.productId == product.productId }
        if (index < 0) {
            current.add(CartItem(product = product, quantity = 1))
            _cartItems.value = current
            invalidateCheckoutSessionOnCartMutation()
        }
        return true
    }

    fun updateCartQuantity(productId: String, delta: Int) {
        val current = _cartItems.value.toMutableList()
        val index = current.indexOfFirst { it.product.productId == productId }
        if (index < 0) return
        val item = current[index]
        val nextQty = item.quantity + delta
        if (nextQty <= 0) {
            current.removeAt(index)
        } else if (nextQty <= item.product.stock) {
            current[index] = item.copy(quantity = nextQty)
        }
        _cartItems.value = current
        invalidateCheckoutSessionOnCartMutation()
    }

    fun importGuestCart(guestItems: List<CartItem>) {
        if (guestItems.isEmpty()) return
        val merged = _cartItems.value.toMutableList()
        for (guestItem in guestItems) {
            val idx = merged.indexOfFirst { it.product.productId == guestItem.product.productId }
            if (idx >= 0) {
                val existing = merged[idx]
                val maxStock = maxOf(existing.product.stock, guestItem.product.stock)
                val targetQty = (existing.quantity + guestItem.quantity).coerceAtMost(maxStock.toInt().coerceAtLeast(1))
                merged[idx] = existing.copy(quantity = targetQty)
            } else {
                merged.add(guestItem)
            }
        }
        _cartItems.value = merged
        invalidateCheckoutSessionOnCartMutation()
    }

    fun clearCart() {
        _cartItems.value = emptyList()
        invalidateCheckoutSessionOnCartMutation()
    }

    fun selectPaymentMethod(method: PaymentMethod) {
        if (checkoutInFlight.get()) return
        _selectedPaymentMethod.value = method
        pendingRazorpaySession = null
        if (_paymentState.value is PaymentUiState.Failure) {
            _paymentState.value = PaymentUiState.Idle
        }
    }

    fun dismissPaymentState() {
        if (checkoutInFlight.get()) return
        _paymentState.value = PaymentUiState.Idle
    }

    private fun invalidateCheckoutSessionOnCartMutation() {
        if (!checkoutInFlight.get()) {
            activeIdempotencyKey = null
            pendingRazorpaySession = null
        }
    }

    private fun currentOrCreateIdempotencyKey(): String {
        return activeIdempotencyKey ?: UUID.randomUUID().toString().replace("-", "").take(24).also {
            activeIdempotencyKey = it
        }
    }

    fun placeOrder(profile: UserProfile, deliveryAddress: String) {
        startCheckout(profile, deliveryAddress)
    }

    fun startCheckout(profile: UserProfile, deliveryAddress: String) {
        if (currentUserId.isBlank() || profile.uid.isBlank()) {
            _actionMessage.value = "Please login or register as a Customer to place your order."
            return
        }
        val itemsSnapshot = _cartItems.value
        if (itemsSnapshot.isEmpty()) {
            _actionMessage.value = "Your cart is empty."
            return
        }
        val cleanAddress = deliveryAddress.trim()
        if (cleanAddress.length < 5) {
            _actionMessage.value = "Please enter a complete delivery address."
            return
        }
        if (!checkoutInFlight.compareAndSet(false, true)) {
            return
        }

        val method = _selectedPaymentMethod.value
        val totalAmount = itemsSnapshot.sumOf { it.product.discountedPrice * it.quantity }
        val idempotencyKey = currentOrCreateIdempotencyKey()

        viewModelScope.launch {
            _isBusy.value = true
            when (method) {
                PaymentMethod.COD -> {
                    _paymentState.value = PaymentUiState.Processing(
                        method = PaymentMethod.COD,
                        amount = totalAmount,
                        statusLabel = "Placing Cash on Delivery Order...",
                        detailLabel = "Confirming items and creating your order",
                    )
                    val res = resolvedPaymentGateway.placeCodOrder(
                        customer = profile,
                        cartItems = itemsSnapshot,
                        shopsByDocId = shopsMap.value,
                        deliveryAddress = cleanAddress,
                        idempotencyKey = idempotencyKey,
                    )
                    _isBusy.value = false
                    checkoutInFlight.set(false)
                    res.onSuccess { ids ->
                        activeIdempotencyKey = null
                        _cartItems.value = emptyList()
                        _paymentState.value = PaymentUiState.Success(
                            method = PaymentMethod.COD,
                            paymentStatus = PaymentStatus.PENDING,
                            amount = totalAmount,
                            orderIds = ids,
                            paymentId = "",
                            message = "Order placed successfully! Pay on delivery.",
                        )
                    }.onFailure { err ->
                        _paymentState.value = PaymentUiState.Failure(
                            method = PaymentMethod.COD,
                            amount = totalAmount,
                            title = "Could Not Place Order",
                            message = err.localizedMessage ?: "Failed to place Cash on Delivery order.",
                        )
                    }
                }

                PaymentMethod.RAZORPAY,
                PaymentMethod.UPI -> {
                    _paymentState.value = PaymentUiState.Processing(
                        method = method,
                        amount = totalAmount,
                        statusLabel = if (method == PaymentMethod.UPI) {
                            "Initiating UPI Payment..."
                        } else {
                            "Creating Payment Order..."
                        },
                        detailLabel = if (method == PaymentMethod.UPI) {
                            "Preparing secure Razorpay UPI checkout session"
                        } else {
                            "Preparing secure Razorpay checkout session"
                        },
                    )
                    val res = resolvedPaymentGateway.createRazorpayOrder(
                        cartItems = itemsSnapshot,
                        deliveryAddress = cleanAddress,
                        idempotencyKey = idempotencyKey,
                        paymentMethod = method,
                    )
                    res.onSuccess { session ->
                        if (session.alreadyPaid && session.orderIds.isNotEmpty()) {
                            _isBusy.value = false
                            checkoutInFlight.set(false)
                            activeIdempotencyKey = null
                            pendingRazorpaySession = null
                            _cartItems.value = emptyList()
                            _paymentState.value = PaymentUiState.Success(
                                method = session.paymentMethod,
                                paymentStatus = PaymentStatus.PAID,
                                amount = if (session.orderAmount > 0.0) session.orderAmount else totalAmount,
                                orderIds = session.orderIds,
                                paymentId = "",
                                message = "Payment already verified and order confirmed.",
                            )
                        } else {
                            pendingRazorpaySession = session
                            _paymentState.value = PaymentUiState.AwaitingRazorpay(
                                session = session,
                                amount = if (session.orderAmount > 0.0) session.orderAmount else totalAmount,
                            )
                        }
                    }.onFailure { err ->
                        _isBusy.value = false
                        checkoutInFlight.set(false)
                        _paymentState.value = PaymentUiState.Failure(
                            method = method,
                            amount = totalAmount,
                            title = if (method == PaymentMethod.UPI) "UPI Setup Failed" else "Payment Setup Failed",
                            message = err.localizedMessage ?: "Could not initialize checkout.",
                        )
                    }
                }
            }
        }
    }

    fun onRazorpayLaunchFailed(error: Throwable) {
        val session = pendingRazorpaySession ?: return
        pendingRazorpaySession = null
        val amount = session.orderAmount
        val method = session.paymentMethod
        viewModelScope.launch {
            runCatching {
                resolvedPaymentGateway.updatePaymentSessionStatus(
                    sessionId = session.sessionId,
                    status = PaymentStatus.FAILED,
                    reason = error.localizedMessage ?: "Unable to launch checkout",
                )
            }
            _isBusy.value = false
            checkoutInFlight.set(false)
            _paymentState.value = PaymentUiState.Failure(
                method = method,
                amount = amount,
                title = if (method == PaymentMethod.UPI) "Unable to Open UPI Checkout" else "Unable to Open Razorpay",
                message = error.localizedMessage ?: "Failed to start checkout.",
            )
        }
    }

    fun onRazorpaySdkResult(result: RazorpaySdkResult) {
        val session = pendingRazorpaySession ?: return
        pendingRazorpaySession = null
        val amount = session.orderAmount
        val method = session.paymentMethod

        when (result) {
            is RazorpaySdkResult.Error -> {
                viewModelScope.launch {
                    val status = if (result.isCancelled) PaymentStatus.CANCELLED else PaymentStatus.FAILED
                    runCatching {
                        resolvedPaymentGateway.updatePaymentSessionStatus(
                            sessionId = session.sessionId,
                            status = status,
                            reason = result.description,
                        )
                    }
                    _isBusy.value = false
                    checkoutInFlight.set(false)
                    _paymentState.value = PaymentUiState.Failure(
                        method = method,
                        amount = amount,
                        title = when {
                            result.isCancelled && method == PaymentMethod.UPI -> "UPI Payment Cancelled"
                            result.isCancelled -> "Payment Cancelled"
                            method == PaymentMethod.UPI -> "UPI Payment Failed"
                            else -> "Payment Failed"
                        },
                        message = result.description.ifBlank {
                            if (result.isCancelled) {
                                "You cancelled the payment."
                            } else {
                                "Payment could not be completed."
                            }
                        },
                        isCancelled = result.isCancelled,
                    )
                }
            }

            is RazorpaySdkResult.Success -> {
                val resolvedOrderId = result.razorpayOrderId.ifBlank { session.razorpayOrderId }
                viewModelScope.launch {
                    _paymentState.value = PaymentUiState.Processing(
                        method = method,
                        amount = amount,
                        statusLabel = if (method == PaymentMethod.UPI) "Verifying UPI Payment..." else "Verifying Payment...",
                        detailLabel = "Validating payment signature securely with server",
                    )
                    val verifyRes = resolvedPaymentGateway.verifyRazorpayPayment(
                        sessionId = session.sessionId,
                        razorpayOrderId = resolvedOrderId,
                        razorpayPaymentId = result.razorpayPaymentId,
                        razorpaySignature = result.razorpaySignature,
                    )
                    _isBusy.value = false
                    checkoutInFlight.set(false)
                    verifyRes.onSuccess { outcome ->
                        if (outcome.verified) {
                            activeIdempotencyKey = null
                            _cartItems.value = emptyList()
                            _paymentState.value = PaymentUiState.Success(
                                method = method,
                                paymentStatus = PaymentStatus.PAID,
                                amount = if (outcome.orderAmount > 0.0) outcome.orderAmount else amount,
                                orderIds = outcome.orderIds,
                                paymentId = outcome.paymentId.ifBlank { result.razorpayPaymentId },
                                message = outcome.message.ifBlank { "Payment verified and order confirmed!" },
                            )
                        } else {
                            _paymentState.value = PaymentUiState.Failure(
                                method = method,
                                amount = amount,
                                title = "Payment Verification Failed",
                                message = outcome.message.ifBlank { "Payment signature could not be verified." },
                            )
                        }
                    }.onFailure { err ->
                        _paymentState.value = PaymentUiState.Failure(
                            method = method,
                            amount = amount,
                            title = "Verification Error",
                            message = err.localizedMessage ?: "Failed to verify payment with server.",
                        )
                    }
                }
            }
        }
    }

    fun cancelOrder(orderId: String) {
        if (currentUserId.isBlank()) return
        viewModelScope.launch {
            _isBusy.value = true
            val res = marketplaceRepository.cancelOrder(orderId)
            _isBusy.value = false
            res.onSuccess {
                _actionMessage.value = "Order cancelled."
            }.onFailure {
                _actionMessage.value = it.localizedMessage ?: "Could not cancel order."
            }
        }
    }

    fun updateProfile(fullName: String, phone: String, address: String, pinCode: String) {
        if (currentUserId.isBlank()) {
            _actionMessage.value = "Please login or register to save your profile."
            return
        }
        val cleanName = fullName.trim()
        val cleanPhone = phone.trim()
        val cleanAddress = address.trim()
        val cleanPin = pinCode.trim()
        when {
            cleanName.length !in 2..80 -> {
                _actionMessage.value = "Full name must be between 2 and 80 characters."
                return
            }
            cleanPhone.length !in 7..20 -> {
                _actionMessage.value = "Please enter a valid phone number (7–20 characters)."
                return
            }
            cleanAddress.length > 300 -> {
                _actionMessage.value = "Address must be 300 characters or fewer."
                return
            }
            cleanPin.length > 10 -> {
                _actionMessage.value = "PIN code must be 10 characters or fewer."
                return
            }
        }
        viewModelScope.launch {
            _isBusy.value = true
            val res = authRepository.updateCustomerProfile(cleanName, cleanPhone, cleanAddress, cleanPin)
            _isBusy.value = false
            res.onSuccess {
                _actionMessage.value = "Profile updated."
            }.onFailure {
                _actionMessage.value = it.localizedMessage ?: "Failed to update profile."
            }
        }
    }

    fun markNotificationRead(notificationId: String) {
        if (currentUserId.isBlank()) return
        viewModelScope.launch {
            marketplaceRepository.markNotificationRead(notificationId)
        }
    }
}
