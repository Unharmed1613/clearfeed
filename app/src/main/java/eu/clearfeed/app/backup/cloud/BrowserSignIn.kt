package eu.clearfeed.app.backup.cloud

import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

class ServiceKeys(val koofrId: String, val koofrSecret: String, val dropboxKey: String, val googleDrive: Boolean) {
    fun has(service: CloudService) = when (service) {
        CloudService.KOOFR -> koofrId.isNotEmpty() && koofrSecret.isNotEmpty()
        CloudService.DROPBOX -> dropboxKey.isNotEmpty()
        CloudService.GOOGLE_DRIVE -> googleDrive
    }
}

/** Signing in at Koofr or Dropbox on their own page (OAuth 2, for Dropbox with PKCE). The app never sees a password. [scheme] leads back into the app. */
class BrowserSignIn(
    private val client: OkHttpClient, private val vault: Vault, private val keys: ServiceKeys, private val scheme: String,
    private val koofr: HttpUrl = "https://app.koofr.net/".toHttpUrl(), private val dropboxApi: HttpUrl = "https://api.dropboxapi.com/".toHttpUrl(),
) {
    private fun back(service: CloudService) = "$scheme://oauth/${service.name.lowercase()}"

    /** The page to open. What belongs to it is stored, because Android may end the app while the browser is open. */
    fun begin(service: CloudService): String {
        val state = random()
        val verifier = random()
        vault.put(PENDING to "${service.name} $state $verifier")
        val url = if (service == CloudService.KOOFR) {
            koofr.newBuilder().addPathSegments("oauth2/auth").addQueryParameter("client_id", keys.koofrId).addQueryParameter("scope", "user.read mounts.read files.read files.edit")
        } else {
            val challenge = base64(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()))
            "https://www.dropbox.com/oauth2/authorize".toHttpUrl().newBuilder().addQueryParameter("client_id", keys.dropboxKey)
                .addQueryParameter("token_access_type", "offline").addQueryParameter("code_challenge", challenge).addQueryParameter("code_challenge_method", "S256")
        }
        return url.addQueryParameter("response_type", "code").addQueryParameter("redirect_uri", back(service)).addQueryParameter("state", state).build().toString()
    }

    /** Null if this is not the answer to the last [begin] or the user declined; every answer counts once. Otherwise the service and its lasting token. */
    suspend fun finish(state: String?, code: String?): Pair<CloudService, String>? {
        val (name, expected, verifier) = vault[PENDING]?.split(' ')?.takeIf { it.size == 3 } ?: return null
        if (state != expected) return null
        vault.put(PENDING to null)
        if (code.isNullOrEmpty()) return null
        val service = CloudService.valueOf(name)
        val answer = token(service, "grant_type" to "authorization_code", "code" to code, "redirect_uri" to back(service), *if (service == CloudService.DROPBOX) arrayOf("code_verifier" to verifier) else emptyArray())
        return service to answer.optString("refresh_token").ifEmpty { throw CloudException(CloudProblem.OTHER) }
    }

    private suspend fun token(service: CloudService, vararg fields: Pair<String, String>): JSONObject {
        val form = FormBody.Builder()
        if (service == CloudService.KOOFR) form.add("client_id", keys.koofrId).add("client_secret", keys.koofrSecret) else form.add("client_id", keys.dropboxKey)
        for ((name, value) in fields) form.add(name, value)
        val url = (if (service == CloudService.KOOFR) koofr else dropboxApi).newBuilder().addPathSegments("oauth2/token").build()
        val reply = client.send(Request.Builder().url(url).post(form.build()).build())
        if (reply.ok) return reply.json
        // The user has taken the right away again.
        val ended = reply.status == 401 || reply.json.optString("error") == "invalid_grant"
        throw CloudException(if (ended) CloudProblem.SIGNED_OUT else CloudProblem.OTHER, reply.status)
    }

    /** Short-lived tokens out of the lasting one. */
    fun tokens(service: CloudService, lasting: String): Tokens = object : Tokens {
        private var current: String? = null
        override suspend fun access() = current ?: renewed("")
        override suspend fun renewed(refused: String): String =
            token(service, "grant_type" to "refresh_token", "refresh_token" to lasting).optString("access_token").ifEmpty { throw CloudException(CloudProblem.OTHER) }.also { current = it }
    }

    /** Dropbox can be told that the app does not need its right any more, Koofr cannot. */
    suspend fun forget(service: CloudService, lasting: String) {
        if (service != CloudService.DROPBOX) return
        val access = tokens(service, lasting).access()
        client.send(Request.Builder().url(dropboxApi.newBuilder().addPathSegments("2/auth/token/revoke").build()).header("Authorization", "Bearer $access").post(RequestBody.EMPTY).build())
    }

    private fun random() = base64(ByteArray(48).also(SecureRandom()::nextBytes))
    private fun base64(bytes: ByteArray) = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    companion object { const val PENDING = "pending" }
}
