package com.psremote.psn

import android.net.Uri
import android.util.Base64
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * PSN sign-in, using Sony's own sign-in page (same OAuth flow as the PS Remote Play app /
 * chiaki-ng). The user's password only ever goes to Sony's page. The app keeps the numeric
 * account ID that Remote Play pairing needs and, for "What's playing", the refresh token
 * (encrypted, see SecureStore). Signing out deletes both.
 */
object PsnAuth {
    private const val CLIENT_ID = "ba495a24-818c-472b-b12d-ff231c1b5745"
    private const val CLIENT_SECRET = "mvaiZkRsAsI1IBkY"
    const val REDIRECT_URI = "https://remoteplay.dl.playstation.net/remoteplay/redirect"
    private const val TOKEN_URL = "https://auth.api.sonyentertainmentnetwork.com/2.0/oauth/token"
    private const val SCOPE = "psn:clientapp referenceDataService:countryConfig.read " +
        "pushNotification:webSocket.desktop.connect sessionManager:remotePlaySession.system.update"

    val loginUrl: String = Uri.parse("https://auth.api.sonyentertainmentnetwork.com/2.0/oauth/authorize").buildUpon()
        .appendQueryParameter("service_entity", "urn:service-entity:psn")
        .appendQueryParameter("response_type", "code")
        .appendQueryParameter("client_id", CLIENT_ID)
        .appendQueryParameter("redirect_uri", REDIRECT_URI)
        .appendQueryParameter("scope", SCOPE)
        .appendQueryParameter("request_locale", "en_US")
        .appendQueryParameter("ui", "pr")
        .appendQueryParameter("service_logo", "ps")
        .appendQueryParameter("layout_type", "popup")
        .appendQueryParameter("smcid", "remoteplay")
        .appendQueryParameter("prompt", "always")
        .appendQueryParameter("PlatformPrivacyWs1", "minimal")
        .build().toString()

    data class Account(val accountId: ByteArray, val onlineName: String?, val refreshToken: String?)

    data class Token(val access: String, val refresh: String?, val expiresAtMs: Long)

    private val basicAuth: String
        get() = "Basic " + Base64.encodeToString("$CLIENT_ID:$CLIENT_SECRET".toByteArray(), Base64.NO_WRAP)

    /** Exchanges the redirect `code` for a token, then reads the account's user_id. */
    suspend fun accountFromCode(code: String): Account = withContext(Dispatchers.IO) {
        val token = tokenRequest(
            "grant_type" to "authorization_code",
            "code" to code,
            "scope" to SCOPE,
            "redirect_uri" to REDIRECT_URI,
        )
        val info = request("$TOKEN_URL/${token.access}", "GET", basicAuth, null)
        val userId = info.getString("user_id").toULong()
        val bytes = ByteArray(8) { i -> (userId shr (8 * i)).toByte() } // little endian
        Account(bytes, info.optString("online_id").ifEmpty { null }, token.refresh)
    }

    /** Gets a fresh access token from a saved refresh token. Sony may also hand back a new refresh token. */
    suspend fun refresh(refreshToken: String): Token = withContext(Dispatchers.IO) {
        tokenRequest(
            "grant_type" to "refresh_token",
            "refresh_token" to refreshToken,
            "scope" to SCOPE,
        )
    }

    private fun tokenRequest(vararg params: Pair<String, String>): Token {
        val body = params.joinToString("&") { (k, v) -> "$k=${URLEncoder.encode(v, "UTF-8")}" }
        val json = request(TOKEN_URL, "POST", basicAuth, body)
        return Token(
            access = json.getString("access_token"),
            refresh = json.optString("refresh_token").ifEmpty { null },
            expiresAtMs = System.currentTimeMillis() + json.optLong("expires_in", 3600) * 1000,
        )
    }

    /** What the account is doing right now, from PSN presence. Null fields mean "not known". */
    data class Presence(val online: Boolean, val platform: String?, val titleName: String?)

    suspend fun presence(accessToken: String, accountId: ByteArray): Presence = withContext(Dispatchers.IO) {
        val id = accountId.foldIndexed(0uL) { i, acc, b -> acc or ((b.toULong() and 0xffuL) shl (8 * i)) }
        val json = request(
            "https://m.np.playstation.com/api/userProfile/v1/internal/users/$id/basicPresences?type=primary",
            "GET", "Bearer $accessToken", null,
        )
        val p = json.optJSONObject("basicPresence") ?: json
        val platformInfo = p.optJSONObject("primaryPlatformInfo")
        val titles = p.optJSONArray("gameTitleInfoList")
        val title = if (titles != null && titles.length() > 0) titles.getJSONObject(0).optString("titleName").ifEmpty { null } else null
        Presence(
            online = platformInfo?.optString("onlineStatus") == "online",
            platform = platformInfo?.optString("platform")?.ifEmpty { null },
            titleName = title,
        )
    }

    private fun request(url: String, method: String, auth: String, body: String?): JSONObject {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = method
            conn.connectTimeout = 15000
            conn.readTimeout = 15000
            conn.setRequestProperty("Authorization", auth)
            conn.setRequestProperty("Accept", "application/json")
            if (body != null) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                conn.outputStream.use { it.write(body.toByteArray()) }
            }
            val code = conn.responseCode
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.readText().orEmpty()
            if (code !in 200..299) {
                Log.w("PSRemote", "PSN ${url.substringBefore('?').substringAfterLast('/')} → HTTP $code ${text.take(200)}")
                throw PsnHttpException(code)
            }
            return JSONObject(text)
        } finally {
            conn.disconnect()
        }
    }

    class PsnHttpException(val code: Int) : IllegalStateException("PSN returned HTTP $code")

    fun accountIdToBase64(id: ByteArray): String = Base64.encodeToString(id, Base64.NO_WRAP)
    fun accountIdFromBase64(s: String): ByteArray? =
        runCatching { Base64.decode(s.trim(), Base64.DEFAULT) }.getOrNull()?.takeIf { it.size == 8 }
}
