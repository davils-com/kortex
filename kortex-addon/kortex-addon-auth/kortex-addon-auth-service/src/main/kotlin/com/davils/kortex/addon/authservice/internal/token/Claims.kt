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

package com.davils.kortex.addon.authservice.internal.token

internal object Claims {
    const val SESSION: String = "sid"
    const val AUTHENTICATED: String = "auth_time"
    const val ASSURANCE: String = "acr"
    const val METHODS: String = "amr"
    const val GRANT: String = "grant_id"
    const val CLIENT: String = "client_id"
    const val SCOPE: String = "scope"
    const val ACTOR: String = "act"
    const val SUBJECT: String = "sub"
    const val NONCE: String = "nonce"
    const val PARTY: String = "azp"
    const val USERNAME: String = "preferred_username"
    const val EMAIL: String = "email"
    const val EMAIL_VERIFIED: String = "email_verified"
    const val PHONE: String = "phone_number"
    const val PHONE_VERIFIED: String = "phone_number_verified"
    val standard: List<String> = listOf(
        "iss",
        SUBJECT,
        "aud",
        "exp",
        "iat",
        NONCE,
        SESSION,
        AUTHENTICATED,
        ASSURANCE,
        METHODS,
        USERNAME,
        EMAIL,
        EMAIL_VERIFIED,
        PHONE,
        PHONE_VERIFIED,
    )
    val kept: List<String> = listOf(SESSION, GRANT, AUTHENTICATED, ASSURANCE, METHODS)
}
