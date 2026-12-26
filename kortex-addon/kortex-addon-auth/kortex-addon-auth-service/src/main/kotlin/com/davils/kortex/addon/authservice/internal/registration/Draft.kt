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

package com.davils.kortex.addon.authservice.internal.registration

import com.davils.kortex.addon.authservice.internal.account.Attribute
import com.davils.kortex.addon.authservice.internal.account.Identifier
import com.davils.kortex.addon.authservice.internal.account.IdentifierKind
import com.davils.kortex.addon.authservice.internal.password.StoredPassword
import kotlinx.io.bytestring.ByteString
import kotlin.uuid.Uuid

internal class Draft(
    val account: Uuid,
    val identifiers: List<Identifier>,
    val attributes: List<Attribute>,
    val password: StoredPassword,
    val invitation: ByteString?,
) {
    val username: Identifier? get() = of(IdentifierKind.Username)

    val email: Identifier? get() = of(IdentifierKind.Email)

    private fun of(kind: IdentifierKind): Identifier? = identifiers.firstOrNull { found -> found.kind == kind }
}
