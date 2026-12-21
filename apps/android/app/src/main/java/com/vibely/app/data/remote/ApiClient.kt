package com.vibely.app.data.remote

import android.content.Context
import com.vibely.app.BuildConfig
import com.vibely.app.data.local.TokenManager
import okhttp3.Authenticator
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

/** A failed API call, carrying the server's own explanation instead of Retrofit's bare "HTTP 400". */
class ApiException(message: String, val code: Int) : IOException(message)

object ApiClient {
    private val BASE_URL: String = BuildConfig.API_BASE_URL.let {
        if (it.endsWith("/")) it else "$it/"
    }

    /** Base URL for Socket.IO connections (no trailing `/api`). */
    fun socketBaseUrl(): String = BASE_URL.removeSuffix("/api/")

    @Volatile
    private var retrofit: Retrofit? = null

    /**
     * The API reports errors as {"success":false,"message":...} with a 4xx/5xx status. Retrofit
     * would surface those as HttpException("HTTP 400"), which screens then show to the user,
     * so throw the server's message instead.
     */
    private val errorMessageInterceptor = Interceptor { chain ->
        val response = chain.proceed(chain.request())
        if (response.isSuccessful) return@Interceptor response
        val code = response.code
        val text = try { response.peekBody(64 * 1024).string() } catch (_: Exception) { "" }
        val message = try {
            when (val m = JSONObject(text).opt("message")) {
                is JSONArray -> (0 until m.length()).joinToString(". ") { m.optString(it) }
                is String -> m
                else -> null
            }
        } catch (_: Exception) {
            null
        }
        if (message.isNullOrBlank()) return@Interceptor response
        response.close()
        throw ApiException(message, code)
    }

    enum class RefreshResult { REFRESHED, REJECTED, UNREACHABLE }

    /** Bare client for /auth/refresh so the call never re-enters the authenticator below. */
    private val refreshClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()
    private val refreshLock = Any()

    /**
     * Trades the stored refresh token for a new token pair. Blocking: call off the main thread.
     * REJECTED means the server refused the refresh token, so the user has to log in again;
     * UNREACHABLE means we could not tell (no network, server error) and the session is kept.
     */
    fun refreshSession(tokenManager: TokenManager): RefreshResult = synchronized(refreshLock) {
        val refreshToken = tokenManager.getRefreshToken() ?: return RefreshResult.REJECTED
        val body = JSONObject().put("refreshToken", refreshToken).toString()
            .toRequestBody("application/json".toMediaType())
        try {
            refreshClient.newCall(Request.Builder().url(BASE_URL + "auth/refresh").post(body).build()).execute().use { resp ->
                if (resp.code == 401 || resp.code == 400) return RefreshResult.REJECTED
                if (!resp.isSuccessful) return RefreshResult.UNREACHABLE
                val data = JSONObject(resp.body?.string().orEmpty()).optJSONObject("data") ?: return RefreshResult.UNREACHABLE
                val access = data.optString("accessToken")
                val refresh = data.optString("refreshToken")
                if (access.isEmpty() || refresh.isEmpty()) return RefreshResult.UNREACHABLE
                tokenManager.updateTokens(access, refresh)
                RefreshResult.REFRESHED
            }
        } catch (_: Exception) {
            RefreshResult.UNREACHABLE
        }
    }

    /** On a 401, refresh the access token (it only lives 15 minutes) and retry the request once. */
    private fun tokenAuthenticator(tokenManager: TokenManager) = Authenticator { _, response ->
        val request = response.request
        if (request.url.encodedPath.contains("/auth/") || response.priorResponse != null) return@Authenticator null
        synchronized(refreshLock) {
            val sent = request.header("Authorization")?.removePrefix("Bearer ")
            val current = tokenManager.getAccessToken()
            // Another request may have refreshed while this one was in flight; if not, refresh now.
            val usable = if (current != null && current != sent) {
                current
            } else if (refreshSession(tokenManager) == RefreshResult.REFRESHED) {
                tokenManager.getAccessToken()
            } else {
                null
            }
            usable?.let { request.newBuilder().header("Authorization", "Bearer $it").build() }
        }
    }

    private fun authInterceptor(tokenManager: TokenManager): Interceptor {
        return Interceptor { chain ->
            val original = chain.request()
            val requestBuilder = original.newBuilder()
            val token = tokenManager.getAccessToken()
            if (token != null) {
                requestBuilder.addHeader("Authorization", "Bearer $token")
            }
            chain.proceed(requestBuilder.build())
        }
    }

    fun getClient(context: Context): ApiService {
        val tokenManager = TokenManager(context)
        if (retrofit == null) {
            synchronized(ApiClient::class) {
                if (retrofit == null) {
                    val logging = HttpLoggingInterceptor()
                    // Bodies include auth tokens and personal data; never log them in release.
                    logging.level = if (BuildConfig.DEBUG) HttpLoggingInterceptor.Level.BODY else HttpLoggingInterceptor.Level.NONE

                    val client = OkHttpClient.Builder()
                        .addInterceptor(errorMessageInterceptor)
                        .addInterceptor(authInterceptor(tokenManager))
                        .authenticator(tokenAuthenticator(tokenManager))
                        .addInterceptor(logging)
                        .connectTimeout(30, TimeUnit.SECONDS)
                        .readTimeout(30, TimeUnit.SECONDS)
                        .writeTimeout(30, TimeUnit.SECONDS)
                        .build()

                    retrofit = Retrofit.Builder()
                        .baseUrl(BASE_URL)
                        .client(client)
                        .addConverterFactory(GsonConverterFactory.create())
                        .build()
                }
            }
        }
        return retrofit!!.create(ApiService::class.java)
    }
}
