package io.github.tsjworldcode.hailuome.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WebOriginTest {
    @Test
    fun acceptsHttpsAndStripsTrailingSlash() {
        val result = WebOrigin.parse("https://hailuo-web-demo.workers.dev/")
        assertTrue(result is NodeUrlResult.Ok)
        result as NodeUrlResult.Ok
        assertEquals(
            "https://hailuo-web-demo.workers.dev",
            result.node.origin,
        )
        assertTrue(!result.node.ignoredPathOrQuery)
    }

    @Test
    fun acceptsLegacyPagesDevOriginDuringMigration() {
        val result = WebOrigin.parse("https://hailuo-web-demo.pages.dev/") as NodeUrlResult.Ok
        assertEquals("https://hailuo-web-demo.pages.dev", result.node.origin)
    }

    @Test
    fun addsHttpsWhenSchemeMissingAndLowercasesHost() {
        val result = WebOrigin.parse("  Example.COM  ") as NodeUrlResult.Ok
        assertEquals("https://example.com", result.node.origin)
        assertEquals("example.com", result.node.host)
    }

    @Test
    fun keepsNonDefaultPortAndDropsDefaultPort() {
        assertEquals(
            "https://example.com:8443",
            (WebOrigin.parse("https://example.com:8443/") as NodeUrlResult.Ok).node.origin,
        )
        assertEquals(
            "https://example.com",
            (WebOrigin.parse("https://example.com:443/") as NodeUrlResult.Ok).node.origin,
        )
    }

    @Test
    fun rejectsPlainHttpOutsideDebugLocalHosts() {
        assertTrue(WebOrigin.parse("http://example.com") is NodeUrlResult.Error)
        assertTrue(WebOrigin.parse("http://localhost:8788") is NodeUrlResult.Error)
        val debugLocal = WebOrigin.parse("http://localhost:8788", allowLocalHttp = true)
        assertTrue(debugLocal is NodeUrlResult.Ok)
        assertEquals("http://localhost:8788", (debugLocal as NodeUrlResult.Ok).node.origin)
    }

    @Test
    fun rejectsEmbeddedCredentials() {
        assertTrue(WebOrigin.parse("https://user:pass@example.com") is NodeUrlResult.Error)
        assertTrue(WebOrigin.parse("https://user@example.com") is NodeUrlResult.Error)
    }

    @Test
    fun rejectsUnsupportedSchemeAndInvalidInput() {
        assertTrue(WebOrigin.parse("") is NodeUrlResult.Error)
        assertTrue(WebOrigin.parse("   ") is NodeUrlResult.Error)
        assertTrue(WebOrigin.parse("https://exa mple.com") is NodeUrlResult.Error)
        assertTrue(WebOrigin.parse("ftp://example.com") is NodeUrlResult.Error)
        assertTrue(WebOrigin.parse("https://") is NodeUrlResult.Error)
    }

    @Test
    fun stripsPathQueryAndFragmentToSiteRoot() {
        val result = WebOrigin.parse("https://example.com/composer/?a=1#top") as NodeUrlResult.Ok
        assertEquals("https://example.com", result.node.origin)
        assertTrue(result.node.ignoredPathOrQuery)
    }
}
