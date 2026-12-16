package com.example.sossafe.core.di

import okhttp3.OkHttpClient

/**
 * Bản release không gắn logging interceptor và không đóng gói thư viện logging-interceptor vào APK.
 */
internal fun OkHttpClient.Builder.applyDebugLogging(): OkHttpClient.Builder = this
