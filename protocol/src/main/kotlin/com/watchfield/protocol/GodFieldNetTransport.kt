package com.watchfield.protocol

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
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

/**
 * Transport adapter for live `godfield.net` (Firebase Anonymous Auth + Cloud Functions + Firestore REST).
 */
class GodFieldNetTransport(
    override val profile: ServerProfile,
    private val httpClient: OkHttpClient,
    private val watchPollIntervalMs: Long = 650L,
) : GodFieldTransport {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private val apiKey: String = profile.firebaseApiKey ?: ServerProfile.GODFIELD_API_KEY
    private val projectId: String = profile.firebaseProjectId ?: ServerProfile.GODFIELD_PROJECT_ID

    private val authMutex = Mutex()

    @Volatile
    override var currentSession: AuthSession? = null
        private set

    @Volatile
    private var refreshToken: String? = null

    override suspend fun authenticate(): AuthSession = refreshOrAuthenticate(forceRefresh = false)

    private suspend fun refreshOrAuthenticate(forceRefresh: Boolean): AuthSession = authMutex.withLock {
        withContext(Dispatchers.IO) {
        if (!forceRefresh) {
            currentSession?.let { return@withContext it }
        }
        val rt = refreshToken
        if (forceRefresh && rt != null) {
            val formType = "application/x-www-form-urlencoded".toMediaType()
            val refreshReq = Request.Builder()
                .url("https://securetoken.googleapis.com/v1/token?key=$apiKey")
                .post("grant_type=refresh_token&refresh_token=$rt".toRequestBody(formType))
                .build()
            val refreshed = runCatching {
                httpClient.newCall(refreshReq).execute().use { response ->
                    if (!response.isSuccessful) return@use null
                    val body = response.body?.string().orEmpty()
                    val obj = json.parseToJsonElement(body).jsonObject
                    val newToken = obj["id_token"]?.jsonPrimitive?.content ?: return@use null
                    val newUid = obj["user_id"]?.jsonPrimitive?.content ?: currentSession?.uid ?: return@use null
                    obj["refresh_token"]?.jsonPrimitive?.content?.let { refreshToken = it }
                    AuthSession(uid = newUid, token = newToken)
                }
            }.getOrNull()
            if (refreshed != null) {
                currentSession = refreshed
                return@withContext refreshed
            }
        }
        val url = "https://identitytoolkit.googleapis.com/v1/accounts:signUp?key=$apiKey"
        val request = Request.Builder()
            .url(url)
            .post("""{"returnSecureToken":true}""".toRequestBody(jsonMediaType))
            .build()
        httpClient.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw TransportException(response.code, "Firebase anonymous auth failed: ${response.code} $body")
            }
            val obj = json.parseToJsonElement(body).jsonObject
            refreshToken = obj["refreshToken"]?.jsonPrimitive?.content
            val session = AuthSession(
                uid = obj["localId"]?.jsonPrimitive?.content ?: error("Missing localId"),
                token = obj["idToken"]?.jsonPrimitive?.content ?: error("Missing idToken"),
            )
            currentSession = session
            session
        }
        }
    }

    override suspend fun deleteAccount() = withContext(Dispatchers.IO) {
        val token = currentSession?.token ?: return@withContext
        val url = "https://identitytoolkit.googleapis.com/v1/accounts:delete?key=$apiKey"
        val request = Request.Builder()
            .url(url)
            .post("""{"idToken":"$token"}""".toRequestBody(jsonMediaType))
            .build()
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw TransportException(response.code, "Firebase deleteUser failed: ${response.code}")
            }
            currentSession = null
            refreshToken = null
        }
    }

    override suspend fun invokeFunction(action: String, payload: JsonObject): JsonObject =
        withContext(Dispatchers.IO) {
            for (attempt in 0..1) {
                val session = refreshOrAuthenticate(forceRefresh = attempt > 0)
                val request = Request.Builder()
                    .url("${profile.functionsBaseUrl.trimEnd('/')}/$action")
                    .post(payload.toString().toRequestBody(jsonMediaType))
                    .header("Authorization", "Bearer ${session.token}")
                    .header("Content-Type", "application/json")
                    .build()
                httpClient.newCall(request).execute().use { response ->
                    val body = response.body?.string().orEmpty()
                    if (response.code == 401 && attempt == 0) {
                        return@use
                    }
                    if (!response.isSuccessful) {
                        throw TransportException(
                            response.code,
                            "Cloud Function $action failed (${response.code}): $body",
                        )
                    }
                    return@withContext if (body.isBlank()) {
                        JsonObject(emptyMap())
                    } else {
                        json.parseToJsonElement(body).jsonObject
                    }
                }
            }
            error("Unreachable")
        }

    override suspend fun getDocument(path: String): JsonObject = withContext(Dispatchers.IO) {
        for (attempt in 0..1) {
            val session = refreshOrAuthenticate(forceRefresh = attempt > 0)
            val cleanPath = path.trimStart('/')
            val url = "https://firestore.googleapis.com/v1/projects/$projectId/databases/(default)/documents/$cleanPath"
            val request = Request.Builder()
                .url(url)
                .get()
                .header("Authorization", "Bearer ${session.token}")
                .build()
            httpClient.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (response.code == 401 && attempt == 0) {
                    return@use
                }
                if (!response.isSuccessful) {
                    throw TransportException(response.code, "Firestore getDoc($path) failed: ${response.code} $body")
                }
                val raw = json.parseToJsonElement(body).jsonObject
                return@withContext WireCodec.unwrapFirestoreDocument(raw)
            }
        }
        error("Unreachable")
    }

    override fun watchDocument(path: String): Flow<JsonObject> = flow {
        var lastRaw: JsonObject? = null
        while (currentCoroutineContext().isActive) {
            val delayMs = try {
                val doc = getDocument(path)
                if (doc != lastRaw) {
                    lastRaw = doc
                    emit(doc)
                }
                watchPollIntervalMs
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                1500L
            }
            delay(delayMs)
        }
    }.flowOn(Dispatchers.IO)

    override fun close() {
        currentSession = null
        refreshToken = null
    }
}
