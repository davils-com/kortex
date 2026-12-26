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

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

internal class Reply(val status: Int, val location: String, private val body: JsonObject) {
    val isDone: Boolean get() = status in successes

    val code: String get() = text("code").ifEmpty { "no code" }

    fun text(name: String): String = textOf(body, name)

    fun list(name: String): List<JsonObject> {
        val items = body[name] as? JsonArray
        return items.orEmpty().filterIsInstance<JsonObject>()
    }

    override fun toString(): String = "$status, $code"

    companion object {
        private val successes: IntRange = 200..299

        fun textOf(body: JsonObject, name: String): String = (body[name] as? JsonPrimitive)?.content.orEmpty()
    }
}
