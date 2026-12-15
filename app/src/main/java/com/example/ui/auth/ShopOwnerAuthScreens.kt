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
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.Storefront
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
fun ShopOwnerLoginScreen(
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
    RoleLoginScreenTemplate(
        portalTagPrefix = "shop",
        badgeIcon = Icons.Outlined.Storefront,
        badgeDescription = "Shop Owner Account",
        title = "Shop Owner Login",
        subtitle = "Welcome back! Sign in to manage your shop and orders.",
        forgotDescription = "Enter the email address registered with your shop owner account and we'll send a password reset link.",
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
    )
}

@Composable
fun ShopOwnerRegistrationScreen(
    isBusy: Boolean,
    authError: String?,
    onBack: () -> Unit,
    onCreateAccount: (
        fullName: String,
        shopName: String,
        email: String,
        phone: String,
        shopAddress: String,
        password: String,
        confirmPassword: String,
    ) -> Unit,
    onNavigateToLogin: () -> Unit,
    onClearFeedback: () -> Unit,
) {
    var fullName by rememberSaveable { mutableStateOf("") }
    var shopName by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var phone by rememberSaveable { mutableStateOf("") }
    var shopAddress by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var confirmPassword by rememberSaveable { mutableStateOf("") }

    var passwordVisible by rememberSaveable { mutableStateOf(false) }
    var confirmPasswordVisible by rememberSaveable { mutableStateOf(false) }

    var nameError by rememberSaveable { mutableStateOf<String?>(null) }
    var shopNameError by rememberSaveable { mutableStateOf<String?>(null) }
    var emailError by rememberSaveable { mutableStateOf<String?>(null) }
    var phoneError by rememberSaveable { mutableStateOf<String?>(null) }
    var addressError by rememberSaveable { mutableStateOf<String?>(null) }
    var passwordError by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmPasswordError by rememberSaveable { mutableStateOf<String?>(null) }

    val focusManager = LocalFocusManager.current

    fun attemptRegister() {
        val nErr = CustomerAuthValidator.validateFullName(fullName)
        val sErr = CustomerAuthValidator.validateShopName(shopName)
        val eErr = CustomerAuthValidator.validateEmail(email)
        val phErr = CustomerAuthValidator.validatePhone(phone)
        val aErr = CustomerAuthValidator.validateAddress(shopAddress, "Shop address")
        val pwErr = CustomerAuthValidator.validateRegistrationPassword(password)
        val cpErr = CustomerAuthValidator.validateConfirmPassword(password, confirmPassword)

        nameError = nErr
        shopNameError = sErr
        emailError = eErr
        phoneError = phErr
        addressError = aErr
        passwordError = pwErr
        confirmPasswordError = cpErr

        if (nErr == null && sErr == null && eErr == null && phErr == null && aErr == null && pwErr == null && cpErr == null) {
            focusManager.clearFocus()
            onCreateAccount(
                fullName.trim(),
                shopName.trim(),
                email.trim(),
                phone.trim(),
                shopAddress.trim(),
                password,
                confirmPassword,
            )
        }
    }

    RoleAuthScaffold(
        backTag = "shop_register_back_button",
        onBack = onBack,
        onClearFeedback = onClearFeedback,
    ) {
        Spacer(modifier = Modifier.height(10.dp))
        RoleAuthBadge(icon = Icons.Outlined.Storefront, contentDescription = "Register Shop")
        Spacer(modifier = Modifier.height(16.dp))
        RoleAuthHeader(
            title = "Create Shop Account",
            subtitle = "Submit your store details. Admin approval is required before selling.",
            authError = authError,
            onClearFeedback = onClearFeedback,
        )
        Spacer(modifier = Modifier.height(20.dp))

        OutlinedTextField(
            value = fullName,
            onValueChange = {
                fullName = it
                if (nameError != null) nameError = null
                if (authError != null) onClearFeedback()
            },
            label = { Text("Full Name") },
            placeholder = { Text("Owner full name", color = CustomerSubtitleGray) },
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
            modifier = Modifier.fillMaxWidth().testTag("shop_reg_name_input"),
        )

        Spacer(modifier = Modifier.height(12.dp))

        OutlinedTextField(
            value = shopName,
            onValueChange = {
                shopName = it
                if (shopNameError != null) shopNameError = null
                if (authError != null) onClearFeedback()
            },
            label = { Text("Shop Name") },
            placeholder = { Text("e.g. Arun Fresh Mart", color = CustomerSubtitleGray) },
            leadingIcon = { Icon(Icons.Outlined.Storefront, contentDescription = null) },
            isError = shopNameError != null,
            supportingText = shopNameError?.let { err -> { Text(err) } },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = customerTextFieldColors(),
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Words,
                imeAction = ImeAction.Next,
            ),
            keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
            modifier = Modifier.fillMaxWidth().testTag("shop_reg_shop_name_input"),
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
            placeholder = { Text("shop@example.com", color = CustomerSubtitleGray) },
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
            modifier = Modifier.fillMaxWidth().testTag("shop_reg_email_input"),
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
            modifier = Modifier.fillMaxWidth().testTag("shop_reg_phone_input"),
        )

        Spacer(modifier = Modifier.height(12.dp))

        OutlinedTextField(
            value = shopAddress,
            onValueChange = {
                shopAddress = it
                if (addressError != null) addressError = null
                if (authError != null) onClearFeedback()
            },
            label = { Text("Shop Address") },
            placeholder = { Text("Street, area, landmark, city", color = CustomerSubtitleGray) },
            leadingIcon = { Icon(Icons.Outlined.LocationOn, contentDescription = null) },
            isError = addressError != null,
            supportingText = addressError?.let { err -> { Text(err) } },
            minLines = 2,
            maxLines = 3,
            shape = RoundedCornerShape(14.dp),
            colors = customerTextFieldColors(),
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Sentences,
                imeAction = ImeAction.Next,
            ),
            keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
            modifier = Modifier.fillMaxWidth().testTag("shop_reg_address_input"),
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
                    modifier = Modifier.testTag("shop_reg_toggle_password"),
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
            modifier = Modifier.fillMaxWidth().testTag("shop_reg_password_input"),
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
                    modifier = Modifier.testTag("shop_reg_toggle_confirm_password"),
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
            modifier = Modifier.fillMaxWidth().testTag("shop_reg_confirm_password_input"),
        )

        Spacer(modifier = Modifier.height(22.dp))

        RolePrimaryButton(
            text = "Create Shop Account",
            isBusy = isBusy,
            testTag = "shop_reg_submit_button",
            onClick = { attemptRegister() },
        )

        Spacer(modifier = Modifier.weight(1f, fill = true))
        Spacer(modifier = Modifier.height(20.dp))

        RoleAuthBottomSwitch(
            prefixText = "Already have an account? ",
            actionText = "Login",
            enabled = !isBusy,
            testTag = "shop_go_to_login_button",
            onClick = {
                onClearFeedback()
                onNavigateToLogin()
            },
        )
        Spacer(modifier = Modifier.height(12.dp))
    }
}
