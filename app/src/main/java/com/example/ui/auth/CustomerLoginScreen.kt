package com.example.ui.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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

internal val CustomerOrange = Color(0xFFFF681A)
internal val CustomerLightOrange = Color(0xFFFFEDE3)
internal val CustomerHeadingBlack = Color(0xFF111827)
internal val CustomerSubtitleGray = Color(0xFF6B7280)
internal val CustomerInputBorder = Color(0xFF27272A)
internal val CustomerSuccessGreen = Color(0xFF15803D)

@Composable
internal fun customerTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = CustomerHeadingBlack,
    unfocusedTextColor = CustomerHeadingBlack,
    focusedBorderColor = CustomerOrange,
    unfocusedBorderColor = CustomerInputBorder,
    errorBorderColor = MaterialTheme.colorScheme.error,
    focusedLabelColor = CustomerOrange,
    unfocusedLabelColor = CustomerSubtitleGray,
    focusedLeadingIconColor = CustomerOrange,
    unfocusedLeadingIconColor = CustomerSubtitleGray,
    focusedTrailingIconColor = CustomerHeadingBlack,
    unfocusedTrailingIconColor = CustomerSubtitleGray,
    cursorColor = CustomerOrange,
    focusedContainerColor = Color.White,
    unfocusedContainerColor = Color.White,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CustomerLoginScreen(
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
) {
    var email by rememberSaveable(initialEmail) { mutableStateOf(initialEmail) }
    var password by rememberSaveable(initialPassword) { mutableStateOf(initialPassword) }
    var passwordVisible by rememberSaveable(initialEmail, initialPassword) { mutableStateOf(false) }

    var emailError by rememberSaveable(initialEmail) { mutableStateOf<String?>(null) }
    var passwordError by rememberSaveable(initialPassword) { mutableStateOf<String?>(null) }

    var showForgotDialog by rememberSaveable { mutableStateOf(false) }
    var resetEmail by rememberSaveable { mutableStateOf("") }
    var resetEmailError by rememberSaveable { mutableStateOf<String?>(null) }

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
                        .testTag("customer_login_back_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = CustomerHeadingBlack,
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(CustomerLightOrange),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Person,
                        contentDescription = "Customer Account",
                        tint = CustomerOrange,
                        modifier = Modifier.size(38.dp),
                    )
                }

                Spacer(modifier = Modifier.height(22.dp))

                Text(
                    text = "Customer Login",
                    fontSize = 28.sp,
                    lineHeight = 34.sp,
                    fontWeight = FontWeight.Bold,
                    color = CustomerHeadingBlack,
                )

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = "Welcome back! Please sign in to continue.",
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
                                contentDescription = "Success",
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
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.Email,
                            contentDescription = null,
                        )
                    },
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
                        .testTag("customer_login_email_input"),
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
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.Lock,
                            contentDescription = null,
                        )
                    },
                    trailingIcon = {
                        IconButton(
                            onClick = { passwordVisible = !passwordVisible },
                            modifier = Modifier.testTag("customer_login_toggle_password"),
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
                        .testTag("customer_login_password_input"),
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
                                .testTag("customer_clear_saved_credentials_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = null,
                                tint = CustomerSubtitleGray,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.size(6.dp))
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
                            .testTag("customer_forgot_password_button"),
                    ) {
                        Text(
                            text = "Forgot Password?",
                            color = CustomerOrange,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Button(
                    onClick = { attemptLogin() },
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
                        .testTag("customer_login_submit_button"),
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            color = Color.White,
                            strokeWidth = 2.5.dp,
                        )
                    } else {
                        Text(
                            text = "Login",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }

                Spacer(modifier = Modifier.weight(1f, fill = true))
                Spacer(modifier = Modifier.height(24.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(enabled = !isBusy) {
                            onClearFeedback()
                            onNavigateToRegister()
                        }
                        .padding(vertical = 12.dp)
                        .testTag("customer_go_to_register_button"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = buildAnnotatedString {
                            withStyle(SpanStyle(color = CustomerSubtitleGray)) {
                                append("Don't have an account? ")
                            }
                            withStyle(SpanStyle(color = CustomerOrange, fontWeight = FontWeight.Bold)) {
                                append("Register")
                            }
                        },
                        fontSize = 15.sp,
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
            }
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
                        text = "Enter the email address registered with your customer account and we'll send a password reset link.",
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
                        leadingIcon = {
                            Icon(Icons.Outlined.Email, contentDescription = null)
                        },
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
                            .testTag("customer_forgot_email_input"),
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
                    modifier = Modifier.testTag("customer_forgot_send_button"),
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
