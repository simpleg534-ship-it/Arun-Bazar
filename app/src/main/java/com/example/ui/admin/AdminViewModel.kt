package com.example.ui.admin

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.UiState
import com.example.core.unwrapFirestoreStreamError
import com.example.data.AdminRepository
import com.example.data.MarketplaceRepository
import com.example.model.AppNotification
import com.example.model.Category
import com.example.model.DeliveryPartner
import com.example.model.Order
import com.example.model.Product
import com.example.model.Shop
import com.example.model.UserProfile
import com.example.ui.auth.CustomerAuthValidator
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class AdminViewModel(
    private val adminRepository: AdminRepository,
    private val marketplaceRepository: MarketplaceRepository,
    private val adminUid: String,
    private val categoriesFlowProvider: (() -> Flow<List<Category>>)? = null,
    private val ordersFlowProvider: (() -> Flow<List<Order>>)? = null,
) : ViewModel() {

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val moreRefreshTrigger = MutableStateFlow(0)

    val users: StateFlow<List<UserProfile>> = adminRepository.observeAllUsers()
        .catch { unwrapFirestoreStreamError(it); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private val syncedDirectorySignatures = mutableMapOf<String, String>()

    val shops: StateFlow<List<Shop>> = adminRepository.observeAllShops()
        .map { list ->
            val toSync = list.filter { shop ->
                val cleanId = CustomerAuthValidator.normalizeShopId(shop.shopId)
                if (!Regex("^ABZ-SHOP-[0-9]+$").matches(cleanId)) {
                    false
                } else {
                    val docKey = shop.shopDocId.ifBlank { shop.ownerId }
                    val sig = "$cleanId|${shop.shopName}|${shop.category}|${shop.verificationStatus}|${shop.shopStatus}"
                    val changed = docKey.isNotBlank() && syncedDirectorySignatures[docKey] != sig
                    if (changed) {
                        syncedDirectorySignatures[docKey] = sig
                    }
                    changed
                }
            }
            if (toSync.isNotEmpty()) {
                viewModelScope.launch {
                    adminRepository.syncVerifiedShopsDirectory(toSync)
                }
            }
            list
        }
        .catch { unwrapFirestoreStreamError(it); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val products: StateFlow<List<Product>> = adminRepository.observeAllProducts()
        .catch { unwrapFirestoreStreamError(it); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val partners: StateFlow<List<DeliveryPartner>> = adminRepository.observeAllDeliveryPartners()
        .catch { unwrapFirestoreStreamError(it); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val ordersState: StateFlow<UiState<List<Order>>> = moreRefreshTrigger
        .flatMapLatest {
            (ordersFlowProvider?.invoke() ?: adminRepository.observeAllOrders())
                .map<List<Order>, UiState<List<Order>>> { UiState.Success(it) }
                .onStart { emit(UiState.Loading) }
                .catch { err ->
                    val root = unwrapFirestoreStreamError(err)
                    emit(UiState.Error(CustomerAuthValidator.mapFirebaseException(root)))
                }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val categoriesState: StateFlow<UiState<List<Category>>> = moreRefreshTrigger
        .flatMapLatest {
            (categoriesFlowProvider?.invoke() ?: adminRepository.observeAllCategories())
                .map<List<Category>, UiState<List<Category>>> { UiState.Success(it) }
                .onStart { emit(UiState.Loading) }
                .catch { err ->
                    val root = unwrapFirestoreStreamError(err)
                    emit(UiState.Error(CustomerAuthValidator.mapFirebaseException(root)))
                }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val orders: StateFlow<List<Order>> = ordersState
        .map { state -> (state as? UiState.Success)?.data ?: emptyList() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val categories: StateFlow<List<Category>> = categoriesState
        .map { state -> (state as? UiState.Success)?.data ?: emptyList() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val notifications: StateFlow<List<AppNotification>> = marketplaceRepository.observeNotifications(adminUid)
        .catch { unwrapFirestoreStreamError(it); emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    fun clearMessage() {
        _statusMessage.value = null
    }

    fun retryMoreData() {
        moreRefreshTrigger.value += 1
    }

    fun approveShop(shopDocId: String) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = adminRepository.approveShop(shopDocId)
            _isBusy.value = false
            res.onSuccess { shopId ->
                _statusMessage.value = "Shop verified! Assigned unique ID: $shopId"
            }.onFailure {
                _statusMessage.value = it.localizedMessage ?: "Failed to approve shop."
            }
        }
    }

    fun rejectShop(shopDocId: String, reason: String) {
        if (reason.trim().length < 3) {
            _statusMessage.value = "Please enter a rejection reason."
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            val res = adminRepository.rejectShop(shopDocId, reason)
            _isBusy.value = false
            res.onSuccess { _statusMessage.value = "Shop registration rejected." }
                .onFailure { _statusMessage.value = it.localizedMessage ?: "Rejection failed." }
        }
    }

    fun setShopStatus(shopDocId: String, status: String) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = adminRepository.setShopStatus(shopDocId, status)
            _isBusy.value = false
            res.onSuccess { _statusMessage.value = "Shop status updated to $status." }
                .onFailure { _statusMessage.value = it.localizedMessage ?: "Status update failed." }
        }
    }

    fun setAccountStatus(uid: String, status: String) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = adminRepository.setAccountStatus(uid, status)
            _isBusy.value = false
            res.onSuccess { _statusMessage.value = "Account status set to $status." }
                .onFailure { _statusMessage.value = it.localizedMessage ?: "Account update failed." }
        }
    }

    fun approveDeliveryPartner(partnerId: String) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = adminRepository.approveDeliveryPartner(partnerId)
            _isBusy.value = false
            res.onSuccess { _statusMessage.value = "Delivery partner approved!" }
                .onFailure { _statusMessage.value = it.localizedMessage ?: "Partner approval failed." }
        }
    }

    fun rejectDeliveryPartner(partnerId: String, reason: String) {
        if (reason.trim().length < 3) {
            _statusMessage.value = "Please enter a rejection reason."
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            val res = adminRepository.rejectDeliveryPartner(partnerId, reason)
            _isBusy.value = false
            res.onSuccess { _statusMessage.value = "Delivery partner registration rejected." }
                .onFailure { _statusMessage.value = it.localizedMessage ?: "Partner rejection failed." }
        }
    }

    fun updateDeliveryPartnerShopId(partnerId: String, shopId: String) {
        val normalized = CustomerAuthValidator.normalizeShopId(shopId)
        val formatErr = CustomerAuthValidator.validateShopOwnerUniqueId(normalized)
        if (formatErr != null) {
            _statusMessage.value = formatErr
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            val res = adminRepository.updateDeliveryPartnerShopId(partnerId, normalized)
            _isBusy.value = false
            res.onSuccess { savedShopId ->
                _statusMessage.value = "Partner Shop ID updated to $savedShopId."
            }.onFailure {
                _statusMessage.value = it.localizedMessage ?: "Failed to update partner Shop ID."
            }
        }
    }

    fun assignOrderToDeliveryPartner(orderId: String, partnerId: String) {
        if (partnerId.isBlank()) {
            _statusMessage.value = "Please select a verified delivery partner."
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            val res = adminRepository.assignOrderToDeliveryPartner(orderId, partnerId)
            _isBusy.value = false
            res.onSuccess {
                _statusMessage.value = "Delivery partner assigned successfully!"
            }.onFailure {
                _statusMessage.value = it.localizedMessage ?: "Failed to assign delivery partner."
            }
        }
    }

    fun setProductStatus(productId: String, status: String) {
        viewModelScope.launch {
            val res = adminRepository.setProductStatus(productId, status)
            res.onSuccess { _statusMessage.value = "Product marked as $status." }
                .onFailure { _statusMessage.value = it.localizedMessage ?: "Product update failed." }
        }
    }

    fun addCategory(name: String) {
        val clean = name.trim()
        if (clean.length < 2) {
            _statusMessage.value = "Category name must be at least 2 characters."
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            val res = adminRepository.addCategory(clean)
            _isBusy.value = false
            res.onSuccess { _statusMessage.value = "Category added." }
                .onFailure { _statusMessage.value = it.localizedMessage ?: "Failed to add category." }
        }
    }

    fun toggleCategory(categoryId: String, currentStatus: String) {
        if (categoryId.isBlank()) {
            _statusMessage.value = "Unable to update category: missing category ID."
            return
        }
        val next = if (currentStatus == "ACTIVE") "DISABLED" else "ACTIVE"
        viewModelScope.launch {
            _isBusy.value = true
            val res = adminRepository.toggleCategoryStatus(categoryId, next)
            _isBusy.value = false
            res.onSuccess { _statusMessage.value = "Category marked as $next." }
                .onFailure { _statusMessage.value = it.localizedMessage ?: "Failed to update category." }
        }
    }

    fun updateCategory(categoryId: String, newName: String) {
        val clean = newName.trim()
        if (categoryId.isBlank()) {
            _statusMessage.value = "Unable to edit category: missing category ID."
            return
        }
        if (clean.length < 2 || clean.length > 60) {
            _statusMessage.value = "Category name must be 2 to 60 characters."
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            val res = adminRepository.updateCategory(categoryId, clean)
            _isBusy.value = false
            res.onSuccess { _statusMessage.value = "Category updated to $clean." }
                .onFailure { _statusMessage.value = it.localizedMessage ?: "Failed to update category." }
        }
    }

    fun deleteCategory(categoryId: String) {
        if (categoryId.isBlank()) {
            _statusMessage.value = "Unable to delete category: missing category ID."
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            val res = adminRepository.deleteCategory(categoryId)
            _isBusy.value = false
            res.onSuccess { _statusMessage.value = "Category deleted." }
                .onFailure { _statusMessage.value = it.localizedMessage ?: "Failed to delete category." }
        }
    }

    fun markNotificationRead(notificationId: String) {
        viewModelScope.launch {
            marketplaceRepository.markNotificationRead(notificationId)
        }
    }
}
