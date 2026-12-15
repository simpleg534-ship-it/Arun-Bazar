package com.example.ui.shop

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.UiState
import com.example.core.unwrapFirestoreStreamError
import com.example.data.AuthRepository
import com.example.data.CloudinaryService
import com.example.data.MarketplaceRepository
import com.example.data.ShopOwnerRepository
import com.example.model.AppNotification
import com.example.model.Category
import com.example.model.DeliveryPartner
import com.example.model.Order
import com.example.model.Product
import com.example.model.Shop
import com.example.ui.auth.CustomerAuthValidator
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class UploadItemStatus {
    IDLE,
    UPLOADING,
    UPLOADED,
    FAILED,
}

data class ProductImageUploadItem(
    val key: String,
    val localUri: Uri? = null,
    val remoteUrl: String? = null,
    val status: UploadItemStatus = UploadItemStatus.IDLE,
    val progress: Float = 0f,
    val errorMessage: String? = null,
)

class ShopOwnerViewModel(
    private val shopOwnerRepository: ShopOwnerRepository,
    private val marketplaceRepository: MarketplaceRepository,
    private val authRepository: AuthRepository,
    private val cloudinaryService: CloudinaryService,
    private val ownerId: String,
    private val shopFlowProvider: (() -> Flow<Shop?>)? = null,
    private val productsFlowProvider: (() -> Flow<List<Product>>)? = null,
    private val ordersFlowProvider: (() -> Flow<List<Order>>)? = null,
    private val notificationsFlowProvider: (() -> Flow<List<AppNotification>>)? = null,
    private val publishProductHandler: (suspend (
        productId: String?,
        productName: String,
        description: String,
        category: String,
        price: Double,
        discount: Double,
        stock: Int,
        imageUrls: List<String>,
    ) -> Result<String>)? = null,
    private val categoriesFlowProvider: (() -> Flow<List<Category>>)? = null,
    private val publishProductWithCategoryHandler: (suspend (
        productId: String?,
        productName: String,
        description: String,
        categoryId: String,
        categoryName: String,
        price: Double,
        discount: Double,
        stock: Int,
        imageUrls: List<String>,
    ) -> Result<String>)? = null,
    private val profilePhotoUploader: (suspend (Uri, (Float) -> Unit) -> Result<String>)? = null,
) : ViewModel() {

    private val _selectedImages = MutableStateFlow<List<ProductImageUploadItem>>(emptyList())
    val selectedImages: StateFlow<List<ProductImageUploadItem>> = _selectedImages.asStateFlow()

    private val _isPublishing = MutableStateFlow(false)
    val isPublishing: StateFlow<Boolean> = _isPublishing.asStateFlow()

    private val _editingImages = MutableStateFlow<List<ProductImageUploadItem>>(emptyList())
    val editingImages: StateFlow<List<ProductImageUploadItem>> = _editingImages.asStateFlow()

    private val _isSavingEdit = MutableStateFlow(false)
    val isSavingEdit: StateFlow<Boolean> = _isSavingEdit.asStateFlow()

    private val _editError = MutableStateFlow<String?>(null)
    val editError: StateFlow<String?> = _editError.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _moderationError = MutableStateFlow<String?>(null)
    val moderationError: StateFlow<String?> = _moderationError.asStateFlow()

    private val _profileUploadProgress = MutableStateFlow<Float?>(null)
    val profileUploadProgress: StateFlow<Float?> = _profileUploadProgress.asStateFlow()

    private val _profileUploadError = MutableStateFlow<String?>(null)
    val profileUploadError: StateFlow<String?> = _profileUploadError.asStateFlow()

    private var lastProfilePhotoUri: Uri? = null

    private var lastSyncedDirectorySignature: String? = null
    private var lastSyncedLogoSignature: String? = null

    val shopState: StateFlow<UiState<Shop?>> = (shopFlowProvider?.invoke() ?: shopOwnerRepository.observeMyShop(ownerId))
        .map<Shop?, UiState<Shop?>> { shop ->
            if (shop != null && shopFlowProvider == null && shop.verificationStatus == "VERIFIED" && shop.shopId.isNotBlank()) {
                val sig = "${shop.shopId}|${shop.shopName}|${shop.category}|${shop.verificationStatus}|${shop.shopStatus}"
                if (sig != lastSyncedDirectorySignature) {
                    lastSyncedDirectorySignature = sig
                    viewModelScope.launch {
                        shopOwnerRepository.syncShopDirectoryIfVerified(shop)
                    }
                }
            }
            UiState.Success(shop)
        }
        .catch { error ->
            val root = unwrapFirestoreStreamError(error)
            emit(UiState.Error(root.message ?: "Failed to load shop profile."))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val products: StateFlow<List<Product>> = (productsFlowProvider?.invoke() ?: shopOwnerRepository.observeMyProducts(ownerId))
        .catch { error ->
            unwrapFirestoreStreamError(error)
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val orders: StateFlow<List<Order>> = (ordersFlowProvider?.invoke() ?: shopOwnerRepository.observeShopOrders(ownerId))
        .catch { error ->
            unwrapFirestoreStreamError(error)
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    val deliveryPartners: StateFlow<List<DeliveryPartner>> = shopState
        .flatMapLatest { state ->
            val shop = (state as? UiState.Success)?.data
            val validShopId = shop?.let {
                val normalized = CustomerAuthValidator.normalizeShopId(it.shopId)
                normalized.takeIf { id -> CustomerAuthValidator.validateShopOwnerUniqueId(id) == null }
            }
            if (shop != null &&
                shop.verificationStatus == "VERIFIED" &&
                shop.shopStatus == "ACTIVE" &&
                validShopId != null
            ) {
                shopOwnerRepository.observeShopDeliveryPartners(ownerId, validShopId)
                    .catch { error ->
                        unwrapFirestoreStreamError(error)
                        emit(emptyList())
                    }
            } else {
                flowOf(emptyList())
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private val categoriesRefreshTrigger = MutableStateFlow(0)

    @OptIn(ExperimentalCoroutinesApi::class)
    val categoriesState: StateFlow<UiState<List<Category>>> = categoriesRefreshTrigger
        .flatMapLatest {
            (categoriesFlowProvider?.invoke() ?: marketplaceRepository.observeActiveCategories())
                .map<List<Category>, UiState<List<Category>>> { list ->
                    val active = list
                        .filter {
                            it.categoryStatus.ifBlank { "ACTIVE" }.equals("ACTIVE", ignoreCase = true) &&
                                it.categoryName.isNotBlank()
                        }
                        .sortedBy { it.categoryName.lowercase() }
                    UiState.Success(active)
                }
                .onStart { emit(UiState.Loading) }
                .catch { error ->
                    val root = unwrapFirestoreStreamError(error)
                    emit(UiState.Error(CustomerAuthValidator.mapFirebaseException(root)))
                }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    fun retryCategories() {
        categoriesRefreshTrigger.value += 1
    }

    val notifications: StateFlow<List<AppNotification>> = (notificationsFlowProvider?.invoke() ?: marketplaceRepository.observeNotifications(ownerId))
        .catch { error ->
            unwrapFirestoreStreamError(error)
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    fun addSelectedImages(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val current = _selectedImages.value.toMutableList()
        var hitLimit = false
        for (uri in uris) {
            if (current.size >= MAX_PRODUCT_IMAGES) {
                hitLimit = true
                break
            }
            val key = uri.toString()
            if (current.none { it.key == key }) {
                current.add(ProductImageUploadItem(key = key, localUri = uri))
            }
        }
        _selectedImages.value = current
        _moderationError.value = if (hitLimit) {
            "Maximum $MAX_PRODUCT_IMAGES images allowed per product."
        } else {
            null
        }
    }

    fun removeSelectedImage(key: String) {
        _selectedImages.value = _selectedImages.value.filterNot { it.key == key }
        if (_selectedImages.value.none { it.status == UploadItemStatus.FAILED }) {
            _moderationError.value = null
        }
    }

    fun startEditingProduct(product: Product) {
        _editError.value = null
        _editingImages.value = product.imageUrls.map { url ->
            ProductImageUploadItem(
                key = url,
                remoteUrl = url,
                status = UploadItemStatus.UPLOADED,
                progress = 1f,
            )
        }
    }

    fun addEditingImages(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val current = _editingImages.value.toMutableList()
        var hitLimit = false
        for (uri in uris) {
            if (current.size >= MAX_PRODUCT_IMAGES) {
                hitLimit = true
                break
            }
            val key = uri.toString()
            if (current.none { it.key == key }) {
                current.add(ProductImageUploadItem(key = key, localUri = uri))
            }
        }
        _editingImages.value = current
        _editError.value = if (hitLimit) {
            "Maximum $MAX_PRODUCT_IMAGES images allowed per product."
        } else {
            null
        }
    }

    fun removeEditingImage(key: String) {
        _editingImages.value = _editingImages.value.filterNot { it.key == key }
        if (_editingImages.value.none { it.status == UploadItemStatus.FAILED }) {
            _editError.value = null
        }
    }

    fun clearMessages() {
        _statusMessage.value = null
        _moderationError.value = null
        _editError.value = null
    }

    fun publishProduct(
        shop: Shop,
        name: String,
        description: String,
        categoryId: String,
        category: String,
        priceRaw: String,
        discountRaw: String,
        stockRaw: String,
        onPublished: () -> Unit,
    ) {
        if (shop.verificationStatus != "VERIFIED" || shop.shopStatus != "ACTIVE") {
            _moderationError.value = "Only verified active shops can publish products."
            return
        }
        val cleanCategoryId = categoryId.trim()
        val cleanCategoryName = category.trim()
        if (cleanCategoryId.isEmpty() || cleanCategoryName.length < 2) {
            _moderationError.value = "Please select a product category before publishing."
            return
        }
        val price = priceRaw.toDoubleOrNull()
        val discount = discountRaw.toDoubleOrNull() ?: 0.0
        val stock = stockRaw.toIntOrNull()
        if (name.trim().length < 2 || description.trim().length < 2 || price == null || price <= 0.0 || stock == null || stock < 0) {
            _moderationError.value = "Please enter valid product name, description, price (> 0), and stock (>= 0)."
            return
        }
        if (discount < 0.0 || discount > 99.0) {
            _moderationError.value = "Discount must be between 0 and 99%."
            return
        }
        if (_selectedImages.value.isEmpty() || _selectedImages.value.size > 5) {
            _moderationError.value = "Please select between 1 and 5 product images."
            return
        }

        viewModelScope.launch {
            _isPublishing.value = true
            _moderationError.value = null

            val uploadedUrls = processImagesPipeline(
                stateFlow = _selectedImages,
                onFailureMessage = { _moderationError.value = it },
            )
            if (uploadedUrls == null) {
                _isPublishing.value = false
                return@launch
            }

            val publishRes = publishProductWithCategoryHandler?.invoke(
                null,
                name,
                description,
                cleanCategoryId,
                cleanCategoryName,
                price,
                discount,
                stock,
                uploadedUrls,
            ) ?: publishProductHandler?.invoke(
                null,
                name,
                description,
                cleanCategoryName,
                price,
                discount,
                stock,
                uploadedUrls,
            ) ?: shopOwnerRepository.publishProduct(
                productName = name,
                description = description,
                category = cleanCategoryName,
                categoryId = cleanCategoryId,
                price = price,
                discount = discount,
                stock = stock,
                imageUrls = uploadedUrls,
            )
            _isPublishing.value = false
            publishRes.onSuccess {
                _selectedImages.value = emptyList()
                _statusMessage.value = "Product published successfully!"
                onPublished()
            }.onFailure { err ->
                _moderationError.value = err.localizedMessage ?: "Failed to publish product."
            }
        }
    }

    fun saveEditedProduct(
        product: Product,
        name: String,
        description: String,
        categoryId: String,
        category: String,
        priceRaw: String,
        discountRaw: String,
        stockRaw: String,
        onSaved: () -> Unit,
    ) {
        val cleanCategoryId = categoryId.trim()
        val cleanCategoryName = category.trim()
        val price = priceRaw.toDoubleOrNull()
        val discount = discountRaw.toDoubleOrNull() ?: 0.0
        val stock = stockRaw.toIntOrNull()
        if (cleanCategoryName.length < 2) {
            _editError.value = "Please select a product category."
            return
        }
        if (name.trim().length < 2 || description.trim().length < 2 || price == null || price <= 0.0 || stock == null || stock < 0) {
            _editError.value = "Please enter valid product details, price (> 0), and stock (>= 0)."
            return
        }
        if (discount < 0.0 || discount > 99.0) {
            _editError.value = "Discount must be between 0 and 99%."
            return
        }
        if (_editingImages.value.isEmpty() || _editingImages.value.size > 5) {
            _editError.value = "A product must have between 1 and 5 images."
            return
        }

        viewModelScope.launch {
            _isSavingEdit.value = true
            _editError.value = null

            val finalUrls = processImagesPipeline(
                stateFlow = _editingImages,
                onFailureMessage = { _editError.value = it },
            )
            if (finalUrls == null) {
                _isSavingEdit.value = false
                return@launch
            }

            // Call secure publishProduct with productId so replaced Cloudinary HTTPS URLs are validated server-side
            val res = publishProductWithCategoryHandler?.invoke(
                product.productId,
                name,
                description,
                cleanCategoryId,
                cleanCategoryName,
                price,
                discount,
                stock,
                finalUrls,
            ) ?: publishProductHandler?.invoke(
                product.productId,
                name,
                description,
                cleanCategoryName,
                price,
                discount,
                stock,
                finalUrls,
            ) ?: shopOwnerRepository.publishProduct(
                productId = product.productId,
                productName = name,
                description = description,
                category = cleanCategoryName,
                categoryId = cleanCategoryId,
                price = price,
                discount = discount,
                stock = stock,
                imageUrls = finalUrls,
            )
            _isSavingEdit.value = false
            res.onSuccess {
                _statusMessage.value = "Product & images updated."
                onSaved()
            }.onFailure { err ->
                _editError.value = err.localizedMessage ?: "Failed to save updated product."
            }
        }
    }

    private suspend fun processImagesPipeline(
        stateFlow: MutableStateFlow<List<ProductImageUploadItem>>,
        onFailureMessage: (String) -> Unit,
    ): List<String>? {
        val snapshotKeys = stateFlow.value.map { it.key }
        if (snapshotKeys.isEmpty() || snapshotKeys.size > MAX_PRODUCT_IMAGES) {
            onFailureMessage("Please select between 1 and $MAX_PRODUCT_IMAGES product images.")
            return null
        }

        // Validate, resize, compress, and upload ONLY un-uploaded (IDLE / FAILED) images to Cloudinary.
        // Already UPLOADED images are preserved and never re-uploaded during a retry.
        for (key in snapshotKeys) {
            val currentItem = stateFlow.value.firstOrNull { it.key == key } ?: continue
            if (currentItem.status == UploadItemStatus.UPLOADED && !currentItem.remoteUrl.isNullOrBlank()) {
                continue
            }
            val uri = currentItem.localUri
            if (uri == null) {
                updateImageItemByKey(stateFlow, key) {
                    it.copy(
                        status = UploadItemStatus.FAILED,
                        progress = 0f,
                        errorMessage = "Missing local image reference. Remove and re-select this image.",
                    )
                }
                continue
            }

            updateImageItemByKey(stateFlow, key) {
                it.copy(status = UploadItemStatus.UPLOADING, progress = 0f, errorMessage = null)
            }

            val uploadRes = cloudinaryService.uploadProductImage(uri) { pct ->
                updateImageItemByKey(stateFlow, key) {
                    it.copy(status = UploadItemStatus.UPLOADING, progress = pct)
                }
            }

            if (uploadRes.isFailure) {
                val errMsg = uploadRes.exceptionOrNull()?.localizedMessage
                    ?.takeIf { it.isNotBlank() }
                    ?: "Cloudinary upload failed."
                updateImageItemByKey(stateFlow, key) {
                    it.copy(
                        status = UploadItemStatus.FAILED,
                        progress = 0f,
                        errorMessage = errMsg,
                    )
                }
            } else {
                val secureUrl = uploadRes.getOrThrow()
                updateImageItemByKey(stateFlow, key) {
                    it.copy(
                        remoteUrl = secureUrl,
                        status = UploadItemStatus.UPLOADED,
                        progress = 1f,
                        errorMessage = null,
                    )
                }
            }
        }

        val finalItems = stateFlow.value
        val failedItems = finalItems.filter {
            it.status != UploadItemStatus.UPLOADED || it.remoteUrl.isNullOrBlank()
        }
        if (failedItems.isNotEmpty()) {
            val firstError = failedItems.firstNotNullOfOrNull { it.errorMessage }
                ?: "One or more product images failed to upload."
            val summary = if (failedItems.size == 1) {
                "$firstError Tap 'Retry Failed Uploads & Publish' to retry."
            } else {
                "${failedItems.size} of ${finalItems.size} images failed ($firstError). Tap 'Retry Failed Uploads & Publish' to retry."
            }
            onFailureMessage(summary)
            return null
        }

        val urls = finalItems.mapNotNull { it.remoteUrl?.takeIf(String::isNotBlank) }
        if (urls.isEmpty() || urls.size > MAX_PRODUCT_IMAGES) {
            onFailureMessage("Please attach between 1 and $MAX_PRODUCT_IMAGES product images.")
            return null
        }
        return urls
    }

    private fun updateImageItemByKey(
        stateFlow: MutableStateFlow<List<ProductImageUploadItem>>,
        key: String,
        transform: (ProductImageUploadItem) -> ProductImageUploadItem,
    ) {
        val current = stateFlow.value
        val idx = current.indexOfFirst { it.key == key }
        if (idx >= 0) {
            val updated = current.toMutableList()
            updated[idx] = transform(updated[idx])
            stateFlow.value = updated
        }
    }

    fun uploadProfilePhoto(uri: Uri) {
        lastProfilePhotoUri = uri
        viewModelScope.launch {
            _profileUploadError.value = null
            _profileUploadProgress.value = 0f
            val res = profilePhotoUploader?.invoke(uri) { progress ->
                _profileUploadProgress.value = progress
            } ?: authRepository.uploadProfilePhoto(uri) { progress ->
                _profileUploadProgress.value = progress
            }
            _profileUploadProgress.value = null
            res.onSuccess {
                lastProfilePhotoUri = null
                _statusMessage.value = "Shop logo updated."
            }.onFailure { err ->
                val msg = err.localizedMessage ?: "Failed to upload shop logo."
                _profileUploadError.value = msg
            }
        }
    }

    fun retryProfilePhotoUpload() {
        lastProfilePhotoUri?.let { uploadProfilePhoto(it) }
    }

    fun syncShopLogoIfMissing(shop: Shop?, ownerPhotoUrl: String) {
        val currentShop = shop ?: return
        val cleanOwnerPhoto = ownerPhotoUrl.trim()
        val resolved = currentShop.resolvedLogoUrl
        if (cleanOwnerPhoto.isBlank() && resolved.isBlank()) return
        val sig = "${currentShop.shopDocId}|${currentShop.ownerId}|$resolved|$cleanOwnerPhoto"
        if (sig == lastSyncedLogoSignature) return
        lastSyncedLogoSignature = sig
        viewModelScope.launch {
            shopOwnerRepository.syncShopLogoIfMissing(currentShop, cleanOwnerPhoto)
        }
    }

    fun deleteProduct(productId: String) {
        viewModelScope.launch {
            val res = shopOwnerRepository.deleteProduct(productId)
            res.onSuccess { _statusMessage.value = "Product deleted and removed from customer listings." }
                .onFailure { _statusMessage.value = it.localizedMessage ?: "Delete failed." }
        }
    }

    fun updateShopTimings(
        shopDocId: String,
        openingTime: String,
        closingTime: String,
        workingDays: List<String>,
        weeklyHoliday: String,
        manuallyClosed: Boolean,
    ) {
        val cleanOpen = openingTime.trim()
        val cleanClose = closingTime.trim()
        if (cleanOpen.length !in 3..20 || cleanClose.length !in 3..20) {
            _statusMessage.value = "Opening and closing times must be 3–20 characters (e.g., 09:00 AM)."
            return
        }
        if (workingDays.isEmpty() || workingDays.size > 7) {
            _statusMessage.value = "Please select at least 1 working day."
            return
        }
        viewModelScope.launch {
            val res = shopOwnerRepository.updateShopTimingsAndStatus(
                shopDocId, cleanOpen, cleanClose, workingDays, weeklyHoliday.trim(), manuallyClosed
            )
            res.onSuccess { _statusMessage.value = "Shop timings & status saved." }
                .onFailure { _statusMessage.value = it.localizedMessage ?: "Failed to update shop status." }
        }
    }

    fun updateOrderStatus(orderId: String, newStatus: String, deliveryPartnerId: String) {
        if (newStatus != "CANCELLED") {
            val currentShopState = shopState.value
            if (currentShopState is UiState.Success) {
                val shop = currentShopState.data
                if (shop == null ||
                    shop.verificationStatus != "VERIFIED" ||
                    shop.shopStatus != "ACTIVE" ||
                    CustomerAuthValidator.validateShopOwnerUniqueId(shop.shopId) != null
                ) {
                    _statusMessage.value = "Only verified, active shops with a valid Shop ID can process or assign orders."
                    return
                }
            }
        }
        viewModelScope.launch {
            val res = shopOwnerRepository.updateOrderStatus(orderId, newStatus, deliveryPartnerId)
            res.onSuccess { _statusMessage.value = "Order updated to $newStatus." }
                .onFailure { _statusMessage.value = it.localizedMessage ?: "Failed to update order." }
        }
    }

    fun markNotificationRead(notificationId: String) {
        viewModelScope.launch {
            marketplaceRepository.markNotificationRead(notificationId)
        }
    }

    companion object {
        const val MAX_PRODUCT_IMAGES = 5
    }
}
