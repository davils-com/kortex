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

package com.davils.kortex.addon.authservice.internal.authorization

import com.davils.kortex.addon.authguard.Assurance
import kotlinx.serialization.Serializable
import kotlin.time.Duration

@Serializable
internal class AuthorizationRequest(
    val redirect: String,
    val challenge: String,
    val scopes: Set<String>,
    val audiences: Set<String>,
    val state: String? = null,
    val nonce: String? = null,
    val prompts: Set<String> = emptySet(),
    val maximumAge: Duration? = null,
    val assurance: Assurance? = null,
    val loginHint: String? = null,
) {
    override fun toString(): String = "AuthorizationRequest($scopes, $audiences, $prompts)"
}
