package com.example.ui.auth

import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.functions.FirebaseFunctionsException

object CustomerAuthValidator {
    private val EMAIL_REGEX = Regex("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")

    fun validateFullName(fullName: String): String? {
        val clean = fullName.trim()
        return when {
            clean.isEmpty() -> "Full name is required."
            clean.length < 2 -> "Full name must be at least 2 characters."
            clean.length > 80 -> "Full name must be 80 characters or fewer."
            else -> null
        }
    }

    fun validateEmail(email: String): String? {
        val clean = email.trim()
        return when {
            clean.isEmpty() -> "Email address is required."
            clean.length > 150 -> "Email address is too long."
            !EMAIL_REGEX.matches(clean) -> "Please enter a valid email address."
            else -> null
        }
    }

    fun validatePhone(phone: String): String? {
        val clean = phone.trim()
        val digits = clean.filter { it.isDigit() }
        return when {
            clean.isEmpty() -> "Phone number is required."
            clean.length !in 7..20 -> "Phone number must be between 7 and 20 characters."
            digits.length !in 7..15 -> "Please enter a valid phone number."
            else -> null
        }
    }

    fun validateLoginPassword(password: String): String? {
        return when {
            password.isEmpty() -> "Password is required."
            password.length < 6 -> "Password must be at least 6 characters."
            else -> null
        }
    }

    fun validateRegistrationPassword(password: String): String? {
        val hasLetter = password.any { it.isLetter() }
        val hasDigit = password.any { it.isDigit() }
        return when {
            password.isEmpty() -> "Password is required."
            password.length < 8 -> "Password must be at least 8 characters."
            password.length > 128 -> "Password must be 128 characters or fewer."
            !hasLetter || !hasDigit -> "Password must include at least one letter and one number."
            else -> null
        }
    }

    fun validateConfirmPassword(password: String, confirmPassword: String): String? {
        return when {
            confirmPassword.isEmpty() -> "Please confirm your password."
            password != confirmPassword -> "Passwords do not match."
            else -> null
        }
    }

    fun validateShopName(shopName: String): String? {
        val clean = shopName.trim()
        return when {
            clean.isEmpty() -> "Shop name is required."
            clean.length < 2 -> "Shop name must be at least 2 characters."
            clean.length > 100 -> "Shop name must be 100 characters or fewer."
            else -> null
        }
    }

    fun validateAddress(address: String, label: String = "Address"): String? {
        val clean = address.trim()
        return when {
            clean.isEmpty() -> "$label is required."
            clean.length < 5 -> "$label must be at least 5 characters."
            clean.length > 300 -> "$label must be 300 characters or fewer."
            else -> null
        }
    }

    fun validateVehicleType(vehicleType: String): String? {
        val clean = vehicleType.trim()
        return when {
            clean.isEmpty() -> "Vehicle type is required."
            clean.length < 2 -> "Vehicle type must be at least 2 characters."
            clean.length > 40 -> "Vehicle type must be 40 characters or fewer."
            else -> null
        }
    }

    private val SHOP_ID_REGEX = Regex("^ABZ-SHOP-[0-9]+$")

    fun normalizeShopId(shopId: String): String = shopId.trim().uppercase()

    fun validateShopOwnerUniqueId(shopId: String): String? {
        val clean = normalizeShopId(shopId)
        return when {
            clean.isEmpty() -> "Shop Owner Unique ID is required."
            clean.length > 40 -> "Shop Owner Unique ID is too long."
            !SHOP_ID_REGEX.matches(clean) ->
                "Enter a valid Shop ID format (e.g., ABZ-SHOP-10001)."
            else -> null
        }
    }

    fun validateAdminCode(code: String): String? {
        val clean = code.trim()
        return when {
            clean.isEmpty() -> "Admin authorization code is required."
            clean.length < 4 -> "Please enter a valid admin authorization code."
            else -> null
        }
    }

    fun mapAuthErrorCode(errorCode: String?, fallbackMessage: String? = null): String {
        val cleanFallback = fallbackMessage?.trim().orEmpty()
        return when (errorCode) {
            "ERROR_EMAIL_ALREADY_IN_USE" ->
                "An account with this email already exists. Please log in instead."
            "ERROR_INVALID_EMAIL" ->
                "Please enter a valid email address."
            "ERROR_WRONG_PASSWORD", "ERROR_INVALID_CREDENTIAL" ->
                "Incorrect email or password. Please check your details and try again."
            "ERROR_USER_NOT_FOUND" ->
                "No account found with this email address. Please register first."
            "ERROR_USER_DISABLED" ->
                "This account has been disabled. Please contact support."
            "ERROR_WEAK_PASSWORD" ->
                "Password is too weak. Use at least 8 characters with letters and numbers."
            "ERROR_TOO_MANY_REQUESTS" ->
                "Too many attempts. Please wait a moment and try again."
            "ERROR_OPERATION_NOT_ALLOWED" ->
                "Email/password sign-in is not enabled in Firebase Authentication yet."
            else -> when {
                cleanFallback.contains("credential is incorrect", ignoreCase = true) ||
                    cleanFallback.contains("malformed or has expired", ignoreCase = true) ->
                    "Incorrect email or password. Please check your details and try again."
                cleanFallback.isNotBlank() -> cleanFallback
                else -> "Authentication failed. Please try again."
            }
        }
    }

    fun mapFunctionsException(e: FirebaseFunctionsException): String {
        val serverMsg = e.message?.trim()?.takeIf {
            it.isNotBlank() && !it.equals(e.code.name, ignoreCase = true)
        }
        return when (e.code) {
            FirebaseFunctionsException.Code.NOT_FOUND ->
                "Cloud Function not found (${e.code.name}): ${serverMsg ?: "Function is not deployed in asia-south1."}"
            FirebaseFunctionsException.Code.PERMISSION_DENIED ->
                "Cloud Function permission denied (${e.code.name}): ${serverMsg ?: "Permission denied."}"
            FirebaseFunctionsException.Code.INVALID_ARGUMENT ->
                serverMsg ?: "Please check your entered details and try again."
            FirebaseFunctionsException.Code.ALREADY_EXISTS ->
                serverMsg ?: "An account with these details already exists."
            FirebaseFunctionsException.Code.RESOURCE_EXHAUSTED ->
                serverMsg ?: "Too many attempts. Please wait a moment and try again."
            FirebaseFunctionsException.Code.FAILED_PRECONDITION ->
                "Cloud Function failed precondition (${e.code.name}): ${serverMsg ?: "Server configuration is incomplete."}"
            FirebaseFunctionsException.Code.UNAVAILABLE,
            FirebaseFunctionsException.Code.DEADLINE_EXCEEDED ->
                "Cloud Function unavailable (${e.code.name}): ${serverMsg ?: "Please check your connection and try again."}"
            else -> serverMsg ?: "Cloud Function error (${e.code.name}). Please try again."
        }
    }

    fun mapFirebaseException(e: Throwable): String {
        return when (e) {
            is FirebaseAuthUserCollisionException ->
                mapAuthErrorCode(e.errorCode, e.localizedMessage)
            is FirebaseAuthWeakPasswordException ->
                mapAuthErrorCode(e.errorCode, e.localizedMessage)
            is FirebaseAuthInvalidUserException ->
                mapAuthErrorCode(e.errorCode, e.localizedMessage)
            is FirebaseAuthInvalidCredentialsException ->
                mapAuthErrorCode(e.errorCode, e.localizedMessage)
            is FirebaseAuthException ->
                mapAuthErrorCode(e.errorCode, e.localizedMessage)
            is FirebaseFunctionsException ->
                mapFunctionsException(e)
            is FirebaseFirestoreException ->
                when (e.code) {
                    FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                        "Firestore permission denied (${e.code.name}): ${e.localizedMessage ?: "Missing or insufficient permissions."}"
                    FirebaseFirestoreException.Code.UNAVAILABLE ->
                        "Firestore unavailable (${e.code.name}): ${e.localizedMessage ?: "Network error. Please check your internet connection."}"
                    else -> "Firestore (${e.code.name}): ${e.localizedMessage ?: "Database error."}"
                }
            is FirebaseNetworkException ->
                "Network error: ${e.localizedMessage ?: "Please check your internet connection and try again."}"
            is FirebaseTooManyRequestsException ->
                "Too many attempts: ${e.localizedMessage ?: "Please wait a moment and try again."}"
            else -> {
                val msg = e.localizedMessage?.trim().orEmpty()
                when {
                    msg.contains("credential is incorrect", ignoreCase = true) ||
                        msg.contains("malformed or has expired", ignoreCase = true) ->
                        "Incorrect email or password. Please check your details and try again."
                    msg.isNotBlank() -> msg
                    else -> "Operation failed. Please try again."
                }
            }
        }
    }
}
