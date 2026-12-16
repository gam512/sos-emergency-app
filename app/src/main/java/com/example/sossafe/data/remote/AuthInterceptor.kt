package com.example.sossafe.data.remote

import com.example.sossafe.core.contract.AuthTokenProvider
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.Response

/**
 * Tự động gắn header `Authorization: Bearer <access_token>` cho mọi request REST.
 * Chỉ chạy trên worker thread của OkHttp.
 */
class AuthInterceptor(
    private val authTokenProvider: AuthTokenProvider,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        if (original.header("Authorization") != null) {
            return chain.proceed(original)
        }
        val token = runBlocking { authTokenProvider.getAccessToken() }
        if (token.isNullOrBlank()) {
            return chain.proceed(original)
        }
        val authedRequest = original.newBuilder()
            .header("Authorization", "Bearer $token")
            .build()
        return chain.proceed(authedRequest)
    }
}
