package com.example.cw_thermalpowerstation.data.remote

import com.google.gson.JsonParseException
import com.google.gson.stream.MalformedJsonException
import java.io.EOFException
import java.io.IOException
import java.net.SocketTimeoutException
import kotlinx.coroutines.CancellationException
import retrofit2.HttpException

sealed interface ApiFailure {
    enum class HttpKind { INVALID_REQUEST, NOT_FOUND, CONFLICT, SERVER, OTHER }

    data class Http(val code: Int, val kind: HttpKind, val retryable: Boolean) : ApiFailure
    data object Timeout : ApiFailure
    data object Connection : ApiFailure
    data object InvalidJson : ApiFailure
    data object Unexpected : ApiFailure
}

sealed interface ApiResult<out T> {
    data class Success<T>(val value: T) : ApiResult<T>
    data class Failure(val error: ApiFailure) : ApiResult<Nothing>
}

object ErrorHandler {
    fun classify(error: Exception): ApiFailure = when (error) {
        is CancellationException -> throw error
        is HttpException -> {
            val code = error.code()
            val kind = when (code) {
                400, 422 -> ApiFailure.HttpKind.INVALID_REQUEST
                404 -> ApiFailure.HttpKind.NOT_FOUND
                409 -> ApiFailure.HttpKind.CONFLICT
                in 500..599 -> ApiFailure.HttpKind.SERVER
                else -> ApiFailure.HttpKind.OTHER
            }
            ApiFailure.Http(code, kind, code == 429 || kind == ApiFailure.HttpKind.SERVER)
        }
        is SocketTimeoutException -> ApiFailure.Timeout
        is JsonParseException, is MalformedJsonException, is EOFException,
        is IllegalStateException, is NumberFormatException -> ApiFailure.InvalidJson
        is IOException -> ApiFailure.Connection
        else -> ApiFailure.Unexpected
    }

    suspend fun <T> request(call: suspend () -> T): ApiResult<T> = try {
        ApiResult.Success(call())
    } catch (error: Exception) {
        ApiResult.Failure(classify(error))
    }
}
