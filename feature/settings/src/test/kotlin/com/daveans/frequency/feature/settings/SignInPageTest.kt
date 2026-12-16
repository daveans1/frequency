package com.daveans.frequency.feature.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SignInPageTest {
    @Test
    fun `a channel's page config is read`() {
        val page = parseSignInPage("""{"d":"BRAND789||USER456","p":"BRAND789","v":"CgtWSVNJVE9S","s":"0"}""")
        assertEquals(SignInPage("BRAND789||USER456", "BRAND789", "CgtWSVNJVE9S", "0"), page)
    }

    @Test
    fun `the main profile has no delegated session`() {
        val page = parseSignInPage("""{"d":"USER456||","p":null,"v":"V","s":"1"}""")
        assertEquals("USER456||", page?.dataSyncId)
        assertNull(page?.delegatedSessionId)
        assertEquals("1", page?.sessionIndex)
    }

    @Test
    fun `a page without config gives nothing`() {
        assertNull(parseSignInPage("null"))
        assertNull(parseSignInPage("""{"d":null,"p":null,"v":"V","s":"0"}"""))
        assertNull(parseSignInPage("not json"))
        assertNull(parseSignInPage(null))
    }
}
