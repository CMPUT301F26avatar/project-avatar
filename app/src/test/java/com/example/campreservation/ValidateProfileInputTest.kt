/*
 * Checks validation messages and accepted input by calling the profile model's contact update method.
 */
package com.example.campreservation


import org.junit.Assert.*
import org.junit.Test

/** Records expected results for valid and invalid profile form input. */
class ValidateProfileInputTest {
    @Test fun blankName() = assertEquals("Name can not be left empty", validationError("  ", "a@b.com"))
    @Test fun blankEmail() = assertEquals("Email can not be left empty", validationError("Sam", ""))
    @Test fun missingAt() = assertEquals("Enter a valid email address", validationError("Sam", "sam.example.com"))
    @Test fun missingDomainDot() = assertEquals("Enter a valid email address", validationError("Sam", "sam@example"))
    @Test fun spaceInside() = assertEquals("Enter a valid email address", validationError("Sam", "sa m@example.com"))
    @Test fun validSimple() = assertNull(validationError("Sam", "sam@example.com"))
    @Test fun validPlusAndSubdomain() = assertNull(validationError("Sam", "sam+camp@mail.uni.ca"))
    @Test fun validWithTrailingSpace() = assertNull(validationError("Sam", "sam@example.com "))

    private fun validationError(name: String, email: String): String? = try {
        Profile().updateInfo(name, email)
        null
    } catch (error: IllegalArgumentException) {
        requireNotNull(error.message)
    }
}
