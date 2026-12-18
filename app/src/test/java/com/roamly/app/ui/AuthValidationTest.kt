package com.roamly.app.ui

import com.roamly.app.R
import com.roamly.app.model.AuthError
import com.roamly.app.model.AuthException
import com.roamly.app.ui.auth.MIN_PASSWORD_LENGTH
import com.roamly.app.ui.auth.authMessageRes
import com.roamly.app.ui.auth.messageRes
import com.roamly.app.ui.auth.validateEmail
import com.roamly.app.ui.auth.validateNewPassword
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class AuthValidationTest {

    @Test fun `bos e-posta istenir`() = assertEquals(R.string.error_email_required, validateEmail(""))

    @Test fun `gecersiz e-postalar reddedilir`() {
        listOf("ada", "ada@", "@site.com", "ada@site", "ada @site.com", "ada@site .com").forEach {
            assertEquals("'$it' reddedilmeli", R.string.error_email_invalid, validateEmail(it))
        }
    }

    @Test fun `gecerli e-postalar kabul edilir`() {
        listOf("ada@site.com", "ada+test@gmail.com", "a.b-c@alan.co.uk").forEach {
            assertNull("'$it' kabul edilmeli", validateEmail(it))
        }
    }

    @Test fun `sifre kurallari`() {
        assertEquals(R.string.error_password_required, validateNewPassword("", "x").first)
        assertEquals(R.string.error_password_too_short, validateNewPassword("a".repeat(MIN_PASSWORD_LENGTH - 1), "x").first)
        assertNull(validateNewPassword("a".repeat(MIN_PASSWORD_LENGTH), "x").first)
    }

    @Test fun `sifre tekrari eslesmeli`() {
        val pw = "guvenli-sifre"
        assertEquals(R.string.error_confirm_password_required, validateNewPassword(pw, "").second)
        assertEquals(R.string.error_passwords_mismatch, validateNewPassword(pw, "baska-sifre").second)
        assertNull(validateNewPassword(pw, pw).second)
    }

    @Test fun `her hata turunun Turkce bir mesaji var ve ham hata gosterilmez`() {
        AuthError.entries.forEach { assertNotNull(it.messageRes()) }
        assertEquals(R.string.error_unknown, RuntimeException("ham backend hatasi").authMessageRes())
        assertEquals(R.string.error_network, AuthException(AuthError.Network).authMessageRes())
    }
}
