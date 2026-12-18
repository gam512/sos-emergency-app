package com.example.sossafe.data.remote

import kotlinx.coroutines.delay
import retrofit2.Response
import java.io.IOException

/**
 * Kết quả gọi API sau khi đã áp dụng chính sách retry với exponential backoff.
 */
sealed interface ApiCallResult<out T> {
    data class Success<T>(val data: T, val httpCode: Int) : ApiCallResult<T>
    data class HttpError(
        val httpCode: Int,
        val errorCode: String? = null,
        val message: String,
    ) : ApiCallResult<Nothing>
    data class NetworkError(val throwable: IOException) : ApiCallResult<Nothing>
}

/**
 * Thực thi lời gọi Retrofit có retry exponential backoff cho lỗi tạm thời:
 * - Lỗi mạng / timeout (`IOException`)
 * - HTTP `429` hoặc `5xx` (`500..599`)
 *
 * KHÔNG retry các lỗi client `400`, `401` (đã qua [TokenRefreshAuthenticator]), `403`, `404`, `409`, `422`.
 */
suspend fun <T> executeWithBackoff(
    maxAttempts: Int = 3,
    initialDelayMs: Long = 400L,
    factor: Double = 2.0,
    delayFn: suspend (Long) -> Unit = { delay(it) },
    parseErrorMessage: (String?) -> Pair<String?, String?> = { null to null },
    block: suspend () -> Response<T>,
): ApiCallResult<T> {
    var currentDelay = initialDelayMs
    var lastError: ApiCallResult<T>? = null

    for (attempt in 1..maxAttempts.coerceAtLeast(1)) {
        try {
            val response = block()
            if (response.isSuccessful) {
                val body = response.body()
                if (body != null) {
                    return ApiCallResult.Success(body, response.code())
                }
                return ApiCallResult.HttpError(
                    httpCode = response.code(),
                    message = "Phản hồi rỗng từ máy chủ (${response.code()})",
                )
            }

            val code = response.code()
            val rawError = runCatching { response.errorBody()?.string() }.getOrNull()
            val (parsedCode, parsedMsg) = parseErrorMessage(rawError)
            val httpError = ApiCallResult.HttpError(
                httpCode = code,
                errorCode = parsedCode,
                message = parsedMsg ?: defaultHttpErrorMessage(code),
            )

            val shouldRetry = code == 429 || code in 500..599
            if (!shouldRetry || attempt == maxAttempts) {
                return httpError
            }
            lastError = httpError
        } catch (io: IOException) {
            val networkError = ApiCallResult.NetworkError(io)
            if (attempt == maxAttempts) {
                return networkError
            }
            lastError = networkError
        }

        delayFn(currentDelay)
        currentDelay = (currentDelay * factor).toLong()
    }

    return lastError ?: ApiCallResult.HttpError(
        httpCode = 500,
        message = "Không thể kết nối máy chủ SOS.",
    )
}

private fun defaultHttpErrorMessage(code: Int): String = when (code) {
    400 -> "Dữ liệu gửi lên không hợp lệ (400)."
    401 -> "Phiên đăng nhập đã hết hạn (401). Vui lòng đăng nhập lại."
    403 -> "Bạn không có quyền thực hiện thao tác này (403)."
    404 -> "Không tìm thấy sự kiện SOS trên máy chủ (404)."
    409 -> "Trạng thái sự kiện đã thay đổi trên máy chủ (409)."
    422 -> "Thông tin SOS chưa hợp lệ (422)."
    in 500..599 -> "Máy chủ SOS đang bận ($code). Yêu cầu sẽ được đưa vào hàng đợi."
    else -> "Lỗi máy chủ ($code)."
}
