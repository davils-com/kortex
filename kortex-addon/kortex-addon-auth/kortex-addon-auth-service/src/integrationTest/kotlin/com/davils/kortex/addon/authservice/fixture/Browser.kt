/*
 * Copyright 2026 Davils
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.davils.kortex.addon.authservice.fixture

import io.ktor.client.HttpClient
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.contentType
import kotlinx.serialization.json.JsonObject

internal class Browser(private val client: HttpClient, private val slug: String, private val origin: String?) {
    val cookies: MutableMap<String, String> = mutableMapOf()

    suspend fun get(path: String): Answer = call(HttpMethod.Get, path)

    suspend fun delete(path: String): Answer = call(HttpMethod.Delete, path)

    suspend fun put(path: String, body: JsonObject): Answer = call(HttpMethod.Put, path) { json(body) }

    suspend fun post(path: String, body: JsonObject? = null): Answer = call(HttpMethod.Post, path) {
        if (body != null) json(body)
    }

    private fun HttpRequestBuilder.json(body: JsonObject) {
        contentType(ContentType.Application.Json)
        setBody("$body")
    }

    private suspend fun call(method: HttpMethod, path: String, block: HttpRequestBuilder.() -> Unit = {}): Answer {
        val response = client.request("/auth/$slug/$path") {
            this.method = method
            header(key = HttpHeaders.UserAgent, value = "Firefox")
            if (origin != null) header(key = HttpHeaders.Origin, value = origin)
            if (cookies.isNotEmpty()) header(key = HttpHeaders.Cookie, value = sent())
            block()
        }
        val written = response.headers.getAll(HttpHeaders.SetCookie).orEmpty()
        written.forEach(::keep)
        return Answer.of(response)
    }

    private fun sent(): String {
        val pairs = cookies.map { (name, value) -> "$name=$value" }
        return pairs.joinToString("; ")
    }

    private fun keep(cookie: String) {
        val (name, value) = cookie.substringBefore(';').split('=', limit = 2)
        if (value.isEmpty()) cookies.remove(name)
        if (value.isNotEmpty()) cookies[name] = value
    }
}
