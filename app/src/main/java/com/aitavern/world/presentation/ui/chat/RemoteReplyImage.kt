package com.aitavern.world.presentation.ui.chat

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import java.net.Inet6Address
import java.net.InetAddress
import java.net.Proxy
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

private const val MAX_IMAGE_BYTES = 5L * 1024 * 1024
private val imageClient = OkHttpClient.Builder().callTimeout(12, TimeUnit.SECONDS).build()
private val cardImageClient = imageClient.newBuilder()
    .protocols(listOf(Protocol.HTTP_1_1))
    .readTimeout(20, TimeUnit.SECONDS)
    .callTimeout(30, TimeUnit.SECONDS)
    .proxy(Proxy.NO_PROXY)
    .followRedirects(false)
    .dns(object : Dns {
        override fun lookup(hostname: String): List<InetAddress> = Dns.SYSTEM.lookup(hostname).filter { address ->
            val bytes = address.address
            val prefix = bytes[0].toInt() and 255
            !address.isAnyLocalAddress && !address.isLoopbackAddress && !address.isLinkLocalAddress &&
                !address.isSiteLocalAddress && !address.isMulticastAddress &&
                if (address is Inet6Address) prefix in 32..63
                else prefix in 1..223 && !(prefix == 100 && (bytes[1].toInt() and 255) in 64..127)
        }.ifEmpty { throw UnknownHostException(hostname) }
    }).build()

@Composable
internal fun RemoteReplyImage(url: String, alt: String, autoLoad: Boolean) {
    var requested by remember(url, autoLoad) { mutableStateOf(autoLoad) }
    var failed by remember(url) { mutableStateOf(false) }
    val bitmap by produceState<Bitmap?>(null, url, requested) {
        if (requested) {
            value = withContext(Dispatchers.IO) { runCatching { readImage(url) }.getOrNull() }
            failed = value == null
        }
    }
    val image = bitmap
    when {
        image != null -> BoxWithConstraints(Modifier.fillMaxWidth()) {
            val aspect = image.width.toFloat() / image.height
            val displayHeight = (maxWidth / aspect).coerceIn(72.dp, 280.dp)
            Image(remember(image) { image.asImageBitmap() }, alt,
                modifier = Modifier.fillMaxWidth().height(displayHeight))
        }
        !requested -> TextButton(onClick = { requested = true }) { Text("加载图片") }
        failed -> SelectionContainer { Text(url, style = MaterialTheme.typography.bodyMedium) }
        else -> Text("正在加载图片…", style = MaterialTheme.typography.bodySmall)
    }
}

internal fun readImage(link: String): Bitmap? {
    val url = link.toHttpUrlOrNull()?.takeIf { it.username.isEmpty() && it.password.isEmpty() } ?: return null
    return readImage(url, imageClient)
}

internal fun readCardImage(url: HttpUrl): Bitmap? = readImage(url, cardImageClient)

private fun readImage(url: HttpUrl, client: OkHttpClient): Bitmap? {
    val request = Request.Builder().url(url).header("Accept", "image/*").build()
    return client.newCall(request).execute().use { response ->
        if (!response.isSuccessful) return null
        val body = response.body ?: return null
        val type = body.contentType()
        if (type != null && type.type != "image" && type.toString() != "application/octet-stream") return null
        if (body.contentLength() > MAX_IMAGE_BYTES) return null
        val source = body.source()
        if (source.request(MAX_IMAGE_BYTES + 1)) return null
        val bytes = source.readByteArray()
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val options = BitmapFactory.Options().apply {
            inSampleSize = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / inSampleSize > 1440) inSampleSize *= 2
        }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    }
}
