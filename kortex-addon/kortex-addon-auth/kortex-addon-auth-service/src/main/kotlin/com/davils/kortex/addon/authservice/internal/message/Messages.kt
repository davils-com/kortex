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

package com.davils.kortex.addon.authservice.internal.message

import com.davils.kortex.addon.authservice.internal.login.Toolbox
import com.davils.kostgres.core.statement.statement
import com.davils.kostgres.core.transaction.Transaction
import kotlinx.io.bytestring.encodeToByteString
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlin.time.Instant
import kotlin.uuid.Uuid

internal class Messages(
    private val transaction: Transaction,
    private val tenant: Uuid,
    private val tools: Toolbox,
) {
    suspend fun enqueue(message: Message, at: Instant) {
        val id = tools.ids.next()
        val content = buildJsonObject {
            put(key = "recipient", element = JsonPrimitive(message.recipient))
            put(key = "token", element = JsonPrimitive(message.token?.reveal { text -> text.concatToString() }))
        }
        val sealed = tools.sealing.seal("$content".encodeToByteString(), purpose(tenant, id))
        val enqueued = statement(
            "insert into kortex_auth.messages (tenant, id, kind, sealed, due_at, created_at) " +
                "values (:tenant, :id, :kind, :sealed, :at, :at)",
        ) {
            uuid(name = "tenant", value = tenant)
            uuid(name = "id", value = id)
            text(name = "kind", value = message.kind.stored)
            bytes(name = "sealed", value = sealed.toByteArray())
            instant(name = "at", value = at)
        }
        with(transaction) { execute(enqueued).bind() }
    }

    companion object {
        fun purpose(tenant: Uuid, id: Uuid): String = "message $tenant $id"
    }
}
