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

package com.davils.kortex.store.fixture

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlin.io.encoding.Base64

private const val OBJECT_START: String = "{"

internal fun encoded(text: String): String = Base64.Default.encode(text.encodeToByteArray())

internal fun decoded(text: String): String = Base64.Default.decode(text).decodeToString()

internal suspend fun posted(client: HttpClient, url: String, body: String): Answer {
    val response = client.post(url) {
        contentType(ContentType.Application.Json)
        setBody(body)
    }
    return answerOf(response)
}

internal suspend fun fetched(client: HttpClient, url: String): Answer = answerOf(client.get(url))

private suspend fun answerOf(response: HttpResponse): Answer {
    val text = response.bodyAsText()
    val json = text.takeIf { found -> found.startsWith(OBJECT_START) }
    val body = json?.let { found -> Json.parseToJsonElement(found).jsonObject }
    return Answer(status = response.status.value, body = body ?: JsonObject(emptyMap()))
}
