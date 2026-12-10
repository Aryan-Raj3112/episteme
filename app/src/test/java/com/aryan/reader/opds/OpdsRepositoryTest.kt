package com.aryan.reader.opds

import com.aryan.reader.shared.opds.SharedOpdsDownloadLocation
import com.sun.net.httpserver.HttpServer
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicReference

@RunWith(RobolectricTestRunner::class)
class OpdsRepositoryTest {

    @Test
    fun `getCatalogs seeds default catalogs only once`() {
        val repository = repositoryWithFreshPrefs()

        val first = repository.getCatalogs()
        val second = repository.getCatalogs()

        assertEquals(2, first.size)
        assertEquals(first, second)
        assertTrue(first.all { it.isDefault })
        assertTrue(first.any { it.title == "Project Gutenberg" })
        assertTrue(first.any { it.title == "Standard Ebooks" })
    }

    @Test
    fun `add update and remove catalog preserve defaults and trim editable credentials`() {
        val repository = repositoryWithFreshPrefs()
        repository.getCatalogs()

        repository.addCatalog(" Custom ", " https://example.org/opds ", " user ", " pass ")
        val added = repository.getCatalogs().single { !it.isDefault }
        repository.updateCatalog(
            id = added.id,
            title = " Updated ",
            url = " https://example.org/new ",
            username = "   ",
            password = " token "
        )

        val updated = repository.getCatalogs().single { !it.isDefault }
        assertEquals("Updated", updated.title)
        assertEquals("https://example.org/new", updated.url)
        assertNull(updated.username)
        assertEquals("token", updated.password)

        val defaultId = repository.getCatalogs().first { it.isDefault }.id
        repository.removeCatalog(defaultId)
        assertEquals(3, repository.getCatalogs().size)

        repository.removeCatalog(updated.id)
        assertTrue(repository.getCatalogs().all { it.isDefault })
    }

    @Test
    fun `basic authenticator adds authorization once and ignores missing credentials`() {
        val request = Request.Builder().url("https://example.org/feed").build()
        val response = responseFor(request, "Basic realm=\"Catalog\"")

        val authenticated = OpdsRepository.OpdsAuthenticator("user", "pass")
            .authenticate(null, response)
        val missingCredentials = OpdsRepository.OpdsAuthenticator("", "pass")
            .authenticate(null, response)
        val alreadyAuthorized = OpdsRepository.OpdsAuthenticator("user", "pass")
            .authenticate(null, responseFor(request.newBuilder().header("Authorization", "old").build(), "Basic"))

        assertEquals("Basic dXNlcjpwYXNz", authenticated?.header("Authorization"))
        assertNull(missingCredentials)
        assertNull(alreadyAuthorized)
    }

    @Test
    fun `basic authenticator allows empty password for token style setups`() {
        val request = Request.Builder().url("https://example.org/feed").build()
        val response = responseFor(request, "Basic realm=\"Catalog\"")

        val usernameOnly = OpdsRepository.OpdsAuthenticator("user", null)
            .authenticate(null, response)
        val emptyPassword = OpdsRepository.OpdsAuthenticator("user", "")
            .authenticate(null, response)
        val blankUser = OpdsRepository.OpdsAuthenticator("   ", null)
            .authenticate(null, response)

        assertEquals("Basic dXNlcjo=", usernameOnly?.header("Authorization"))
        assertEquals("Basic dXNlcjo=", emptyPassword?.header("Authorization"))
        assertNull(blankUser)
    }

    @Test
    fun `digest authenticator allows empty password`() {
        val request = Request.Builder()
            .url("https://example.org/catalog/feed")
            .build()
        val response = responseFor(
            request,
            "Digest realm=\"realm\", nonce=\"abc\", qop=\"auth\""
        )

        val header = OpdsRepository.OpdsAuthenticator("user", null)
            .authenticate(null, response)?.header("Authorization").orEmpty()

        assertTrue(header.startsWith("Digest "))
        assertTrue(header.contains("""username="user""""))
        assertNotNull(Regex("""response="[a-f0-9]{32}"""").find(header))
    }

    @Test
    fun `certificate error detector matches tls trust failures only`() {
        val handshake = javax.net.ssl.SSLHandshakeException("PKIX path building failed")
        assertTrue(OpdsRepository.isCertificateError(handshake))
        assertTrue(OpdsRepository.isCertificateError(RuntimeException("fetch failed", handshake)))
        assertTrue(
            OpdsRepository.isCertificateError(
                java.security.cert.CertificateException("untrusted")
            )
        )
        assertTrue(
            OpdsRepository.isCertificateError(
                javax.net.ssl.SSLPeerUnverifiedException("hostname not verified")
            )
        )
        assertTrue(
            OpdsRepository.isCertificateError(java.io.IOException("timeout")).not()
        )
    }

    @Test
    fun `acquisition meta refresh follows token with the session cookie`() {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val failure = AtomicReference<Throwable?>(null)
        val seenCookie = AtomicReference<String?>(null)
        val seenReferer = AtomicReference<String?>(null)
        val base = "http://127.0.0.1:${server.address.port}"

        server.createContext("/book.epub") { exchange ->
            try {
                exchange.responseHeaders.add("Set-Cookie", "download-session=abc; Path=/; HttpOnly")
                exchange.responseHeaders.add("Content-Type", "application/xhtml+xml; charset=utf-8")
                val html = """
                    <!DOCTYPE html><html><head>
                    <meta content="0; url=/real.epub?download-token=xyz" http-equiv="refresh"/>
                    </head><body>Your download has started.</body></html>
                """.trimIndent().encodeToByteArray()
                exchange.sendResponseHeaders(200, html.size.toLong())
                exchange.responseBody.use { it.write(html) }
            } catch (error: Throwable) {
                failure.compareAndSet(null, error)
            }
        }
        server.createContext("/real.epub") { exchange ->
            try {
                seenCookie.set(exchange.requestHeaders.getFirst("Cookie"))
                seenReferer.set(exchange.requestHeaders.getFirst("Referer"))
                val epub = byteArrayOf(0x50, 0x4b, 0x03, 0x04)
                exchange.responseHeaders.add("Content-Type", "application/epub+zip")
                exchange.sendResponseHeaders(200, epub.size.toLong())
                exchange.responseBody.use { it.write(epub) }
            } catch (error: Throwable) {
                failure.compareAndSet(null, error)
            }
        }
        server.start()
        try {
            val repository = repositoryWithFreshPrefs()
            repository.openAcquisitionResponse("$base/book.epub", null, null).use { response ->
                assertEquals("application/epub+zip", response.header("Content-Type"))
                assertArrayEquals(byteArrayOf(0x50, 0x4b, 0x03, 0x04), response.body?.bytes())
            }
            assertNull(failure.get()?.message, failure.get())
            assertEquals("download-session=abc", seenCookie.get())
            assertEquals("$base/book.epub", seenReferer.get())
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `digest authenticator builds digest header with qop opaque and request uri`() {
        val request = Request.Builder()
            .url("https://example.org/catalog/feed?x=1")
            .build()
        val response = responseFor(
            request,
            "Digest realm=\"realm\", nonce=\"abc\", qop=\"auth\", opaque=\"opaque-token\""
        )

        val authenticated = OpdsRepository.OpdsAuthenticator("user", "pass")
            .authenticate(null, response)
        val header = authenticated?.header("Authorization").orEmpty()

        assertTrue(header.startsWith("Digest "))
        assertTrue(header.contains("""username="user""""))
        assertTrue(header.contains("""realm="realm""""))
        assertTrue(header.contains("""nonce="abc""""))
        assertTrue(header.contains("""uri="/catalog/feed?x=1""""))
        assertTrue(header.contains("qop=auth"))
        assertTrue(header.contains("nc=00000001"))
        assertTrue(header.contains("""cnonce=""""))
        assertTrue(header.contains("""opaque="opaque-token""""))
        assertNotNull(Regex("""response="[a-f0-9]{32}"""").find(header))
    }

    @Test
    fun `digest authenticator selects auth from qop list`() {
        val request = Request.Builder()
            .url("https://example.org/catalog/feed")
            .build()
        val response = responseFor(
            request,
            "Digest realm=\"realm\", nonce=\"abc\", qop=\"auth,auth-int\""
        )

        val authenticated = OpdsRepository.OpdsAuthenticator("user", "pass")
            .authenticate(null, response)
        val header = authenticated?.header("Authorization").orEmpty()

        assertTrue(header.contains("qop=auth"))
        assertTrue(!header.contains("auth,auth-int"))
    }

    @Test
    fun `preemptive basic header is sent for stream pages with username only`() {
        assertEquals(
            "Basic dXNlcjpwYXNz",
            OpdsRepository.preemptiveBasicAuthHeader("user", "pass")
        )
        assertEquals(
            "Basic dXNlcjo=",
            OpdsRepository.preemptiveBasicAuthHeader("user", null)
        )
        assertEquals(
            "Basic dXNlcjo=",
            OpdsRepository.preemptiveBasicAuthHeader("user", "")
        )
        assertNull(OpdsRepository.preemptiveBasicAuthHeader(null, "pass"))
        assertNull(OpdsRepository.preemptiveBasicAuthHeader("   ", "pass"))
    }

    @Test
    fun `authenticator ignores unsupported challenge`() {
        val request = Request.Builder().url("https://example.org/feed").build()

        assertNull(
            OpdsRepository.OpdsAuthenticator("user", "pass")
                .authenticate(null, responseFor(request, "Bearer realm=\"x\""))
        )
    }

    @Test
    fun `opds download location persists and clears in prefs`() {
        val repository = repositoryWithFreshPrefs()
        assertNull(repository.loadOpdsDownloadLocation())

        val folderLocation = SharedOpdsDownloadLocation(
            folderUriString = "content://tree/comics",
            folderName = "Comics"
        )
        repository.saveOpdsDownloadLocation(folderLocation)
        assertEquals(folderLocation, repository.loadOpdsDownloadLocation())

        val reopened = OpdsRepository(RuntimeEnvironment.getApplication())
        assertEquals(folderLocation, reopened.loadOpdsDownloadLocation())

        repository.saveOpdsDownloadLocation(SharedOpdsDownloadLocation())
        assertNull(repository.loadOpdsDownloadLocation())
        assertNull(OpdsRepository(RuntimeEnvironment.getApplication()).loadOpdsDownloadLocation())
    }

    private fun repositoryWithFreshPrefs(): OpdsRepository {
        val context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("reader_opds_prefs", android.content.Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        return OpdsRepository(context)
    }

    private fun responseFor(request: Request, challenge: String): Response {
        return Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(401)
            .message("Unauthorized")
            .header("WWW-Authenticate", challenge)
            .body("".toResponseBody(null))
            .build()
    }
}
