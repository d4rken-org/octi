package eu.darken.octi.sync.core.webdav

import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.io.IOException

class WebDavTransportTest {
    private fun withServer(test: (WebDavTransport, MockWebServer) -> Unit) {
        val cert = HeldCertificate.Builder().addSubjectAlternativeName("localhost").build()
        val serverKeys = HandshakeCertificates.Builder().heldCertificate(cert).build()
        val trust = HandshakeCertificates.Builder().addTrustedCertificate(cert.certificate).build()
        val client = OkHttpClient.Builder().sslSocketFactory(trust.sslSocketFactory(), trust.trustManager).build()
        MockWebServer().use { server ->
            server.useHttps(serverKeys.sslSocketFactory(), false)
            server.start()
            test(WebDavTransport(client, server.url("/octi/"), "user", "password"), server)
        }
    }

    @Test
    fun rejectsPlainHttpAndEmbeddedCredentials() {
        for (url in listOf("http://example.org/", "https://name:password@example.org/")) {
            assertThrows(IllegalArgumentException::class.java) {
                WebDavTransport(OkHttpClient(), url.toHttpUrl(), "user", "password")
            }
        }
    }

    @Test
    fun conditionalWriteUsesSameVersionAsRead() = withServer { transport, server ->
        server.enqueue(MockResponse().setHeader("ETag", "\"v1\"").setBody("abc"))
        server.enqueue(MockResponse().setResponseCode(412))
        val version = runBlocking { requireNotNull(transport.read("octi-v1.bin")) }
        assertEquals("abc", version.bytes.decodeToString())
        assertThrows(WebDavConflict::class.java) {
            runBlocking { transport.write("octi-v1.bin", byteArrayOf(1), version.etag) }
        }
        assertEquals("GET", server.takeRequest().method)
        assertEquals("\"v1\"", server.takeRequest().getHeader("If-Match"))
    }

    @Test
    fun creationDoesNotOverwriteAndRedirectsAreNotFollowed() = withServer { transport, server ->
        server.enqueue(MockResponse().setResponseCode(201))
        runBlocking { transport.write("octi-v1.bin", byteArrayOf(1), null) }
        assertEquals("*", server.takeRequest().getHeader("If-None-Match"))
        server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", "/elsewhere"))
        server.enqueue(MockResponse().setResponseCode(404))
        assertThrows(IOException::class.java) { runBlocking { transport.read("octi-v1.bin") } }
        assertEquals(2, server.requestCount)
    }

    @Test
    fun rejectsMissingOrWeakVersions() = withServer { transport, server ->
        server.enqueue(MockResponse().setBody("abc"))
        server.enqueue(MockResponse().setHeader("ETag", "W/\"v1\"").setBody("abc"))
        repeat(2) {
            assertThrows(IOException::class.java) { runBlocking { transport.read("octi-v1.bin") } }
        }
    }
}
