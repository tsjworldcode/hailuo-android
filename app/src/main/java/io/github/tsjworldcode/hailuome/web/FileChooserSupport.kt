package io.github.tsjworldcode.hailuome.web

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.webkit.WebChromeClient

/** WebView 文件选择：把网页的 <input type=file> 转为系统文件选择器。 */
object FileChooserSupport {
    fun createPickerIntent(params: WebChromeClient.FileChooserParams): Intent {
        val acceptTypes = params.acceptTypes.filter { it.isNotBlank() }
        val mimeTypes = linkedSetOf<String>()
        var wildcard = false
        for (raw in acceptTypes) {
            when {
                raw == "*/*" -> wildcard = true
                raw.contains('/') && !raw.startsWith('.') -> mimeTypes += raw
                else -> extensionToMime(raw)?.let { mimeTypes += it }
            }
        }

        val multiple = params.mode == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE
        val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            when {
                wildcard || mimeTypes.isEmpty() -> type = "*/*"
                mimeTypes.size == 1 -> type = mimeTypes.first()
                else -> {
                    type = "*/*"
                    putExtra(Intent.EXTRA_MIME_TYPES, mimeTypes.toTypedArray())
                }
            }
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, multiple)
        }
        return Intent.createChooser(intent, "选择文件")
    }

    fun extractUris(resultCode: Int, data: Intent?): Array<Uri>? {
        if (resultCode != Activity.RESULT_OK || data == null) return null
        val uris = mutableListOf<Uri>()
        val clip = data.clipData
        if (clip != null) {
            for (i in 0 until clip.itemCount) {
                clip.getItemAt(i).uri?.let { uris += it }
            }
        }
        data.data?.let { single ->
            if (uris.none { it == single }) uris += single
        }
        return if (uris.isEmpty()) null else uris.toTypedArray()
    }

    private fun extensionToMime(raw: String): String? {
        val ext = raw.trim().lowercase().removePrefix(".")
        return when (ext) {
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "gif" -> "image/gif"
            "webp" -> "image/webp"
            "heic", "heif" -> "image/heic"
            "mp4" -> "video/mp4"
            "webm" -> "video/webm"
            "mp3" -> "audio/mpeg"
            "m4a" -> "audio/mp4"
            "wav" -> "audio/wav"
            "pdf" -> "application/pdf"
            else -> null
        }
    }
}
