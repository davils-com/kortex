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

package com.davils.kortex.plugin.kron.internal

import com.davils.kore.core.failure.contained
import com.davils.kron.core.JobId
import com.davils.kron.core.JobOutcome
import com.davils.kron.core.JobRecord
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.time.Instant

private const val FINGERPRINT: String = "fingerprint"
private const val LAST_FIRED_AT: String = "lastFiredAt"
private const val NEXT_FIRE_AT: String = "nextFireAt"
private const val LAST_OUTCOME: String = "lastOutcome"

internal object Records {
    fun encode(record: JobRecord): String {
        val encoded = buildJsonObject {
            put(key = FINGERPRINT, value = record.fingerprint)
            record.lastFiredAt?.let { at -> put(key = LAST_FIRED_AT, value = at.toString()) }
            record.nextFireAt?.let { at -> put(key = NEXT_FIRE_AT, value = at.toString()) }
            record.lastOutcome?.let { outcome -> put(key = LAST_OUTCOME, value = outcome.name) }
        }
        return encoded.toString()
    }

    fun decode(id: JobId, text: String): JobRecord? {
        val decoded = contained {
            val fields = Json.parseToJsonElement(text) as JsonObject
            JobRecord(
                id = id,
                fingerprint = checkNotNull(fields.text(FINGERPRINT)) { "A record names its fingerprint" },
                lastFiredAt = fields.text(LAST_FIRED_AT)?.let(Instant::parse),
                nextFireAt = fields.text(NEXT_FIRE_AT)?.let(Instant::parse),
                lastOutcome = fields.text(LAST_OUTCOME)?.let(JobOutcome::valueOf),
            )
        }
        return decoded.getOrNull()
    }

    private fun JsonObject.text(name: String): String? {
        val value = get(name) as? JsonPrimitive
        return value?.content
    }
}
