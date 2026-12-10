package com.nexlauncher.pc.util

import java.io.IOException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.time.Duration
import kotlin.io.path.exists
import kotlin.io.path.fileSize

/**
 * HTTP built on java.net.http: no OkHttp, no extra jars, correct TLS and redirects.
 * Downloads support byte-range resume and SHA-1 verification, which is what the
 * Mojang pipeline and the Windows background downloader both need.
 */
object Http {
    private val client: HttpClient = HttpClient.newBuilder()
        .followRedirects(HttpClient.Redirect.NORMAL)
        .connectTimeout(Duration.ofSeconds(20))
        .build()

    fun getText(url: String, headers: Map<String, String> = emptyMap()): String {
        val request = builder(url, headers).GET().build()
        val response = client.send(request, HttpResponse.BodyHandlers.ofString())
        if (response.statusCode() !in 200..299) {
            throw IOException("GET $url failed: HTTP ${response.statusCode()}")
        }
        return response.body()
    }

    fun getJson(url: String, headers: Map<String, String> = emptyMap()): Json = parseJson(getText(url, headers))

    fun postJson(url: String, body: String, headers: Map<String, String> = emptyMap()): Json {
        val request = builder(url, headers)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body))
            .build()
        val response = client.send(request, HttpResponse.BodyHandlers.ofString())
        if (response.statusCode() !in 200..299) {
            throw IOException("POST $url failed: HTTP ${response.statusCode()} ${response.body().take(300)}")
        }
        return parseJson(response.body())
    }

    fun postForm(url: String, fields: Map<String, String>, headers: Map<String, String> = emptyMap()): Json {
        val body = fields.entries.joinToString("&") { (key, value) ->
            "${encode(key)}=${encode(value)}"
        }
        val request = builder(url, headers)
            .header("Content-Type", "application/x-www-form-urlencoded")
            .POST(HttpRequest.BodyPublishers.ofString(body))
            .build()
        val response = client.send(request, HttpResponse.BodyHandlers.ofString())
        if (response.statusCode() !in 200..299) {
            throw IOException("POST $url failed: HTTP ${response.statusCode()} ${response.body().take(300)}")
        }
        return parseJson(response.body())
    }

    /** Returns the Content-Length of a remote file, or -1 when the server does not say. */
    fun head(url: String): Long {
        return try {
            val request = builder(url).method("HEAD", HttpRequest.BodyPublishers.noBody()).build()
            val response = client.send(request, HttpResponse.BodyHandlers.discarding())
            response.headers().firstValueAsLong("content-length").orElse(-1L)
        } catch (error: Exception) {
            -1L
        }
    }

    /**
     * Downloads [url] to [destination], resuming a partial file with an HTTP Range request.
     * When [sha1] is given the result is verified and an invalid file is deleted and retried
     * once from scratch. Returns true when bytes were transferred, false when the file was
     * already valid (useful for "repair" runs that skip everything intact).
     */
    fun download(
        url: String,
        destination: Path,
        sha1: String? = null,
        totalHint: Long = -1L,
        headers: Map<String, String> = emptyMap(),
        onProgress: (downloaded: Long, total: Long) -> Unit = { _, _ -> }
    ): Boolean {
        destination.parent?.ensureDir()
        if (sha1 != null && destination.exists() && destination.fileSize() > 0 && Hashing.sha1(destination) == sha1) {
            onProgress(destination.fileSize(), destination.fileSize())
            return false
        }
        var attempt = 0
        while (true) {
            attempt++
            val existing = if (destination.exists()) destination.fileSize() else 0L
            val useResume = existing > 0 && attempt == 1
            try {
                val builder = builder(url, headers)
                if (useResume) builder.header("Range", "bytes=$existing-")
                val response = client.send(builder.GET().build(), HttpResponse.BodyHandlers.ofInputStream())
                val status = response.statusCode()
                val append = useResume && status == 206
                if (status !in 200..299) throw IOException("HTTP $status")
                val remoteLength = response.headers().firstValueAsLong("content-length").orElse(-1L)
                val total = when {
                    append -> existing + remoteLength
                    remoteLength >= 0 -> remoteLength
                    totalHint >= 0 -> totalHint
                    else -> -1L
                }
                var written = if (append) existing else 0L
                val options = if (append) {
                    arrayOf(StandardOpenOption.CREATE, StandardOpenOption.APPEND)
                } else {
                    arrayOf(StandardOpenOption.CREATE, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING)
                }
                response.body().use { input ->
                    Files.newOutputStream(destination, *options).use { output ->
                        val buffer = ByteArray(1 shl 16)
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            written += read
                            onProgress(written, total)
                        }
                    }
                }
                if (sha1 != null && Hashing.sha1(destination) != sha1) {
                    Files.deleteIfExists(destination)
                    if (attempt >= 2) throw IOException("SHA-1 mismatch for $url after 2 attempts")
                    continue
                }
                return true
            } catch (error: IOException) {
                if (attempt >= 2) throw error
            }
        }
    }

    private fun builder(url: String, headers: Map<String, String> = emptyMap()): HttpRequest.Builder {
        val builder = HttpRequest.newBuilder(URI.create(url))
            .timeout(Duration.ofMinutes(5))
            .header("User-Agent", "NexLauncherPC/${VersionInfo.version} (${Platform.osName}; launcher)")
        headers.forEach { (key, value) -> builder.header(key, value) }
        return builder
    }

    private fun encode(value: String): String =
        java.net.URLEncoder.encode(value, Charsets.UTF_8)
}

object VersionInfo {
    /** Read from the jar manifest, so the banner and the built file cannot disagree. */
    val version: String = VersionInfo::class.java.getPackage()?.implementationVersion ?: "0.2.0"

    val launcherName: String = "NexLauncher PC"
}
