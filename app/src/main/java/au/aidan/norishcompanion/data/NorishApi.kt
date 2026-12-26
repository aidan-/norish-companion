package au.aidan.norishcompanion.data

import java.io.IOException
import java.io.InterruptedIOException
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.BufferedSink

fun serverUrl(input: String): HttpUrl? {
    val text = input.trim()
    if (!Regex("^https?://[^/]", RegexOption.IGNORE_CASE).containsMatchIn(text)) return null
    if (text.any { it.isWhitespace() || it == '\\' || it.isISOControl() }) return null
    val url = text.toHttpUrlOrNull() ?: return null
    if (url.username.isNotEmpty() ||
        url.password.isNotEmpty() ||
        url.query != null ||
        url.fragment != null
    ) {
        return null
    }
    val path = url.encodedPath.trimEnd('/').removeSuffix("/api/v1").trimEnd('/')
    return url.newBuilder().encodedPath("$path/").build()
}

class Connection(
    val server: HttpUrl,
    val key: String,
    val allowHttp: Boolean,
    val id: String = java.util.UUID.randomUUID().toString()
) {
    init {
        require(server.isHttps || allowHttp)
        require(key.isNotEmpty() && key.all { it in '!'..'~' })
    }
}

data class ImportResponse(
    val stage: Stage,
    val recipeId: String? = null,
    val note: String? = null,
    val name: String? = null,
    val retryAfter: Long = 0
)

internal fun retryAfterMillis(value: String?, now: Long = System.currentTimeMillis()): Long {
    val header = value?.trim() ?: return 0
    header.toLongOrNull()?.let { seconds ->
        return TimeUnit.SECONDS.toMillis(seconds.coerceAtLeast(0))
    }
    return try {
        val date = ZonedDateTime.parse(header, DateTimeFormatter.RFC_1123_DATE_TIME)
        (date.toInstant().toEpochMilli() - now).coerceAtLeast(0)
    } catch (_: DateTimeParseException) {
        0
    }
}

private fun Response.recovery(): ImportResponse? = when (code) {
    401, 403 -> ImportResponse(Stage.Auth, note = "Check your API key and permissions in settings.")
    408, 429, in 500..599 -> ImportResponse(
        Stage.Retrying,
        note = if (code == 429) "Rate limited." else "Server unavailable (HTTP $code).",
        retryAfter = retryAfterMillis(header("Retry-After"))
    )
    else -> null
}

private fun JsonObject.recipeName() =
    ((get("recipe") as? JsonObject)?.get("name") as? JsonPrimitive)
        ?.takeIf { it.isString }?.content?.take(200)

private val receiptId = Regex("[a-zA-Z0-9_-]{1,128}")

// OkHttp can follow a 503 Retry-After: 0 even with connection retries disabled.
private class ImportBody(private val json: String) : RequestBody() {
    override fun contentType() = "application/json; charset=utf-8".toMediaType()
    override fun contentLength() = json.toByteArray().size.toLong()
    override fun isOneShot() = true
    override fun writeTo(sink: BufferedSink) {
        sink.writeUtf8(json)
    }
}

class NorishApi {
    private val client = OkHttpClient.Builder()
        .followRedirects(false)
        .retryOnConnectionFailure(false)
        .callTimeout(15, TimeUnit.SECONDS)
        .build()

    suspend fun importUrl(connection: Connection, url: String): ImportResponse =
        withContext(Dispatchers.IO) {
            val payload = buildJsonObject { put("url", url) }
            val endpoint = connection.server.newBuilder().addPathSegments(
                "api/v1/recipes/import/url"
            )
            val request = Request.Builder()
                .url(endpoint.build())
                .header("x-api-key", connection.key)
                .post(ImportBody(payload.toString()))
                .build()
            val unknown = ImportResponse(Stage.Unknown, note = "Check Norish before trying again.")
            try {
                client.newCall(request).execute().use { response ->
                    response.recovery()?.let { return@use it }
                    when (response.code) {
                        200 -> {
                            val json = Json.parseToJsonElement(response.body?.string().orEmpty())
                                as? JsonObject ?: return@use unknown
                            val id = (json["recipeId"] as? JsonPrimitive)?.takeIf { it.isString }
                                ?.content?.takeIf(receiptId::matches) ?: return@use unknown
                            when ((json["status"] as? JsonPrimitive)?.content) {
                                "queued" -> ImportResponse(Stage.Queued, id)
                                "exists" -> ImportResponse(
                                    Stage.Exists,
                                    id,
                                    name = json.recipeName()
                                )
                                else -> unknown
                            }
                        }
                        409 -> ImportResponse(
                            Stage.InFlight,
                            note = "An import is already running. Check Norish for the result."
                        )
                        in 300..499 -> ImportResponse(
                            Stage.Failed,
                            note = "Request rejected (HTTP ${response.code})."
                        )
                        else -> unknown
                    }
                }
            } catch (_: SSLException) {
                ImportResponse(Stage.Failed, note = "Could not verify the secure connection.")
            } catch (_: IOException) {
                ImportResponse(Stage.Retrying, note = "Could not reach Norish.")
            } catch (_: IllegalArgumentException) {
                unknown
            } catch (_: SecurityException) {
                ImportResponse(Stage.Failed, note = "Check network permissions.")
            }
        }

    suspend fun status(connection: Connection, id: String, waitSeconds: Int = 5): ImportResponse? =
        withContext(Dispatchers.IO) {
            if (!receiptId.matches(id)) return@withContext null
            val url = connection.server.newBuilder().addPathSegments("api/v1/recipes/import/status")
                .addPathSegment(id).addQueryParameter("wait", waitSeconds.toString()).build()
            val request = Request.Builder().url(url).header("x-api-key", connection.key).build()
            try {
                client.newCall(request).execute().use { response ->
                    response.recovery()?.let { return@use it }
                    if (!response.isSuccessful) return@use null
                    val data = Json.parseToJsonElement(response.body?.string().orEmpty())
                        as? JsonObject ?: return@use null
                    if ((data["recipeId"] as? JsonPrimitive)?.content != id) return@use null
                    when ((data["status"] as? JsonPrimitive)?.content) {
                        "waiting" -> ImportResponse(Stage.Queued, id)
                        "active" -> ImportResponse(Stage.Active, id)
                        "completed" -> ImportResponse(Stage.Imported, id, name = data.recipeName())
                        "failed" -> ImportResponse(
                            Stage.Failed,
                            id,
                            "Norish could not import this recipe."
                        )
                        else -> null
                    }
                }
            } catch (_: IOException) {
                null
            } catch (_: IllegalArgumentException) {
                null
            } catch (_: SecurityException) {
                null
            }
        }

    // Return only safe user-facing errors. Never display response bodies or request headers.
    suspend fun test(connection: Connection): String? = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(connection.server.newBuilder().addPathSegments("api/v1/recipes/search").build())
            .header("x-api-key", connection.key)
            .post("""{"limit":1}""".toRequestBody("application/json".toMediaType()))
            .build()
        try {
            client.newCall(request).execute().use { response ->
                when (response.code) {
                    200 -> if (validSearch(
                            response.body?.string().orEmpty()
                        )
                    ) {
                        null
                    } else {
                        "Unexpected response. Check the Norish URL and version."
                    }
                    in 300..399 -> "Server redirected the request. Enter the final Norish URL."
                    401 -> "Invalid API key. Check the key and try again."
                    403 -> "Access denied. Check the key’s permissions."
                    404 -> "Norish API not found. Check the server URL."
                    429 -> "Too many requests. Try again later."
                    else -> "Server returned HTTP ${response.code}. Try again later."
                }
            }
        } catch (_: SSLException) {
            "Could not verify the secure connection. Check the server certificate."
        } catch (_: InterruptedIOException) {
            "Connection timed out. Check your network and try again."
        } catch (_: IOException) {
            "Could not reach Norish. Check the address and network access."
        } catch (_: SecurityException) {
            "Network access denied. Check app permissions."
        }
    }

    private fun validSearch(body: String): Boolean = try {
        val result = Json.parseToJsonElement(body) as? JsonObject
        val total = result?.get("total") as? JsonPrimitive
        result?.get("recipes") is JsonArray &&
            total != null &&
            !total.isString &&
            total.intOrNull != null
    } catch (_: IllegalArgumentException) {
        false
    }
}
