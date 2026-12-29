package ovh.verbois.shokzfiller

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.io.IOException
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import ovh.verbois.shokzfiller.books.Audiobookshelf
import ovh.verbois.shokzfiller.books.Connection
import ovh.verbois.shokzfiller.books.Library

class AudiobookshelfTest {
    private lateinit var http: HttpServer
    private val address get() = "http://127.0.0.1:${http.address.port}/books"

    @Before
    fun startServer() {
        http = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        http.start()
    }

    @After
    fun stopServer() {
        http.stop(0)
    }

    @Test
    fun loginRefreshesOnceForConcurrentRequestsAndSavesRotatedTokens() = runBlocking {
        http.createContext("/books/login") { request ->
            if (request.requestMethod == "POST" && request.requestHeaders.getFirst("x-return-tokens") == "true") {
                request.reply(200, """{"user":{"token":"legacy","accessToken":"expired","refreshToken":"refresh-1"}}""")
            } else {
                request.reply(400)
            }
        }
        val refreshes = AtomicInteger()
        http.createContext("/books/auth/refresh") { request ->
            val refresh = request.requestHeaders.getFirst("x-refresh-token")
            if (request.requestMethod != "POST" || request.requestHeaders.containsKey("Authorization")) {
                request.reply(400)
            } else {
                when (refresh) {
                    "refresh-1" -> {
                        refreshes.incrementAndGet()
                        request.reply(200, """{"user":{"accessToken":"fresh","refreshToken":"refresh-2"}}""")
                    }
                    "refresh-2" -> request.reply(200, """{"user":{"accessToken":"new","refreshToken":"refresh-3"}}""")
                    else -> request.reply(401)
                }
            }
        }
        val activeToken = AtomicReference("Bearer fresh")
        http.createContext("/books/api/libraries") { request ->
            when (request.requestHeaders.getFirst("Authorization")) {
                activeToken.get() -> request.reply(200, LIBRARIES)
                "Bearer expired", "Bearer fresh" -> request.reply(401)
                else -> request.reply(400)
            }
        }

        var saved: Connection? = null
        val initial = Audiobookshelf.login(address, "reader", "password")
        assertEquals("expired", initial.token)
        val client = Audiobookshelf(initial) { _, rotated -> saved = rotated }
        val first = async { client.libraries() }
        val second = async { client.libraries() }
        val libraries = listOf(Library("1", "Books"))
        assertEquals(libraries, first.await())
        assertEquals(libraries, second.await())
        assertEquals(1, refreshes.get())
        assertEquals("fresh", saved?.token)
        assertEquals("refresh-2", saved?.refreshToken)

        activeToken.set("Bearer new")
        var savedAfterRestart: Connection? = null
        val restored = Audiobookshelf(checkNotNull(saved)) { _, rotated -> savedAfterRestart = rotated }
        assertEquals(libraries, restored.libraries())
        assertEquals("refresh-3", savedAfterRestart?.refreshToken)
    }

    @Test
    fun olderServerCanStillUseLegacyToken() = runBlocking {
        http.createContext("/books/login") { it.reply(200, """{"user":{"token":"legacy"}}""") }
        http.createContext("/books/api/libraries") {
            if (it.requestHeaders.getFirst("Authorization") == "Bearer legacy") it.reply(200, LIBRARIES)
            else it.reply(401)
        }
        val connection = Audiobookshelf.login(address, "reader", "password")
        assertNull(connection.refreshToken)
        assertEquals(listOf(Library("1", "Books")), Audiobookshelf(connection).libraries())
    }

    @Test
    fun permissionFailureDoesNotRefreshAndExpiredRefreshRequiresSignIn() {
        val refreshes = AtomicInteger()
        http.createContext("/books/auth/refresh") {
            refreshes.incrementAndGet()
            it.reply(401)
        }
        http.createContext("/books/api/libraries") { it.reply(403) }
        http.createContext("/books/api/items/expired") { it.reply(401) }
        val client = Audiobookshelf(Connection(address, "reader", "access", "refresh"))
        val denied = assertThrows(IOException::class.java) { runBlocking { client.libraries() } }
        assertEquals("Audiobookshelf denied access to this resource", denied.message)
        assertEquals(0, refreshes.get())
        val expired = assertThrows(IOException::class.java) { runBlocking { client.book("expired") } }
        assertEquals("Audiobookshelf rejected the credentials; sign in again", expired.message)
        assertEquals(1, refreshes.get())
    }

    private fun HttpExchange.reply(status: Int, body: String = "") {
        use {
            it.requestBody.use { input -> input.readBytes() }
            val bytes = body.toByteArray()
            it.sendResponseHeaders(status, if (bytes.isEmpty()) -1 else bytes.size.toLong())
            if (bytes.isNotEmpty()) it.responseBody.write(bytes)
        }
    }

    private companion object {
        const val LIBRARIES = """{"libraries":[{"id":"1","name":"Books","mediaType":"book"}]}"""
    }
}
