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

package com.davils.kortex.example.people

import com.davils.krypt.tls.TlsContext
import io.ktor.client.HttpClient
import io.ktor.client.engine.java.Java
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.forms.FormDataContent
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.Url
import io.ktor.http.contentType
import io.ktor.http.parametersOf
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import java.net.http.HttpClient as JdkHttpClient

internal class Page(
    private val address: String,
    private val origin: String,
    tls: TlsContext,
    kept: Map<String, String>,
) : AutoCloseable {
    private val known: MutableMap<String, String> = kept.toMutableMap()
    private val client: HttpClient = HttpClient(Java) {
        followRedirects = false
        engine {
            protocolVersion = JdkHttpClient.Version.HTTP_1_1
            config {
                proxy(JdkHttpClient.Builder.NO_PROXY)
                sslContext(tls.sslContext)
                sslParameters(tls.parameters(Url(address).host))
            }
        }
    }

    val cookies: Map<String, String> get() = known.toMap()

    suspend fun get(path: String, parameters: Map<String, String> = emptyMap()): Reply =
        call(HttpMethod.Get, path) { parameters.forEach { (name, value) -> parameter(key = name, value = value) } }

    suspend fun delete(path: String): Reply = call(HttpMethod.Delete, path)

    suspend fun post(path: String, body: JsonObject): Reply = call(HttpMethod.Post, path) { json(body) }

    suspend fun put(path: String, body: JsonObject, token: String? = null): Reply = call(HttpMethod.Put, path) {
        if (token != null) header(key = HttpHeaders.Authorization, value = "Bearer $token")
        json(body)
    }

    suspend fun form(path: String, fields: Map<String, String>): Reply = call(HttpMethod.Post, path) {
        setBody(FormDataContent(parametersOf(fields.mapValues { (_, value) -> listOf(value) })))
    }

    override fun close() {
        client.close()
    }

    override fun toString(): String = "Page($address)"

    private fun HttpRequestBuilder.json(body: JsonObject) {
        contentType(ContentType.Application.Json)
        setBody("$body")
    }

    private suspend fun call(method: HttpMethod, path: String, block: HttpRequestBuilder.() -> Unit = {}): Reply {
        val sent = known.map { (name, value) -> "$name=$value" }
        val response = client.request("$address$path") {
            this.method = method
            header(key = HttpHeaders.Origin, value = origin)
            if (sent.isNotEmpty()) header(key = HttpHeaders.Cookie, value = sent.joinToString("; "))
            block()
        }
        val written = response.headers.getAll(HttpHeaders.SetCookie).orEmpty()
        written.forEach(::keep)
        return replyOf(response)
    }

    private fun keep(cookie: String) {
        val pair = cookie.substringBefore(';')
        val name = pair.substringBefore('=')
        val value = pair.substringAfter('=')
        if (value.isEmpty()) known.remove(name)
        if (value.isNotEmpty()) known[name] = value
    }

    private suspend fun replyOf(response: HttpResponse): Reply {
        val text = response.bodyAsText()
        val isJson = response.headers[HttpHeaders.ContentType].orEmpty().contains("json")
        val body = text.takeIf { isJson }?.let(Json::parseToJsonElement) as? JsonObject
        return Reply(
            status = response.status.value,
            location = response.headers[HttpHeaders.Location].orEmpty(),
            body = body ?: JsonObject(emptyMap()),
        )
    }
}
