package app.vinkje.deck

import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SpeechClientTest {
    private lateinit var server: MockWebServer
    private lateinit var client: SpeechClient

    @BeforeEach
    fun setUp() {
        server = MockWebServer().apply { start() }
        client = SpeechClient(server.url("/").toString(), "tom", "app-pass")
    }

    @AfterEach
    fun tearDown() = server.shutdown()

    @Test
    fun `available only when the speech server itself answers`() {
        server.enqueue(MockResponse().setBody("OK"))
        assertTrue(client.available())
        val req = server.takeRequest()
        assertEquals("/vinkje/spraak/status", req.path)
        assertTrue(req.getHeader("Authorization")!!.startsWith("Basic "))

        server.enqueue(MockResponse().setBody("<html>Log in</html>"))
        assertFalse(client.available())
        server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", "/login"))
        assertFalse(client.available())
        for (status in listOf(401, 404, 502)) {
            server.enqueue(MockResponse().setResponseCode(status))
            assertFalse(client.available())
        }
        server.shutdown()
        assertFalse(client.available())
    }

    @Test
    fun `warming up ignores the outcome`() {
        server.enqueue(MockResponse().setResponseCode(409))
        client.warmUp()
        assertEquals("POST /vinkje/spraak/laden HTTP/1.1", server.takeRequest().requestLine)
        server.shutdown()
        client.warmUp()
    }

    @Test
    fun `sends the recording and returns the text`() {
        server.enqueue(MockResponse().setBody("""{"text":" Melk, eieren en brood. ","usage":null}"""))
        assertEquals("Melk, eieren en brood.", client.transcribe("geluid".toByteArray()))
        val req = server.takeRequest()
        assertEquals("POST /vinkje/spraak HTTP/1.1", req.requestLine)
        val body = req.body.readUtf8()
        for (part in listOf("name=\"file\"; filename=\"speech.m4a\"", "geluid", "name=\"language\"", "name=\"vad_filter\"")) {
            assertTrue(part in body, part)
        }
    }

    @Test
    fun `an error or a strange answer is an IOException`() {
        server.enqueue(MockResponse().setResponseCode(504))
        assertThrows<IOException> { client.transcribe(ByteArray(1)) }
        server.enqueue(MockResponse().setBody("<html></html>"))
        assertThrows<IOException> { client.transcribe(ByteArray(1)) }
    }
}
