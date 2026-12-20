package eu.darken.octi.sync.core.webdav

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.MediaType.Companion.toMediaType
import java.io.IOException
import org.xmlpull.v1.XmlPullParser

internal class WebDavConflict : IOException("WebDAV resource changed")

/**
 * Transport for opaque, already encrypted Octi payloads in a pre-existing DAV collection.
 * Credentials are sent only to the configured endpoint.
 */
internal class WebDavTransport(
    client: OkHttpClient,
    private val collection: HttpUrl,
    username: String,
    password: String,
) {
    init {
        require(username.isNotBlank() && ':' !in username && password.isNotEmpty())
        require(collection.isHttps) { "WebDAV requires HTTPS" }
        require(collection.username.isEmpty() && collection.password.isEmpty())
        require(collection.query == null && collection.fragment == null)
        require(collection.encodedPath.endsWith("/")) { "Expected a collection URL ending in /" }
    }

    private val http = client.newBuilder()
        .callTimeout(35, java.util.concurrent.TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()
    private val authorization = Credentials.basic(username, password, Charsets.UTF_8)

    private fun resource(name: String): HttpUrl {
        require(name.matches(Regex("[A-Za-z0-9_-]+[.]bin")))
        return collection.newBuilder().addPathSegment(name).build()
    }

    private fun request(url: HttpUrl) = Request.Builder().url(url)
        .header("Authorization", authorization)

    suspend fun verifyCollection() = withContext(Dispatchers.IO) {
        val body = """<?xml version="1.0"?><D:propfind xmlns:D="DAV:"><D:prop><D:resourcetype/></D:prop></D:propfind>"""
        val req = request(collection).header("Depth", "0")
            .method("PROPFIND", body.toRequestBody("application/xml".toMediaType())).build()
        http.newCall(req).execute().use {
            if (it.code != 207) throw IOException("WebDAV PROPFIND failed: HTTP ${it.code}")
            val bodySource = it.body?.source() ?: throw IOException("Missing DAV response")
            if (bodySource.request(262145)) throw IOException("DAV response too large")
            val parser = android.util.Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
            parser.setInput(bodySource.inputStream(), null)
            var found = false
            var success = false
            var resource = false
            while (parser.nextToken() != XmlPullParser.END_DOCUMENT) {
                if (parser.eventType == XmlPullParser.DOCDECL) throw IOException("Unexpected DAV document type")
                if (parser.eventType != XmlPullParser.START_TAG && parser.eventType != XmlPullParser.END_TAG) continue
                if (parser.namespace != "DAV:") continue
                if (parser.eventType == XmlPullParser.START_TAG) when (parser.name) {
                    "propstat" -> { found = false; success = false }
                    "resourcetype" -> resource = true
                    "collection" -> if (resource) found = true
                    "status" -> success = parser.nextText().trim().split(' ').getOrNull(1) == "200"
                }
                if (parser.eventType == XmlPullParser.END_TAG) when (parser.name) {
                    "resourcetype" -> resource = false
                    "propstat" -> if (found && success) return@withContext
                }
            }
            throw IOException("Not a DAV collection")
        }
    }

    class Version(val bytes: ByteArray, val etag: String)

    suspend fun read(name: String): Version? = withContext(Dispatchers.IO) {
        http.newCall(request(resource(name)).get().build()).execute().use {
            when {
                it.code == 404 -> null
                it.code != 200 -> throw IOException("WebDAV GET failed: HTTP ${it.code}")
                else -> {
                    val source = it.body?.source() ?: throw IOException("Missing WebDAV body")
                    val limit = 16L * 1024 * 1024
                    if (source.request(limit + 1)) throw IOException("WebDAV payload too large")
                    val tag = it.header("ETag")?.takeIf { tag -> tag.startsWith('"') && tag.endsWith('"') }
                        ?: throw IOException("Strong ETag required")
                    Version(source.readByteArray(), tag)
                }
            }
        }
    }

    suspend fun write(name: String, encryptedPayload: ByteArray, expectedEtag: String?) =
        withContext(Dispatchers.IO) {
            require(encryptedPayload.size <= 16 * 1024 * 1024)
            val builder = request(resource(name))
            if (expectedEtag == null) builder.header("If-None-Match", "*")
            else builder.header("If-Match", expectedEtag)
            val req = builder.put(encryptedPayload.toRequestBody("application/octet-stream".toMediaType())).build()
            http.newCall(req).execute().use {
                if (it.code == 412) throw WebDavConflict()
                if (it.code !in listOf(200, 201, 204)) throw IOException("WebDAV PUT failed: HTTP ${it.code}")
                it.header("ETag")
            }
        }
}
