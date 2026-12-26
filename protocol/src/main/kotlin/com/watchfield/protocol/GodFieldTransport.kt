package com.watchfield.protocol

import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.JsonObject

data class AuthSession(
    val uid: String,
    val token: String,
)

class TransportException(
    val statusCode: Int,
    message: String,
    cause: Throwable? = null,
) : RuntimeException(message, cause)

interface GodFieldTransport {
    val profile: ServerProfile
    val currentSession: AuthSession?

    suspend fun authenticate(): AuthSession
    suspend fun deleteAccount()
    suspend fun invokeFunction(action: String, payload: JsonObject): JsonObject
    suspend fun getDocument(path: String): JsonObject
    fun watchDocument(path: String): Flow<JsonObject>
    fun close()
}
