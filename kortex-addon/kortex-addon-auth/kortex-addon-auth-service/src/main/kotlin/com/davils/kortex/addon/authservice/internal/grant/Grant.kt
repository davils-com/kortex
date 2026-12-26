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

package com.davils.kortex.addon.authservice.internal.grant

import com.davils.kortex.addon.authguard.Assurance
import com.davils.kortex.addon.authservice.internal.factor.Method
import kotlinx.io.bytestring.ByteString
import kotlin.time.Instant
import kotlin.uuid.Uuid

internal class Grant(
    val id: Uuid,
    val client: String,
    val account: Uuid,
    val session: Uuid,
    val isOffline: Boolean,
    val scopes: Set<String>,
    val audiences: Set<String>,
    val assurance: Assurance,
    val methods: Set<Method>,
    val authenticatedAt: Instant,
    val expiresAt: Instant,
    val refresh: ByteString? = null,
) {
    override fun toString(): String = "Grant($id, $client, $scopes)"
}
