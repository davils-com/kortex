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

import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

internal class Answer(val status: Int, val headers: Headers, val body: JsonObject) {
    val code: String get() = text("code")

    val location: String get() = checkNotNull(headers[HttpHeaders.Location])

    fun text(name: String): String = body.getValue(name).jsonPrimitive.content

    fun list(name: String): List<JsonElement> = body.getValue(name).jsonArray

    override fun toString(): String = "$status $body"

    companion object {
        suspend fun of(response: HttpResponse): Answer {
            val text = response.bodyAsText().ifEmpty { "{}" }
            return Answer(
                status = response.status.value,
                headers = response.headers,
                body = Json.parseToJsonElement(text).jsonObject,
            )
        }
    }
}
