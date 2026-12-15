package com.example.ui.auth

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp

@Composable
fun AdminLoginScreen(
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
    registrationEnabled: Boolean = true,
) {
    RoleLoginScreenTemplate(
        portalTagPrefix = "admin",
        badgeIcon = Icons.Outlined.AdminPanelSettings,
        badgeDescription = "Administrator Account",
        title = "Admin Login",
        subtitle = "Authorized marketplace administrators only.",
        forgotDescription = "Enter the administrator email address to receive a password reset link.",
        registerPromptPrefix = "Have an admin authorization code? ",
        registerActionLabel = "Register",
        isBusy = isBusy,
        authError = authError,
        authNotice = authNotice,
        initialEmail = initialEmail,
        initialPassword = initialPassword,
        onBack = onBack,
        onLogin = onLogin,
        onClearSavedCredentials = onClearSavedCredentials,
        onForgotPassword = onForgotPassword,
        onNavigateToRegister = onNavigateToRegister,
        onClearFeedback = onClearFeedback,
        showRegisterOption = registrationEnabled,
    )
}

@Composable
fun AdminRegistrationScreen(
    isBusy: Boolean,
    authError: String?,
    onBack: () -> Unit,
    onCreateAccount: (
        registrationCode: String,
        fullName: String,
        email: String,
        phone: String,
        password: String,
        confirmPassword: String,
    ) -> Unit,
    onNavigateToLogin: () -> Unit,
    onClearFeedback: () -> Unit,
) {
    var registrationCode by rememberSaveable { mutableStateOf("") }
    var fullName by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var phone by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var confirmPassword by rememberSaveable { mutableStateOf("") }

    var codeVisible by rememberSaveable { mutableStateOf(false) }
    var passwordVisible by rememberSaveable { mutableStateOf(false) }
    var confirmPasswordVisible by rememberSaveable { mutableStateOf(false) }

    var codeError by rememberSaveable { mutableStateOf<String?>(null) }
    var nameError by rememberSaveable { mutableStateOf<String?>(null) }
    var emailError by rememberSaveable { mutableStateOf<String?>(null) }
    var phoneError by rememberSaveable { mutableStateOf<String?>(null) }
    var passwordError by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmPasswordError by rememberSaveable { mutableStateOf<String?>(null) }

    val focusManager = LocalFocusManager.current

    fun attemptRegister() {
        val cErr = CustomerAuthValidator.validateAdminCode(registrationCode)
        val nErr = CustomerAuthValidator.validateFullName(fullName)
        val eErr = CustomerAuthValidator.validateEmail(email)
        val phErr = CustomerAuthValidator.validatePhone(phone)
        val pwErr = CustomerAuthValidator.validateRegistrationPassword(password)
        val cpErr = CustomerAuthValidator.validateConfirmPassword(password, confirmPassword)

        codeError = cErr
        nameError = nErr
        emailError = eErr
        phoneError = phErr
        passwordError = pwErr
        confirmPasswordError = cpErr

        if (cErr == null && nErr == null && eErr == null && phErr == null && pwErr == null && cpErr == null) {
            focusManager.clearFocus()
            onCreateAccount(
                registrationCode.trim(),
                fullName.trim(),
                email.trim(),
                phone.trim(),
                password,
                confirmPassword,
            )
        }
    }

    RoleAuthScaffold(
        backTag = "admin_register_back_button",
        onBack = onBack,
        onClearFeedback = onClearFeedback,
    ) {
        Spacer(modifier = Modifier.height(10.dp))
        RoleAuthBadge(icon = Icons.Outlined.AdminPanelSettings, contentDescription = "Admin Registration")
        Spacer(modifier = Modifier.height(16.dp))
        RoleAuthHeader(
            title = "Admin Registration",
            subtitle = "Protected by server-side authorization code verification.",
            authError = authError,
            onClearFeedback = onClearFeedback,
        )
        Spacer(modifier = Modifier.height(20.dp))

        OutlinedTextField(
            value = registrationCode,
            onValueChange = {
                registrationCode = it
                if (codeError != null) codeError = null
                if (authError != null) onClearFeedback()
            },
            label = { Text("Admin Authorization Code") },
            placeholder = { Text("Enter secret code", color = CustomerSubtitleGray) },
            leadingIcon = { Icon(Icons.Outlined.Key, contentDescription = null) },
            trailingIcon = {
                IconButton(
                    onClick = { codeVisible = !codeVisible },
                    modifier = Modifier.testTag("admin_reg_toggle_code"),
                ) {
                    Icon(
                        imageVector = if (codeVisible) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                        contentDescription = if (codeVisible) "Hide code" else "Show code",
                    )
                }
            },
            visualTransformation = if (codeVisible) VisualTransformation.None else PasswordVisualTransformation(),
            isError = codeError != null,
            supportingText = codeError?.let { err -> { Text(err) } },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = customerTextFieldColors(),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                imeAction = ImeAction.Next,
            ),
            keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
            modifier = Modifier.fillMaxWidth().testTag("admin_reg_code_input"),
        )

        Spacer(modifier = Modifier.height(12.dp))

        OutlinedTextField(
            value = fullName,
            onValueChange = {
                fullName = it
                if (nameError != null) nameError = null
                if (authError != null) onClearFeedback()
            },
            label = { Text("Full Name") },
            placeholder = { Text("Enter your full name", color = CustomerSubtitleGray) },
            leadingIcon = { Icon(Icons.Outlined.Person, contentDescription = null) },
            isError = nameError != null,
            supportingText = nameError?.let { err -> { Text(err) } },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = customerTextFieldColors(),
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Words,
                imeAction = ImeAction.Next,
            ),
            keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
            modifier = Modifier.fillMaxWidth().testTag("admin_reg_name_input"),
        )

        Spacer(modifier = Modifier.height(12.dp))

        OutlinedTextField(
            value = email,
            onValueChange = {
                email = it
                if (emailError != null) emailError = null
                if (authError != null) onClearFeedback()
            },
            label = { Text("Email Address") },
            placeholder = { Text("admin@arunbazaar.in", color = CustomerSubtitleGray) },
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
            keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
            modifier = Modifier.fillMaxWidth().testTag("admin_reg_email_input"),
        )

        Spacer(modifier = Modifier.height(12.dp))

        OutlinedTextField(
            value = phone,
            onValueChange = {
                phone = it
                if (phoneError != null) phoneError = null
                if (authError != null) onClearFeedback()
            },
            label = { Text("Phone Number") },
            placeholder = { Text("10-digit mobile number", color = CustomerSubtitleGray) },
            leadingIcon = { Icon(Icons.Outlined.Phone, contentDescription = null) },
            isError = phoneError != null,
            supportingText = phoneError?.let { err -> { Text(err) } },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = customerTextFieldColors(),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Phone,
                imeAction = ImeAction.Next,
            ),
            keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
            modifier = Modifier.fillMaxWidth().testTag("admin_reg_phone_input"),
        )

        Spacer(modifier = Modifier.height(12.dp))

        OutlinedTextField(
            value = password,
            onValueChange = {
                password = it
                if (passwordError != null) passwordError = null
                if (confirmPasswordError != null && it == confirmPassword) confirmPasswordError = null
                if (authError != null) onClearFeedback()
            },
            label = { Text("Password") },
            placeholder = { Text("Min 8 chars, letters & numbers", color = CustomerSubtitleGray) },
            leadingIcon = { Icon(Icons.Outlined.Lock, contentDescription = null) },
            trailingIcon = {
                IconButton(
                    onClick = { passwordVisible = !passwordVisible },
                    modifier = Modifier.testTag("admin_reg_toggle_password"),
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
                imeAction = ImeAction.Next,
            ),
            keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
            modifier = Modifier.fillMaxWidth().testTag("admin_reg_password_input"),
        )

        Spacer(modifier = Modifier.height(12.dp))

        OutlinedTextField(
            value = confirmPassword,
            onValueChange = {
                confirmPassword = it
                if (confirmPasswordError != null) confirmPasswordError = null
                if (authError != null) onClearFeedback()
            },
            label = { Text("Confirm Password") },
            placeholder = { Text("Re-enter your password", color = CustomerSubtitleGray) },
            leadingIcon = { Icon(Icons.Outlined.Lock, contentDescription = null) },
            trailingIcon = {
                IconButton(
                    onClick = { confirmPasswordVisible = !confirmPasswordVisible },
                    modifier = Modifier.testTag("admin_reg_toggle_confirm_password"),
                ) {
                    Icon(
                        imageVector = if (confirmPasswordVisible) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                        contentDescription = if (confirmPasswordVisible) "Hide confirm password" else "Show confirm password",
                    )
                }
            },
            visualTransformation = if (confirmPasswordVisible) VisualTransformation.None else PasswordVisualTransformation(),
            isError = confirmPasswordError != null,
            supportingText = confirmPasswordError?.let { err -> { Text(err) } },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = customerTextFieldColors(),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { attemptRegister() }),
            modifier = Modifier.fillMaxWidth().testTag("admin_reg_confirm_password_input"),
        )

        Spacer(modifier = Modifier.height(22.dp))

        RolePrimaryButton(
            text = "Verify & Register Admin",
            isBusy = isBusy,
            testTag = "admin_reg_submit_button",
            onClick = { attemptRegister() },
        )

        Spacer(modifier = Modifier.weight(1f, fill = true))
        Spacer(modifier = Modifier.height(20.dp))

        RoleAuthBottomSwitch(
            prefixText = "Already an admin? ",
            actionText = "Login",
            enabled = !isBusy,
            testTag = "admin_go_to_login_button",
            onClick = {
                onClearFeedback()
                onNavigateToLogin()
            },
        )
        Spacer(modifier = Modifier.height(12.dp))
    }
}
