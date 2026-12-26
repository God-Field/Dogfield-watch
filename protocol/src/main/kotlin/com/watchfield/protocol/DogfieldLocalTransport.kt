package com.watchfield.protocol

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.sse.EventSource
import okhttp3.sse.EventSourceListener
import okhttp3.sse.EventSources
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicBoolean

class DogfieldLocalTransport(
    override val profile: ServerProfile,
    private val httpClient: OkHttpClient,
) : GodFieldTransport {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val base = profile.baseUrl.trimEnd('/')

    private val authMutex = Mutex()

    @Volatile
    override var currentSession: AuthSession? = null
        private set

    override suspend fun authenticate(): AuthSession = authMutex.withLock {
        withContext(Dispatchers.IO) {
        currentSession?.let { return@withContext it }
        val request = Request.Builder()
            .url("$base/api/auth")
            .post("{}".toRequestBody(jsonMediaType))
            .build()
        httpClient.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw TransportException(response.code, "Local auth failed: ${response.code} $body")
            }
            val obj = json.parseToJsonElement(body).jsonObject
            val session = AuthSession(
                uid = obj["uid"]?.jsonPrimitive?.content ?: error("Missing uid"),
                token = obj["token"]?.jsonPrimitive?.content ?: error("Missing token"),
            )
            currentSession = session
            session
        }
        }
    }

    override suspend fun deleteAccount() = withContext(Dispatchers.IO) {
        val token = currentSession?.token ?: return@withContext
        val request = Request.Builder()
            .url("$base/api/auth")
            .delete()
            .header("Authorization", "Bearer $token")
            .build()
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw TransportException(response.code, "Delete account failed: ${response.code}")
            }
            currentSession = null
        }
    }

    override suspend fun invokeFunction(action: String, payload: JsonObject): JsonObject =
        withContext(Dispatchers.IO) {
            val session = authenticate()
            val request = Request.Builder()
                .url("${profile.functionsBaseUrl.trimEnd('/')}/$action")
                .post(payload.toString().toRequestBody(jsonMediaType))
                .header("Authorization", "Bearer ${session.token}")
                .header("Content-Type", "application/json")
                .build()
            httpClient.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw TransportException(
                        response.code,
                        "Function $action failed (${response.code}): $body",
                    )
                }
                if (body.isBlank()) JsonObject(emptyMap()) else json.parseToJsonElement(body).jsonObject
            }
        }

    override suspend fun getDocument(path: String): JsonObject = withContext(Dispatchers.IO) {
        val session = authenticate()
        val encodedPath = URLEncoder.encode(path, StandardCharsets.UTF_8)
        val request = Request.Builder()
            .url("$base/api/doc?path=$encodedPath")
            .get()
            .header("Authorization", "Bearer ${session.token}")
            .build()
        httpClient.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw TransportException(response.code, "getDocument($path) failed: ${response.code}")
            }
            if (body.isBlank()) JsonObject(emptyMap()) else json.parseToJsonElement(body).jsonObject
        }
    }

    override fun watchDocument(path: String): Flow<JsonObject> = callbackFlow {
        val closed = AtomicBoolean(false)
        var currentSource: EventSource? = null

        val job = launch(Dispatchers.IO) {
            val session = authenticate()
            val encodedPath = URLEncoder.encode(path, StandardCharsets.UTF_8)
            val encodedToken = URLEncoder.encode(session.token, StandardCharsets.UTF_8)
            val url = "$base/api/watch?path=$encodedPath&token=$encodedToken"
            val factory = EventSources.createFactory(httpClient)
            var backoffMs = 300L

            while (!closed.get()) {
                val disconnected = kotlinx.coroutines.CompletableDeferred<Unit>()
                val request = Request.Builder()
                    .url(url)
                    .header("Accept", "text/event-stream")
                    .build()

                currentSource = factory.newEventSource(request, object : EventSourceListener() {
                    override fun onOpen(eventSource: EventSource, response: Response) {
                        backoffMs = 300L
                    }

                    override fun onEvent(
                        eventSource: EventSource,
                        id: String?,
                        type: String?,
                        data: String,
                    ) {
                        if (data.isBlank()) return
                        runCatching {
                            json.parseToJsonElement(data).jsonObject
                        }.onSuccess { parsed ->
                            trySend(parsed)
                        }
                    }

                    override fun onClosed(eventSource: EventSource) {
                        disconnected.complete(Unit)
                    }

                    override fun onFailure(
                        eventSource: EventSource,
                        t: Throwable?,
                        response: Response?,
                    ) {
                        if (response?.code == 403 || response?.code == 404) {
                            closed.set(true)
                            close(TransportException(response.code, "Watch rejected (${response.code})", t))
                        }
                        disconnected.complete(Unit)
                    }
                })

                disconnected.await()
                currentSource?.cancel()
                if (!closed.get()) {
                    delay(backoffMs)
                    backoffMs = (backoffMs * 2).coerceAtMost(4000L)
                }
            }
        }

        awaitClose {
            closed.set(true)
            currentSource?.cancel()
            job.cancel()
        }
    }

    override fun close() {
        currentSession = null
    }
}
