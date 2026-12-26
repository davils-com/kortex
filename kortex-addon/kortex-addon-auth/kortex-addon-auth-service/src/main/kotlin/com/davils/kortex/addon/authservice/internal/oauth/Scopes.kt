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

package com.davils.kortex.addon.authservice.internal.oauth

import com.davils.kortex.addon.authservice.OAuthClient

internal object Scopes {
    const val OPENID: String = "openid"
    const val PROFILE: String = "profile"
    const val EMAIL: String = "email"
    const val PHONE: String = "phone"
    const val OFFLINE: String = "offline_access"
    const val EVERYTHING: String = "permissions"
    private const val SCOPE: String = "scope"
    val standard: Set<String> = setOf(OPENID, PROFILE, EMAIL, PHONE, OFFLINE)
    val refused: OAuthFault = OAuthFault(OAuthErrorCode.InvalidScope, "The client may not ask for one of the scopes")
    val foreign: OAuthFault = OAuthFault(OAuthErrorCode.InvalidTarget, "The tokens of the client are not for it")

    fun asked(parameters: Parameters, client: OAuthClient): Set<String> =
        parameters.words(SCOPE) ?: client.scopes - OFFLINE

    fun areAllowed(parameters: Parameters, client: OAuthClient): Boolean =
        client.scopes.containsAll(parameters.words(SCOPE).orEmpty())

    fun narrowed(parameters: Parameters, granted: Set<String>): Set<String>? {
        val asked = parameters.words(SCOPE) ?: granted
        return asked.takeIf { scopes -> granted.containsAll(scopes) }
    }

    fun text(scopes: Set<String>): String = scopes.joinToString(" ")
}
