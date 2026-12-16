package com.example.sossafe.core.di

import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor

/**
 * Chỉ gắn OkHttp logging ở bản debug và che header nhạy cảm (Authorization, Cookie).
 * Dùng Level.HEADERS để tránh xả tọa độ GPS/số điện thoại thô ra Logcat.
 */
internal fun OkHttpClient.Builder.applyDebugLogging(): OkHttpClient.Builder {
    val logger = HttpLoggingInterceptor().apply {
        redactHeader("Authorization")
        redactHeader("Cookie")
        level = HttpLoggingInterceptor.Level.HEADERS
    }
    return addInterceptor(logger)
}
