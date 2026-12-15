package com.example.ui.customer

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.model.Order
import com.example.model.OrderStatus
import com.example.model.PaymentMethod
import com.example.model.PaymentStatus
import com.example.ui.components.StatusPill
import com.example.ui.components.formatInr
import com.example.ui.theme.StatusClosedRed
import com.example.ui.theme.StatusOpenGreen
import com.example.ui.theme.StatusWarningAmber

@Composable
fun PaymentMethodSection(
    selectedMethod: PaymentMethod,
    orderAmount: Double,
    enabled: Boolean,
    onSelectMethod: (PaymentMethod) -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("payment_method_section"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = "Payment Method",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Payable amount: ${formatInr(orderAmount)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.testTag("payment_section_amount"),
                    )
                }
                Icon(
                    imageVector = Icons.Filled.Lock,
                    contentDescription = "Secure checkout",
                    tint = StatusOpenGreen,
                    modifier = Modifier.size(18.dp),
                )
            }

            PaymentMethod.entries.forEach { method ->
                val isSelected = method == selectedMethod
                val icon = paymentMethodIcon(method)
                val badge = when (method) {
                    PaymentMethod.UPI -> "UPI Apps"
                    PaymentMethod.RAZORPAY -> "Cards • UPI • NetBanking"
                    PaymentMethod.COD -> "Pay on Delivery"
                }

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f)
                    },
                    border = BorderStroke(
                        width = if (isSelected) 1.5.dp else 1.dp,
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.outlineVariant
                        },
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .selectable(
                            selected = isSelected,
                            enabled = enabled,
                            role = Role.RadioButton,
                            onClick = { onSelectMethod(method) },
                        )
                        .testTag("payment_option_${method.name}"),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        RadioButton(
                            selected = isSelected,
                            onClick = null,
                            enabled = enabled,
                        )
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isSelected) {
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant
                                    }
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = method.label,
                                tint = if (isSelected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = method.label,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            Text(
                                text = method.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = badge,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PaymentProcessingScreen(
    state: PaymentUiState.Processing,
    modifier: Modifier = Modifier,
) {
    BackHandler(enabled = true) {}

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("payment_processing_screen"),
        containerColor = MaterialTheme.colorScheme.background,
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Card(
                modifier = Modifier.widthIn(max = 460.dp).fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(56.dp),
                        strokeWidth = 4.dp,
                    )
                    StatusPill(
                        text = state.method.label,
                        backgroundColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Text(
                        text = state.statusLabel,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = formatInr(state.amount),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = state.detailLabel,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = "Please do not close the app while we confirm your payment status.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Composable
fun PaymentSuccessScreen(
    state: PaymentUiState.Success,
    onViewOrders: () -> Unit,
    onContinueShopping: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onContinueShopping)

    val isPaid = state.paymentStatus == PaymentStatus.PAID
    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("payment_success_screen"),
        containerColor = MaterialTheme.colorScheme.background,
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding()
                .padding(20.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 520.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = "Order Confirmed",
                    tint = StatusOpenGreen,
                    modifier = Modifier.size(72.dp),
                )
                Text(
                    text = if (isPaid) "Payment Verified & Order Placed" else "Order Confirmed",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = state.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        PaymentDetailRow(label = "Order Amount", value = formatInr(state.amount), highlight = true)
                        PaymentDetailRow(label = "Payment Method", value = state.method.label)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Payment Status",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            StatusPill(
                                text = state.paymentStatus.name,
                                backgroundColor = if (isPaid) {
                                    StatusOpenGreen.copy(alpha = 0.14f)
                                } else {
                                    StatusWarningAmber.copy(alpha = 0.14f)
                                },
                                contentColor = if (isPaid) StatusOpenGreen else StatusWarningAmber,
                            )
                        }
                        if (state.paymentId.isNotBlank()) {
                            PaymentDetailRow(label = "Payment ID", value = state.paymentId, monospace = true)
                        }
                        if (state.orderIds.isNotEmpty()) {
                            PaymentDetailRow(
                                label = if (state.orderIds.size == 1) "Order ID" else "Order IDs",
                                value = state.orderIds.joinToString(", ") { "#${it.take(8)}" },
                                monospace = true,
                            )
                        }
                    }
                }

                Button(
                    onClick = onViewOrders,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .testTag("payment_success_view_orders_button"),
                ) {
                    Text("View My Orders")
                }
                OutlinedButton(
                    onClick = onContinueShopping,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .testTag("payment_success_continue_button"),
                ) {
                    Text("Continue Shopping")
                }
            }
        }
    }
}

@Composable
fun PaymentFailureScreen(
    state: PaymentUiState.Failure,
    selectedMethod: PaymentMethod,
    onSelectMethod: (PaymentMethod) -> Unit,
    onRetry: () -> Unit,
    onBackToCart: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBackToCart)

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("payment_failure_screen"),
        containerColor = MaterialTheme.colorScheme.background,
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding()
                .padding(20.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 520.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.ErrorOutline,
                    contentDescription = state.title,
                    tint = if (state.isCancelled) StatusWarningAmber else StatusClosedRed,
                    modifier = Modifier.size(68.dp),
                )
                Text(
                    text = state.title,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = state.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        PaymentDetailRow(label = "Attempted Method", value = state.method.label)
                        PaymentDetailRow(label = "Order Amount", value = formatInr(state.amount), highlight = true)
                        HorizontalDivider()
                        Text(
                            text = "No order was confirmed for this payment attempt. You can retry or switch payment methods below.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "Switch Payment Method",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            PaymentMethod.entries.forEach { method ->
                                FilterChip(
                                    selected = selectedMethod == method,
                                    onClick = { onSelectMethod(method) },
                                    label = {
                                        Text(
                                            when (method) {
                                                PaymentMethod.UPI -> "UPI"
                                                PaymentMethod.RAZORPAY -> "Razorpay"
                                                PaymentMethod.COD -> "COD"
                                            }
                                        )
                                    },
                                    modifier = Modifier.testTag("failure_switch_${method.name}"),
                                )
                            }
                        }
                    }
                }

                if (state.canRetry) {
                    Button(
                        onClick = onRetry,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 50.dp)
                            .testTag("payment_failure_retry_button"),
                    ) {
                        Text(
                            if (selectedMethod == PaymentMethod.COD) {
                                "Place Cash on Delivery Order"
                            } else {
                                "Retry ${selectedMethod.label} (${formatInr(state.amount)})"
                            }
                        )
                    }
                }
                OutlinedButton(
                    onClick = onBackToCart,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .testTag("payment_failure_back_button"),
                ) {
                    Text("Back to Cart")
                }
            }
        }
    }
}

@Composable
fun OrderPaymentSummaryCard(
    order: Order,
    modifier: Modifier = Modifier,
) {
    val method = PaymentMethod.fromRaw(order.paymentMethod)
    val paymentStatus = resolvedOrderPaymentStatus(order)
    val statusColors = paymentStatusColors(paymentStatus)

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = paymentMethodIcon(method),
                    contentDescription = method.label,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Column {
                    Text(
                        text = method.label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = paymentStatusDisplayLabel(method, paymentStatus, order.paymentId),
                        style = MaterialTheme.typography.labelSmall,
                        color = statusColors.second,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
            StatusPill(
                text = paymentStatus.label.uppercase(),
                backgroundColor = statusColors.first,
                contentColor = statusColors.second,
            )
        }
    }
}

fun resolvedOrderPaymentStatus(order: Order): PaymentStatus {
    val orderStatus = OrderStatus.fromRaw(order.orderStatus)
    val explicit = order.paymentStatus.trim()
    if (explicit.isNotBlank()) {
        return PaymentStatus.fromRaw(explicit)
    }
    val method = PaymentMethod.fromRaw(order.paymentMethod)
    return when {
        orderStatus == OrderStatus.CANCELLED && method == PaymentMethod.COD -> PaymentStatus.CANCELLED
        orderStatus == OrderStatus.DELIVERED -> PaymentStatus.PAID
        else -> PaymentStatus.PENDING
    }
}

fun paymentStatusDisplayLabel(
    method: PaymentMethod,
    paymentStatus: PaymentStatus,
    paymentId: String = "",
): String {
    val base = when (paymentStatus) {
        PaymentStatus.PAID -> if (method == PaymentMethod.COD) "Paid (Cash Collected)" else "Paid Online"
        PaymentStatus.PENDING -> if (method == PaymentMethod.COD) "Pay on Delivery" else "Payment Pending"
        PaymentStatus.PROCESSING -> "Verifying Payment"
        PaymentStatus.FAILED -> "Payment Failed"
        PaymentStatus.CANCELLED -> "Payment Cancelled"
    }
    return if (paymentId.isNotBlank()) "$base • Ref: ${paymentId.take(14)}" else base
}

@Composable
fun paymentStatusColors(status: PaymentStatus): Pair<Color, Color> = when (status) {
    PaymentStatus.PAID -> StatusOpenGreen.copy(alpha = 0.14f) to StatusOpenGreen
    PaymentStatus.FAILED,
    PaymentStatus.CANCELLED -> StatusClosedRed.copy(alpha = 0.14f) to StatusClosedRed
    PaymentStatus.PENDING,
    PaymentStatus.PROCESSING -> StatusWarningAmber.copy(alpha = 0.14f) to StatusWarningAmber
}

fun paymentMethodIcon(method: PaymentMethod): ImageVector = when (method) {
    PaymentMethod.UPI -> Icons.Filled.AccountBalanceWallet
    PaymentMethod.RAZORPAY -> Icons.Filled.CreditCard
    PaymentMethod.COD -> Icons.Filled.LocalShipping
}

@Composable
private fun PaymentDetailRow(
    label: String,
    value: String,
    highlight: Boolean = false,
    monospace: Boolean = false,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            style = if (highlight) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
            fontWeight = if (highlight) FontWeight.Bold else FontWeight.SemiBold,
            fontFamily = if (monospace) FontFamily.Monospace else FontFamily.Default,
            color = if (highlight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        )
    }
}
