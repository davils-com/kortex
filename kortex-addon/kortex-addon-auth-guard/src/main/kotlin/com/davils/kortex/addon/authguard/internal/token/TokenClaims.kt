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

package com.davils.kortex.addon.authguard.internal.token

import com.davils.krypt.jose.JsonValue
import com.davils.krypt.jose.jwt.JwtClaims

internal object TokenClaims {
    const val TYPE: String = "at+jwt"
    const val SUBJECT: String = "sub"
    const val CLIENT: String = "client_id"
    const val SESSION: String = "sid"
    const val GRANT: String = "grant_id"
    const val SCOPE: String = "scope"
    const val ASSURANCE: String = "acr"
    const val AUTHENTICATED: String = "auth_time"
    const val PARTY: String = "azp"
    const val ACTOR: String = "act"
}

internal fun JwtClaims.text(name: String): String? = (this[name] as? JsonValue.Text)?.value

internal fun JwtClaims.scopes(): Set<String> {
    val scope = text(TokenClaims.SCOPE).orEmpty()
    val words = scope.split(' ')
    return words.filterTo(LinkedHashSet(), String::isNotEmpty)
}

internal fun JwtClaims.actors(): List<String> {
    val chain = generateSequence(this[TokenClaims.ACTOR] as? JsonValue.Object) { actor ->
        actor[TokenClaims.ACTOR] as? JsonValue.Object
    }
    val named = chain.mapNotNull { actor -> actor[TokenClaims.SUBJECT] as? JsonValue.Text }
    return named.map(JsonValue.Text::value).toList()
}
