package eu.clearfeed.app.backup.cloud

import eu.clearfeed.app.sources.MAX_BYTES
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

enum class CloudProblem { OFFLINE, SIGNED_OUT, FULL, OTHER }

/** No [IOException], so that it is not taken for a full phone. [status] is 0 without an answer. */
class CloudException(val problem: CloudProblem, val status: Int = 0) : Exception("$problem ($status)")

class Reply(val status: Int, val bytes: ByteArray) {
    val text get() = String(bytes)
    /** Empty if this is something else. */
    val json: JSONObject by lazy { try { JSONObject(text) } catch (_: JSONException) { JSONObject() } }
    val ok get() = status in 200..299
}

/** Throws [CloudException] only if there is no answer at all. */
suspend fun OkHttpClient.send(request: Request): Reply = suspendCancellableCoroutine { continuation ->
    val call = newCall(request)
    continuation.invokeOnCancellation { call.cancel() }
    call.enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) = continuation.resumeWithException(CloudException(CloudProblem.OFFLINE))
        override fun onResponse(call: Call, response: Response) {
            val reply = try {
                response.use {
                    val source = it.body.source()
                    // More than any backup: whatever it is, reading it to the end is of no use.
                    if (source.request(MAX_BYTES + 1L)) null else Reply(it.code, source.readByteArray())
                }
            } catch (_: IOException) { return continuation.resumeWithException(CloudException(CloudProblem.OFFLINE)) }
            if (reply == null) continuation.resumeWithException(CloudException(CloudProblem.OTHER, response.code)) else continuation.resume(reply)
        }
    })
}

/** Where the right to use a service comes from. */
interface Tokens {
    suspend fun access(): String
    /** Another one, because the service refused [refused]. */
    suspend fun renewed(refused: String): String
}

/** Sends requests in the name of the user. */
class SignedIn(private val client: OkHttpClient, private val tokens: Tokens) {
    /** Throws unless the service agrees or [accept] takes the refusal. */
    suspend fun send(request: Request, accept: (Reply) -> Boolean = { false }): Reply {
        val token = tokens.access()
        var reply = client.send(request.with(token))
        if (reply.status == 401) reply = client.send(request.with(tokens.renewed(token)))
        if (reply.ok || accept(reply)) return reply
        val full = reply.status == 507 || FULL.any { it in reply.text }
        throw CloudException(if (reply.status == 401) CloudProblem.SIGNED_OUT else if (full) CloudProblem.FULL else CloudProblem.OTHER, reply.status)
    }

    private fun Request.with(token: String) = newBuilder().header("Authorization", "Bearer $token").build()
    private companion object { val FULL = listOf("insufficient_space", "storageQuotaExceeded", "QuotaExceeded") }
}
