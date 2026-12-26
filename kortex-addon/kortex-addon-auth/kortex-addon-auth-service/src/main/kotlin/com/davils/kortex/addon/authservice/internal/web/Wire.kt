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

package com.davils.kortex.addon.authservice.internal.web

import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.addon.authguard.Assurance
import com.davils.kortex.addon.authservice.FieldKind
import com.davils.kortex.addon.authservice.FieldProblem
import com.davils.kortex.addon.authservice.PasswordProblem
import com.davils.kortex.addon.authservice.RegistrationMode
import com.davils.kortex.addon.authservice.api.model.AuthAccountState
import com.davils.kortex.addon.authservice.api.model.AuthAssurance
import com.davils.kortex.addon.authservice.api.model.AuthFieldKind
import com.davils.kortex.addon.authservice.api.model.AuthFieldProblem
import com.davils.kortex.addon.authservice.api.model.AuthIdentifierKind
import com.davils.kortex.addon.authservice.api.model.AuthMethod
import com.davils.kortex.addon.authservice.api.model.AuthPasswordProblem
import com.davils.kortex.addon.authservice.api.model.AuthRegistrationMode
import com.davils.kortex.addon.authservice.internal.account.AccountState
import com.davils.kortex.addon.authservice.internal.account.IdentifierKind
import com.davils.kortex.addon.authservice.internal.factor.Method
import com.davils.krypt.core.SecretText
import com.davils.krypt.core.encoding.Base64
import com.davils.krypt.core.encoding.Base64Alphabet
import kotlinx.io.bytestring.ByteString

internal object Wire {
    fun fieldProblem(problem: FieldProblem): AuthFieldProblem = AuthFieldProblem(nameOf(problem))

    fun passwordProblem(problem: PasswordProblem): AuthPasswordProblem = AuthPasswordProblem(nameOf(problem))

    fun method(method: Method): AuthMethod = AuthMethod(nameOf(method))

    fun assurance(assurance: Assurance): AuthAssurance = AuthAssurance(nameOf(assurance))

    fun state(state: AccountState): AuthAccountState = AuthAccountState(nameOf(state))

    fun identifierKind(kind: IdentifierKind): AuthIdentifierKind = AuthIdentifierKind(nameOf(kind))

    fun fieldKind(kind: FieldKind): AuthFieldKind = AuthFieldKind(nameOf(kind))

    fun mode(mode: RegistrationMode): AuthRegistrationMode = AuthRegistrationMode(nameOf(mode))

    fun methodOf(method: AuthMethod): Method? = Method.entries.find { known -> nameOf(known) == method.value }

    fun text(bytes: ByteString): String = Base64.encode(
        bytes = bytes,
        alphabet = Base64Alphabet.Url,
        padding = false,
    )

    fun bytes(text: String): ByteString? {
        val decoded = Base64.decode(text = text, alphabet = Base64Alphabet.Url, padding = false)
        return decoded.getOrNull()
    }

    fun shown(secret: SecretText): String = secret.reveal { text -> text.concatToString() }

    private fun nameOf(entry: Enum<*>): String = entry.name.take(1).lowercase() + entry.name.drop(1)
}
