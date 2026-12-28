package app.vinkje.deck

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.Credentials
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Blocking client for the optional speech routes next to Nextcloud (see "Speech input" in
 * the README). They take the same app password as Deck; a server without them only means
 * [available] is false.
 */
class SpeechClient(
    server: String,
    loginName: String,
    appPassword: String,
    http: OkHttpClient = OkHttpClient(),
) {
    private val base: HttpUrl = server.trimEnd('/').toHttpUrl().newBuilder().addPathSegments("vinkje/spraak").build()
    private val auth = Credentials.basic(loginName, appPassword)
    private val json = Json { ignoreUnknownKeys = true }

    // A login page behind a redirect is not a speech server.
    private val quick = http.newBuilder().followRedirects(false).callTimeout(3, TimeUnit.SECONDS).build()
    private val slow = http.newBuilder().followRedirects(false)
        .readTimeout(60, TimeUnit.SECONDS).callTimeout(60, TimeUnit.SECONDS).build()

    fun available(): Boolean = try {
        quick.newCall(request("status").get().build()).execute().use { it.code == 200 && it.body?.string()?.trim() == "OK" }
    } catch (_: IOException) {
        false
    }

    /** Has the server load its model while the user is still talking. Only saves time, so failing is fine. */
    fun warmUp() {
        try {
            slow.newCall(request("laden").post(ByteArray(0).toRequestBody()).build()).execute().close()
        } catch (_: IOException) {
        }
    }

    /** What was said in an m4a recording; empty when nothing was. */
    fun transcribe(audio: ByteArray): String {
        val form = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("file", "speech.m4a", audio.toRequestBody("audio/mp4".toMediaType()))
            .addFormDataPart("model", MODEL)
            .addFormDataPart("language", "nl")
            // Whisper makes up a sentence for silence unless that is cut out first.
            .addFormDataPart("vad_filter", "true")
            .addFormDataPart("prompt", PROMPT)
            .build()
        slow.newCall(request().post(form).build()).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IOException("Speech ${resp.code}: ${body.take(300)}")
            return try {
                json.decodeFromString<Transcript>(body).text.trim()
            } catch (e: IllegalArgumentException) {
                throw IOException("Speech: unexpected answer", e)
            }
        }
    }

    private fun request(path: String? = null) = Request.Builder()
        .url(if (path == null) base else base.newBuilder().addPathSegment(path).build())
        .header("Authorization", auth)

    @Serializable
    private data class Transcript(val text: String)

    private companion object {
        const val MODEL = "Systran/faster-whisper-large-v3"

        /** Steers towards list words: "wc-papier" was heard as "bij ze papier" without it. */
        const val PROMPT = "Boodschappenlijst: melk, eieren, brood, wc-papier, tandpasta."
    }
}
