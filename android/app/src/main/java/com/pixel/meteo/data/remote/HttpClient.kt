package com.pixel.meteo.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

class HttpClient {
    val jsonParser: Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .writeTimeout(8, TimeUnit.SECONDS)
        .build()

    suspend fun getString(
        url: String,
        headers: Map<String, String> = emptyMap(),
        timeoutMs: Long = 9000L
    ): String = withContext(Dispatchers.IO) {
        val callClient = if (timeoutMs != 8000L) {
            client.newBuilder()
                .connectTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                .readTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                .build()
        } else {
            client
        }

        val reqBuilder = Request.Builder().url(url).get()
        var hasUa = false
        for ((k, v) in headers) {
            if (v.isNotEmpty()) {
                reqBuilder.header(k, v)
                if (k.equals("user-agent", ignoreCase = true)) {
                    hasUa = true
                }
            }
        }
        if (!hasUa) {
            reqBuilder.header("User-Agent", DEFAULT_USER_AGENT)
        }

        callClient.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IOException("HTTP ${resp.code} for $url")
            }
            resp.body?.string() ?: throw IOException("Empty response body for $url")
        }
    }

    suspend fun getJsonObject(
        url: String,
        headers: Map<String, String> = emptyMap(),
        timeoutMs: Long = 9000L
    ): JsonObject {
        val body = getString(url, headers, timeoutMs)
        val el = jsonParser.parseToJsonElement(body)
        return el as? JsonObject ?: throw IOException("Expected JSON object from $url")
    }

    suspend fun getJsonArray(
        url: String,
        headers: Map<String, String> = emptyMap(),
        timeoutMs: Long = 9000L
    ): JsonArray {
        val body = getString(url, headers, timeoutMs)
        val el = jsonParser.parseToJsonElement(body)
        return el as? JsonArray ?: throw IOException("Expected JSON array from $url")
    }

    companion object {
        const val DEFAULT_USER_AGENT = "PixelMeteoApp/1.0 (Android; https://github.com/pixel-meteo)"
    }
}

internal fun JsonElement?.asObjOrNull(): JsonObject? = this as? JsonObject
internal fun JsonElement?.asArrOrNull(): JsonArray? = this as? JsonArray
internal fun JsonElement?.strOrNull(): String? =
    if (this == null || this is JsonNull) null else runCatching { jsonPrimitive.contentOrNull }.getOrNull()

internal fun JsonElement?.dblOrNull(): Double? =
    if (this == null || this is JsonNull) null else runCatching { jsonPrimitive.doubleOrNull }.getOrNull()

internal fun JsonElement?.intOrNull(): Int? =
    if (this == null || this is JsonNull) null else runCatching {
        jsonPrimitive.intOrNull ?: jsonPrimitive.doubleOrNull?.toInt()
    }.getOrNull()
