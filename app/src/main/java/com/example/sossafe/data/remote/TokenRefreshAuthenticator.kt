package com.example.sossafe.data.remote

import com.example.sossafe.core.contract.AuthTokenProvider
import com.example.sossafe.core.contract.SecureAuthTokenProvider
import kotlinx.coroutines.runBlocking
import okhttp3.Authenticator
import okhttp3.Request
import okhttp3.Response
import okhttp3.Route

class TokenRefreshAuthenticator(
    private val authTokenProvider: AuthTokenProvider,
    private val authApiService: AuthApiService
) : Authenticator {

    override fun authenticate(
        route: Route?,
        response: Response
    ): Request? {

        if (response.code != 401) {
            return null
        }

        val failedToken = response.request
            .header("Authorization")
            ?.takeIf { it.startsWith("Bearer ") }
            ?.removePrefix("Bearer ")
            ?.trim()

        if (failedToken.isNullOrBlank()) {
            return null
        }

        synchronized(this) {
            runBlocking {
                val provider = authTokenProvider

                if (provider is SecureAuthTokenProvider) {
                    provider.clearTokensIfCurrent(failedToken)
                }
            }
        }

        return null
    }
}