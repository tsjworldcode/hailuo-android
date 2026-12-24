package io.github.tsjworldcode.hailuome.web

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WebViewVersionPolicyTest {
    @Test
    fun parsesMajorFromVersionName() {
        assertEquals(133, WebViewVersionPolicy.parseMajor("133.0.6943.137"))
        assertEquals(74, WebViewVersionPolicy.parseMajor("74.0.3729.185"))
        assertEquals(100, WebViewVersionPolicy.parseMajor("100"))
        assertEquals(null, WebViewVersionPolicy.parseMajor(null))
        assertEquals(null, WebViewVersionPolicy.parseMajor("dev-build"))
    }

    @Test
    fun rejectsOldWebViewAndAcceptsThreshold() {
        assertFalse(WebViewVersionPolicy.isSupported(WebViewVersionPolicy.Info("com.google.android.webview", "74.0.3729.185", 74)))
        assertFalse(WebViewVersionPolicy.isSupported(WebViewVersionPolicy.Info(null, null, null)))
        assertTrue(WebViewVersionPolicy.isSupported(WebViewVersionPolicy.Info("com.google.android.webview", "100.0.0.0", 100)))
        assertTrue(WebViewVersionPolicy.isSupported(WebViewVersionPolicy.Info("com.google.android.webview", "133.0.6943.137", 133)))
    }
}
