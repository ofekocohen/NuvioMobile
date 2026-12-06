package com.nuvio.app.features.remote

import com.nuvio.app.features.addons.httpRequestRaw
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeout

class TvRemoteHttpException(
    val statusCode: Int,
    val errorCode: String? = null,
    override val message: String = "HTTP $statusCode${errorCode?.let { " ($it)" }.orEmpty()}",
) : Exception(message)

data class TvRemoteRawHttpResponse(
    val status: Int,
    val body: String,
)

interface TvRemoteHttpClient {
    suspend fun request(
        method: String,
        url: String,
        headers: Map<String, String>,
        body: String,
        maxResponseBodyBytes: Int,
    ): TvRemoteRawHttpResponse
}

internal object DefaultTvRemoteHttpClient : TvRemoteHttpClient {
    override suspend fun request(
        method: String,
        url: String,
        headers: Map<String, String>,
        body: String,
        maxResponseBodyBytes: Int,
    ): TvRemoteRawHttpResponse {
        val raw = httpRequestRaw(
            method = method,
            url = url,
            headers = headers,
            body = body,
            followRedirects = false,
            maxResponseBodyBytes = maxResponseBodyBytes,
        )
        return TvRemoteRawHttpResponse(status = raw.status, body = raw.body)
    }
}

interface TvRemoteTransport {
    suspend fun fetchInfo(host: String, port: Int): Result<TvRemoteDeviceInfo>
    suspend fun pair(host: String, port: Int, request: TvRemotePairRequest): Result<TvRemotePairResponse>
    suspend fun fetchState(host: String, port: Int, sessionToken: String): Result<TvRemoteStateResponse>
    suspend fun sendCommand(
        host: String,
        port: Int,
        sessionToken: String,
        request: TvRemoteCommandRequest,
    ): Result<TvRemoteCommandResponse>
    suspend fun unpair(host: String, port: Int, sessionToken: String): Result<Unit>
}

class HttpTvRemoteTransport(
    private val httpClient: TvRemoteHttpClient = DefaultTvRemoteHttpClient,
    private val infoTimeoutMs: Long = INFO_TIMEOUT_MS,
    private val pairTimeoutMs: Long = PAIR_TIMEOUT_MS,
    private val commandTimeoutMs: Long = COMMAND_TIMEOUT_MS,
) : TvRemoteTransport {

    override suspend fun fetchInfo(host: String, port: Int): Result<TvRemoteDeviceInfo> = runRequest {
        val url = "${TvRemoteProtocol.baseUrl(host, port)}/remote/info"
        val response = withTimeout(infoTimeoutMs) {
            httpClient.request(
                method = "GET",
                url = url,
                headers = mapOf("Accept" to "application/json"),
                body = "",
                maxResponseBodyBytes = MAX_RESPONSE_BYTES,
            )
        }
        if (response.status !in 200..299) {
            throw TvRemoteHttpException(response.status)
        }
        TvRemoteProtocol.json.decodeFromString(TvRemoteDeviceInfo.serializer(), response.body)
    }

    override suspend fun pair(
        host: String,
        port: Int,
        request: TvRemotePairRequest,
    ): Result<TvRemotePairResponse> = runRequest {
        val url = "${TvRemoteProtocol.baseUrl(host, port)}/remote/pair"
        val body = TvRemoteProtocol.json.encodeToString(TvRemotePairRequest.serializer(), request)
        val response = withTimeout(pairTimeoutMs) {
            httpClient.request(
                method = "POST",
                url = url,
                headers = mapOf(
                    "Accept" to "application/json",
                    "Content-Type" to "application/json; charset=utf-8",
                ),
                body = body,
                maxResponseBodyBytes = MAX_RESPONSE_BYTES,
            )
        }
        val parsed = runCatching {
            TvRemoteProtocol.json.decodeFromString(TvRemotePairResponse.serializer(), response.body)
        }.getOrNull()
        if (response.status !in 200..299) {
            throw TvRemoteHttpException(response.status, parsed?.error)
        }
        parsed ?: throw TvRemoteHttpException(response.status, "invalid_response")
    }

    override suspend fun fetchState(
        host: String,
        port: Int,
        sessionToken: String,
    ): Result<TvRemoteStateResponse> = runRequest {
        val url = "${TvRemoteProtocol.baseUrl(host, port)}/remote/state"
        val response = withTimeout(infoTimeoutMs) {
            httpClient.request(
                method = "GET",
                url = url,
                headers = mapOf(
                    "Accept" to "application/json",
                    TvRemoteProtocol.TOKEN_HEADER to sessionToken,
                ),
                body = "",
                maxResponseBodyBytes = MAX_RESPONSE_BYTES,
            )
        }
        val parsed = runCatching {
            TvRemoteProtocol.json.decodeFromString(TvRemoteStateResponse.serializer(), response.body)
        }.getOrNull()
        if (response.status !in 200..299) {
            throw TvRemoteHttpException(response.status, parsed?.error)
        }
        parsed ?: throw TvRemoteHttpException(response.status, "invalid_response")
    }

    override suspend fun sendCommand(
        host: String,
        port: Int,
        sessionToken: String,
        request: TvRemoteCommandRequest,
    ): Result<TvRemoteCommandResponse> = runRequest {
        val url = "${TvRemoteProtocol.baseUrl(host, port)}/remote/command"
        val body = TvRemoteProtocol.json.encodeToString(TvRemoteCommandRequest.serializer(), request)
        val response = withTimeout(commandTimeoutMs) {
            httpClient.request(
                method = "POST",
                url = url,
                headers = mapOf(
                    "Accept" to "application/json",
                    "Content-Type" to "application/json; charset=utf-8",
                    TvRemoteProtocol.TOKEN_HEADER to sessionToken,
                ),
                body = body,
                maxResponseBodyBytes = MAX_RESPONSE_BYTES,
            )
        }
        val parsed = runCatching {
            TvRemoteProtocol.json.decodeFromString(TvRemoteCommandResponse.serializer(), response.body)
        }.getOrNull()
        if (response.status !in 200..299) {
            throw TvRemoteHttpException(response.status, parsed?.error)
        }
        parsed ?: throw TvRemoteHttpException(response.status, "invalid_response")
    }

    override suspend fun unpair(
        host: String,
        port: Int,
        sessionToken: String,
    ): Result<Unit> = runRequest {
        val url = "${TvRemoteProtocol.baseUrl(host, port)}/remote/unpair"
        withTimeout(infoTimeoutMs) {
            httpClient.request(
                method = "POST",
                url = url,
                headers = mapOf(
                    "Accept" to "application/json",
                    TvRemoteProtocol.TOKEN_HEADER to sessionToken,
                ),
                body = "",
                maxResponseBodyBytes = MAX_RESPONSE_BYTES,
            )
        }
        Unit
    }

    private suspend inline fun <T> runRequest(block: () -> T): Result<T> =
        try {
            Result.success(block())
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            Result.failure(error)
        }

    companion object : TvRemoteTransport by HttpTvRemoteTransport() {
        private const val INFO_TIMEOUT_MS = 2_500L
        private const val PAIR_TIMEOUT_MS = 4_000L
        private const val COMMAND_TIMEOUT_MS = 4_000L
        private const val MAX_RESPONSE_BYTES = 128 * 1024
    }
}
