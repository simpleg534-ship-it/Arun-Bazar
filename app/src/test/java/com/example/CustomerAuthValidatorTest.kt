package com.example

import com.example.ui.auth.CustomerAuthValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomerAuthValidatorTest {

    @Test
    fun `full name validation rejects blank or single char and accepts valid name`() {
        assertNotNull(CustomerAuthValidator.validateFullName(""))
        assertNotNull(CustomerAuthValidator.validateFullName("A"))
        assertNotNull(CustomerAuthValidator.validateFullName("A".repeat(81)))
        assertNull(CustomerAuthValidator.validateFullName("Arun Sharma"))
    }

    @Test
    fun `email validation checks format and length`() {
        assertNotNull(CustomerAuthValidator.validateEmail(""))
        assertNotNull(CustomerAuthValidator.validateEmail("invalid-email"))
        assertNotNull(CustomerAuthValidator.validateEmail("user@domain"))
        assertNull(CustomerAuthValidator.validateEmail("customer@arunbazaar.in"))
    }

    @Test
    fun `phone validation accepts 10 digit or E164 and rejects invalid`() {
        assertNotNull(CustomerAuthValidator.validatePhone(""))
        assertNotNull(CustomerAuthValidator.validatePhone("12345"))
        assertNull(CustomerAuthValidator.validatePhone("9876543210"))
        assertNull(CustomerAuthValidator.validatePhone("+91 9876543210"))
    }

    @Test
    fun `registration password requires length letter and digit`() {
        assertNotNull(CustomerAuthValidator.validateRegistrationPassword(""))
        assertNotNull(CustomerAuthValidator.validateRegistrationPassword("Abc12"))
        assertNotNull(CustomerAuthValidator.validateRegistrationPassword("onlyletters"))
        assertNotNull(CustomerAuthValidator.validateRegistrationPassword("12345678"))
        assertNull(CustomerAuthValidator.validateRegistrationPassword("Arun2026"))
    }

    @Test
    fun `confirm password requires matching password`() {
        assertNotNull(CustomerAuthValidator.validateConfirmPassword("Arun2026", ""))
        assertNotNull(CustomerAuthValidator.validateConfirmPassword("Arun2026", "Arun2025"))
        assertNull(CustomerAuthValidator.validateConfirmPassword("Arun2026", "Arun2026"))
    }

    @Test
    fun `firebase auth error codes map to friendly messages`() {
        assertTrue(
            CustomerAuthValidator.mapAuthErrorCode("ERROR_EMAIL_ALREADY_IN_USE")
                .contains("already exists", ignoreCase = true)
        )
        assertTrue(
            CustomerAuthValidator.mapAuthErrorCode("ERROR_WRONG_PASSWORD")
                .contains("incorrect", ignoreCase = true)
        )
        assertTrue(
            CustomerAuthValidator.mapAuthErrorCode("ERROR_USER_NOT_FOUND")
                .contains("no account", ignoreCase = true)
        )
        assertEquals(
            "Please enter a valid email address.",
            CustomerAuthValidator.mapAuthErrorCode("ERROR_INVALID_EMAIL")
        )
    }

    @Test
    fun `shop owner and delivery partner field validators reject invalid values and accept valid values`() {
        assertNotNull(CustomerAuthValidator.validateShopName(""))
        assertNotNull(CustomerAuthValidator.validateShopName("A"))
        assertNull(CustomerAuthValidator.validateShopName("Arun Fresh Mart"))

        assertNotNull(CustomerAuthValidator.validateAddress("", "Shop address"))
        assertNotNull(CustomerAuthValidator.validateAddress("123", "Shop address"))
        assertNull(CustomerAuthValidator.validateAddress("12 MG Road, Bengaluru", "Shop address"))

        assertNotNull(CustomerAuthValidator.validateVehicleType(""))
        assertNotNull(CustomerAuthValidator.validateVehicleType("B"))
        assertNull(CustomerAuthValidator.validateVehicleType("Bike"))

        assertNotNull(CustomerAuthValidator.validateAdminCode(""))
        assertNotNull(CustomerAuthValidator.validateAdminCode("123"))
        assertNull(CustomerAuthValidator.validateAdminCode("ADMIN-SECRET-CODE"))
    }

    @Test
    fun `shop owner unique id validator normalizes case and enforces ABZ-SHOP format`() {
        assertEquals("ABZ-SHOP-10001", CustomerAuthValidator.normalizeShopId("  abz-shop-10001  "))
        assertNotNull(CustomerAuthValidator.validateShopOwnerUniqueId(""))
        assertNotNull(CustomerAuthValidator.validateShopOwnerUniqueId("SHOP-10001"))
        assertNotNull(CustomerAuthValidator.validateShopOwnerUniqueId("ABZ-SHOP-ABC"))
        assertNull(CustomerAuthValidator.validateShopOwnerUniqueId("abz-shop-10001"))
        assertNull(CustomerAuthValidator.validateShopOwnerUniqueId("ABZ-SHOP-10001"))
    }
}
