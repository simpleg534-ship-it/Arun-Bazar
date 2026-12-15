package com.example.ui.delivery

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.UiState
import com.example.core.unwrapFirestoreStreamError
import com.example.data.AuthRepository
import com.example.data.DeliveryRepository
import com.example.data.MarketplaceRepository
import com.example.model.AppNotification
import com.example.model.DeliveryPartner
import com.example.model.Order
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
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class DeliveryViewModel(
    private val deliveryRepository: DeliveryRepository,
    private val marketplaceRepository: MarketplaceRepository,
    @Suppress("unused")
    private val authRepository: AuthRepository,
    private val partnerId: String,
    private val partnerFlowProvider: (() -> Flow<DeliveryPartner?>)? = null,
    private val assignedOrdersFlowProvider: (() -> Flow<List<Order>>)? = null,
    private val notificationsFlowProvider: (() -> Flow<List<AppNotification>>)? = null,
) : ViewModel() {

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    val partnerState: StateFlow<UiState<DeliveryPartner?>> = (partnerFlowProvider?.invoke() ?: deliveryRepository.observePartnerProfile(partnerId))
        .map<DeliveryPartner?, UiState<DeliveryPartner?>> { UiState.Success(it) }
        .catch { error ->
            val root = unwrapFirestoreStreamError(error)
            emit(UiState.Error(root.message ?: "Failed to load delivery partner profile."))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val assignedOrders: StateFlow<UiState<List<Order>>> = partnerState
        .flatMapLatest { state ->
            val partner = (state as? UiState.Success)?.data
            val partnerShopId = CustomerAuthValidator.normalizeShopId(partner?.linkedShopId.orEmpty())
            val hasValidShopId = CustomerAuthValidator.validateShopOwnerUniqueId(partnerShopId) == null
            if (partner != null && partner.verificationStatus == "VERIFIED" && partner.accountStatus == "ACTIVE" && hasValidShopId) {
                (assignedOrdersFlowProvider?.invoke() ?: deliveryRepository.observeAssignedOrders(partnerId, partnerShopId))
                    .map<List<Order>, UiState<List<Order>>> { list ->
                        UiState.Success(
                            list.filter { order ->
                                CustomerAuthValidator.normalizeShopId(order.shopId) == partnerShopId
                            }
                        )
                    }
                    .catch { error ->
                        val root = unwrapFirestoreStreamError(error)
                        emit(UiState.Error(root.message ?: "Failed to load assigned orders."))
                    }
            } else {
                flowOf(UiState.Success(emptyList()))
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val notifications: StateFlow<List<AppNotification>> = (notificationsFlowProvider?.invoke() ?: marketplaceRepository.observeNotifications(partnerId))
        .catch { error ->
            unwrapFirestoreStreamError(error)
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    fun updateOrderStatus(orderId: String, status: String) {
        val partner = (partnerState.value as? UiState.Success)?.data
        if (partner == null || partner.verificationStatus != "VERIFIED" || partner.accountStatus != "ACTIVE") {
            _statusMessage.value = "Only approved active delivery partners can update deliveries."
            return
        }
        val partnerShopId = CustomerAuthValidator.normalizeShopId(partner.linkedShopId)
        val currentOrders = (assignedOrders.value as? UiState.Success)?.data.orEmpty()
        val targetOrder = currentOrders.firstOrNull { it.orderId == orderId }
        if (targetOrder != null && CustomerAuthValidator.normalizeShopId(targetOrder.shopId) != partnerShopId) {
            _statusMessage.value = "You cannot access or update orders from another shop."
            return
        }
        viewModelScope.launch {
            val res = deliveryRepository.updateDeliveryOrderStatus(orderId, status)
            res.onSuccess { _statusMessage.value = "Order updated to $status." }
                .onFailure { _statusMessage.value = it.localizedMessage ?: "Failed to update order." }
        }
    }

    fun markNotificationRead(notificationId: String) {
        viewModelScope.launch {
            marketplaceRepository.markNotificationRead(notificationId)
        }
    }

    fun clearMessage() {
        _statusMessage.value = null
    }
}
