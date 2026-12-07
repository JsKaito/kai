package com.kai.utils

import com.google.gson.JsonElement
import com.google.gson.JsonParser
import com.kai.Kai
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

/**
 * Simple blocking HTTP helpers. Always call them from a background thread.
 */
object ApiUtils {
    val httpClient: HttpClient = HttpClient.newBuilder()
        .followRedirects(HttpClient.Redirect.NORMAL)
        .connectTimeout(Duration.ofSeconds(15))
        .build()

    private val userAgent = "${Kai.MOD_NAME}/${Kai.VERSION}"

    /** Downloads and parses JSON, or returns null if the request failed. */
    fun getJson(url: String): JsonElement? {
        val request = HttpRequest.newBuilder(URI.create(url))
            .timeout(Duration.ofSeconds(30))
            .header("User-Agent", userAgent)
            .GET()
            .build()
        return try {
            val response = httpClient.send(request, HttpResponse.BodyHandlers.ofString())
            if (response.statusCode() != 200) {
                Kai.logger.warn("Request to $url failed: HTTP ${response.statusCode()}")
                null
            } else {
                JsonParser.parseString(response.body())
            }
        } catch (e: Exception) {
            Kai.logger.warn("Request to $url failed", e)
            null
        }
    }
}
