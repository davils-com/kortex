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

internal class OAuthFault(val code: OAuthErrorCode, val description: String) {
    override fun toString(): String = "OAuthFault(${code.code}, $description)"

    companion object {
        val refusedClient: OAuthFault = OAuthFault(
            OAuthErrorCode.InvalidClient,
            "The client is unknown or did not prove who it is",
        )
        val refusedGrant: OAuthFault = OAuthFault(
            OAuthErrorCode.InvalidGrant,
            "The code or the token is unknown, used, expired or not for this client",
        )
        val unavailable: OAuthFault = OAuthFault(
            OAuthErrorCode.TemporarilyUnavailable,
            "The service cannot answer now",
        )

        fun request(description: String): OAuthFault = OAuthFault(OAuthErrorCode.InvalidRequest, description)
    }
}
