package com.watchfield.protocol

import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

enum class ServerKind {
    GODFIELD_NET,
    CUSTOM_DOGFIELD,
}

data class ServerProfile(
    val id: String,
    val displayName: String,
    val kind: ServerKind,
    val baseUrl: String,
    val functionsBaseUrl: String = baseUrl,
    val firebaseApiKey: String? = null,
    val firebaseProjectId: String? = null,
) {
    companion object {
        const val GODFIELD_API_KEY = "AIzaSyCBvMvZkHymK04BfEaERtbmELhyL8-mtAg"
        const val GODFIELD_PROJECT_ID = "godfield"

        val GODFIELD_NET = ServerProfile(
            id = "godfield_net",
            displayName = "godfield.net (Live)",
            kind = ServerKind.GODFIELD_NET,
            baseUrl = "https://godfield.net",
            functionsBaseUrl = "https://asia-northeast1-godfield.cloudfunctions.net",
            firebaseApiKey = GODFIELD_API_KEY,
            firebaseProjectId = GODFIELD_PROJECT_ID,
        )

        fun customDogfield(
            baseUrl: String,
            displayName: String = "Custom Dogfield",
            id: String = "custom_dogfield",
        ): ServerProfile {
            val normalized = baseUrl.trim().trimEnd('/')
            return ServerProfile(
                id = id,
                displayName = displayName,
                kind = ServerKind.CUSTOM_DOGFIELD,
                baseUrl = normalized,
                functionsBaseUrl = "$normalized/api/functions",
            )
        }
    }
}

class ServerAdapterRegistry(
    private val httpClient: OkHttpClient = defaultHttpClient(),
) {
    fun createTransport(profile: ServerProfile): GodFieldTransport = when (profile.kind) {
        ServerKind.GODFIELD_NET -> GodFieldNetTransport(profile, httpClient)
        ServerKind.CUSTOM_DOGFIELD -> DogfieldLocalTransport(profile, httpClient)
    }

    companion object {
        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .build()
    }
}
