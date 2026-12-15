package com.example.ui.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.ErrorBanner

@Composable
internal fun RoleAuthScaffold(
    backTag: String,
    onBack: () -> Unit,
    onClearFeedback: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Scaffold(
        containerColor = Color.White,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.White)
                .padding(innerPadding)
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding(),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 520.dp)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 12.dp),
            ) {
                IconButton(
                    onClick = {
                        onClearFeedback()
                        onBack()
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag(backTag),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = CustomerHeadingBlack,
                    )
                }
                content()
            }
        }
    }
}

@Composable
internal fun RoleAuthBadge(
    icon: ImageVector,
    contentDescription: String,
) {
    Box(
        modifier = Modifier
            .size(72.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(CustomerLightOrange),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = CustomerOrange,
            modifier = Modifier.size(38.dp),
        )
    }
}

@Composable
internal fun RoleAuthHeader(
    title: String,
    subtitle: String,
    authError: String?,
    authNotice: String? = null,
    onClearFeedback: () -> Unit,
) {
    Text(
        text = title,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        fontWeight = FontWeight.Bold,
        color = CustomerHeadingBlack,
    )
    Spacer(modifier = Modifier.height(8.dp))
    Text(
        text = subtitle,
        fontSize = 15.sp,
        lineHeight = 22.sp,
        color = CustomerSubtitleGray,
    )

    if (!authError.isNullOrBlank()) {
        Spacer(modifier = Modifier.height(16.dp))
        ErrorBanner(
            message = authError,
            onDismiss = onClearFeedback,
        )
    }

    if (!authNotice.isNullOrBlank()) {
        Spacer(modifier = Modifier.height(16.dp))
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = CustomerSuccessGreen.copy(alpha = 0.1f),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = "Notice",
                    tint = CustomerSuccessGreen,
                )
                Text(
                    text = authNotice,
                    style = MaterialTheme.typography.bodyMedium,
                    color = CustomerSuccessGreen,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
internal fun RolePrimaryButton(
    text: String,
    isBusy: Boolean,
    testTag: String,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        enabled = !isBusy,
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = CustomerOrange,
            contentColor = Color.White,
            disabledContainerColor = CustomerOrange.copy(alpha = 0.6f),
            disabledContentColor = Color.White,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .testTag(testTag),
    ) {
        if (isBusy) {
            CircularProgressIndicator(
                modifier = Modifier.size(22.dp),
                color = Color.White,
                strokeWidth = 2.5.dp,
            )
        } else {
            Text(
                text = text,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
internal fun RoleAuthBottomSwitch(
    prefixText: String,
    actionText: String,
    enabled: Boolean,
    testTag: String,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 12.dp)
            .testTag(testTag),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = buildAnnotatedString {
                withStyle(SpanStyle(color = CustomerSubtitleGray)) {
                    append(prefixText)
                }
                withStyle(SpanStyle(color = CustomerOrange, fontWeight = FontWeight.Bold)) {
                    append(actionText)
                }
            },
            fontSize = 15.sp,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RoleLoginScreenTemplate(
    portalTagPrefix: String,
    badgeIcon: ImageVector,
    badgeDescription: String,
    title: String,
    subtitle: String,
    forgotDescription: String,
    registerPromptPrefix: String = "Don't have an account? ",
    registerActionLabel: String = "Register",
    isBusy: Boolean,
    authError: String?,
    authNotice: String?,
    initialEmail: String = "",
    initialPassword: String = "",
    onBack: () -> Unit,
    onLogin: (email: String, password: String) -> Unit,
    onClearSavedCredentials: (() -> Unit)? = null,
    onForgotPassword: (email: String) -> Unit,
    onNavigateToRegister: () -> Unit,
    onClearFeedback: () -> Unit,
    showRegisterOption: Boolean = true,
) {
    var email by rememberSaveable(portalTagPrefix, initialEmail) { mutableStateOf(initialEmail) }
    var password by rememberSaveable(portalTagPrefix, initialPassword) { mutableStateOf(initialPassword) }
    var passwordVisible by rememberSaveable(portalTagPrefix, initialEmail, initialPassword) { mutableStateOf(false) }

    var emailError by rememberSaveable(portalTagPrefix, initialEmail) { mutableStateOf<String?>(null) }
    var passwordError by rememberSaveable(portalTagPrefix, initialPassword) { mutableStateOf<String?>(null) }

    var showForgotDialog by rememberSaveable(portalTagPrefix) { mutableStateOf(false) }
    var resetEmail by rememberSaveable(portalTagPrefix) { mutableStateOf("") }
    var resetEmailError by rememberSaveable(portalTagPrefix) { mutableStateOf<String?>(null) }

    val focusManager = LocalFocusManager.current
    val hasSavedCredentials = (initialEmail.isNotBlank() || initialPassword.isNotBlank()) &&
        onClearSavedCredentials != null

    fun attemptLogin() {
        val eErr = CustomerAuthValidator.validateEmail(email)
        val pErr = CustomerAuthValidator.validateLoginPassword(password)
        emailError = eErr
        passwordError = pErr
        if (eErr == null && pErr == null) {
            focusManager.clearFocus()
            onLogin(email.trim(), password)
        }
    }

    RoleAuthScaffold(
        backTag = "${portalTagPrefix}_login_back_button",
        onBack = onBack,
        onClearFeedback = onClearFeedback,
    ) {
        Spacer(modifier = Modifier.height(16.dp))
        RoleAuthBadge(icon = badgeIcon, contentDescription = badgeDescription)
        Spacer(modifier = Modifier.height(22.dp))
        RoleAuthHeader(
            title = title,
            subtitle = subtitle,
            authError = authError,
            authNotice = authNotice,
            onClearFeedback = onClearFeedback,
        )
        Spacer(modifier = Modifier.height(24.dp))

        OutlinedTextField(
            value = email,
            onValueChange = {
                email = it
                if (emailError != null) emailError = null
                if (authError != null) onClearFeedback()
            },
            label = { Text("Email Address") },
            placeholder = { Text("you@example.com", color = CustomerSubtitleGray) },
            leadingIcon = { Icon(Icons.Outlined.Email, contentDescription = null) },
            isError = emailError != null,
            supportingText = emailError?.let { err -> { Text(err) } },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = customerTextFieldColors(),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Email,
                imeAction = ImeAction.Next,
            ),
            keyboardActions = KeyboardActions(
                onNext = { focusManager.moveFocus(FocusDirection.Down) }
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("${portalTagPrefix}_login_email_input"),
        )

        Spacer(modifier = Modifier.height(14.dp))

        OutlinedTextField(
            value = password,
            onValueChange = {
                password = it
                if (passwordError != null) passwordError = null
                if (authError != null) onClearFeedback()
            },
            label = { Text("Password") },
            placeholder = { Text("Enter your password", color = CustomerSubtitleGray) },
            leadingIcon = { Icon(Icons.Outlined.Lock, contentDescription = null) },
            trailingIcon = {
                IconButton(
                    onClick = { passwordVisible = !passwordVisible },
                    modifier = Modifier.testTag("${portalTagPrefix}_login_toggle_password"),
                ) {
                    Icon(
                        imageVector = if (passwordVisible) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                        contentDescription = if (passwordVisible) "Hide password" else "Show password",
                    )
                }
            },
            visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
            isError = passwordError != null,
            supportingText = passwordError?.let { err -> { Text(err) } },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = customerTextFieldColors(),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(
                onDone = { attemptLogin() }
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("${portalTagPrefix}_login_password_input"),
        )

        Spacer(modifier = Modifier.height(6.dp))

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = if (hasSavedCredentials) {
                Arrangement.SpaceBetween
            } else {
                Arrangement.End
            },
            verticalArrangement = Arrangement.Center,
        ) {
            if (hasSavedCredentials) {
                TextButton(
                    onClick = {
                        email = ""
                        password = ""
                        emailError = null
                        passwordError = null
                        onClearFeedback()
                        onClearSavedCredentials?.invoke()
                    },
                    enabled = !isBusy,
                    modifier = Modifier
                        .align(Alignment.CenterVertically)
                        .minimumInteractiveComponentSize()
                        .testTag("${portalTagPrefix}_clear_saved_credentials_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = null,
                        tint = CustomerSubtitleGray,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Clear Saved Login",
                        color = CustomerSubtitleGray,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
            TextButton(
                onClick = {
                    resetEmail = email.trim()
                    resetEmailError = null
                    onClearFeedback()
                    showForgotDialog = true
                },
                enabled = !isBusy,
                modifier = Modifier
                    .align(Alignment.CenterVertically)
                    .minimumInteractiveComponentSize()
                    .testTag("${portalTagPrefix}_forgot_password_button"),
            ) {
                Text(
                    text = "Forgot Password?",
                    color = CustomerOrange,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        RolePrimaryButton(
            text = "Login",
            isBusy = isBusy,
            testTag = "${portalTagPrefix}_login_submit_button",
            onClick = { attemptLogin() },
        )

        if (showRegisterOption) {
            Spacer(modifier = Modifier.weight(1f, fill = true))
            Spacer(modifier = Modifier.height(24.dp))

            RoleAuthBottomSwitch(
                prefixText = registerPromptPrefix,
                actionText = registerActionLabel,
                enabled = !isBusy,
                testTag = "${portalTagPrefix}_go_to_register_button",
                onClick = {
                    onClearFeedback()
                    onNavigateToRegister()
                },
            )
            Spacer(modifier = Modifier.height(12.dp))
        } else {
            Spacer(modifier = Modifier.height(24.dp))
        }
    }

    if (showForgotDialog) {
        AlertDialog(
            onDismissRequest = { if (!isBusy) showForgotDialog = false },
            containerColor = Color.White,
            title = {
                Text(
                    text = "Reset Password",
                    fontWeight = FontWeight.Bold,
                    color = CustomerHeadingBlack,
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = forgotDescription,
                        style = MaterialTheme.typography.bodyMedium,
                        color = CustomerSubtitleGray,
                    )
                    OutlinedTextField(
                        value = resetEmail,
                        onValueChange = {
                            resetEmail = it
                            if (resetEmailError != null) resetEmailError = null
                        },
                        label = { Text("Email Address") },
                        leadingIcon = { Icon(Icons.Outlined.Email, contentDescription = null) },
                        isError = resetEmailError != null,
                        supportingText = resetEmailError?.let { err -> { Text(err) } },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = customerTextFieldColors(),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Email,
                            imeAction = ImeAction.Done,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("${portalTagPrefix}_forgot_email_input"),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val err = CustomerAuthValidator.validateEmail(resetEmail)
                        if (err != null) {
                            resetEmailError = err
                        } else {
                            showForgotDialog = false
                            onForgotPassword(resetEmail.trim())
                        }
                    },
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CustomerOrange,
                        contentColor = Color.White,
                    ),
                    modifier = Modifier.testTag("${portalTagPrefix}_forgot_send_button"),
                ) {
                    Text("Send Reset Link")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showForgotDialog = false },
                    enabled = !isBusy,
                ) {
                    Text("Cancel", color = CustomerSubtitleGray)
                }
            },
        )
    }
}
