package eu.clearfeed.app.backup.cloud

import android.accounts.Account
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Task
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/** Signing in at Google. Goes through the Play services of the phone, because Google allows no way back from the browser into an app. */
interface GoogleSignIn {
    /** False on phones without Play services. */
    fun available(): Boolean
    /** The window of Google to show, or a token if the user agreed before. */
    suspend fun ask(): Answer
    /** The token out of what the window returned, null if the user declined. */
    fun token(data: Intent?): String?
    /** Without any window; fails with [CloudProblem.SIGNED_OUT] if one is needed. */
    fun tokens(account: String): Tokens

    sealed interface Answer {
        class Window(val intent: PendingIntent) : Answer
        class Token(val token: String) : Answer
    }
}

class PlaySignIn(private val context: Context) : GoogleSignIn {
    private val client get() = Identity.getAuthorizationClient(context)
    private fun request() = AuthorizationRequest.builder().setRequestedScopes(listOf(Scope("https://www.googleapis.com/auth/drive.file")))

    override fun available() = GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS

    override suspend fun ask(): GoogleSignIn.Answer {
        val result = client.authorize(request().setPrompt(AuthorizationRequest.Prompt.SELECT_ACCOUNT).build()).answer()
        return result.window()?.let(GoogleSignIn.Answer::Window) ?: GoogleSignIn.Answer.Token(result.accessToken ?: throw CloudException(CloudProblem.OTHER))
    }

    override fun token(data: Intent?): String? = try { client.getAuthorizationResultFromIntent(data).accessToken } catch (_: ApiException) { null }

    override fun tokens(account: String): Tokens = object : Tokens {
        override suspend fun access(): String {
            val result = client.authorize(request().setAccount(Account(account, "com.google")).build()).answer()
            return result.accessToken?.takeIf { result.window() == null } ?: throw CloudException(CloudProblem.SIGNED_OUT)
        }
        // Play services would hand out the refused one again.
        override suspend fun renewed(refused: String): String { client.clearToken(ClearTokenRequest.builder().setToken(refused).build()).answer(); return access() }
    }

    private fun AuthorizationResult.window(): PendingIntent? = if (hasResolution()) pendingIntent else null

    private suspend fun <T> Task<T>.answer(): T = suspendCancellableCoroutine<Result<T>> { continuation ->
        addOnCompleteListener { task ->
            continuation.resume(if (task.isSuccessful) Result.success(task.result) else Result.failure(CloudException(problem(task.exception))))
        }
    }.getOrThrow()

    private fun problem(e: Exception?) = when ((e as? ApiException)?.statusCode) {
        CommonStatusCodes.NETWORK_ERROR, CommonStatusCodes.TIMEOUT -> CloudProblem.OFFLINE
        CommonStatusCodes.SIGN_IN_REQUIRED, CommonStatusCodes.INVALID_ACCOUNT, CommonStatusCodes.RESOLUTION_REQUIRED -> CloudProblem.SIGNED_OUT
        else -> CloudProblem.OTHER
    }
}
