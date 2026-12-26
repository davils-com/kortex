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

import com.davils.kortex.addon.authservice.FieldProblem
import com.davils.kortex.addon.authservice.Presence
import com.davils.kortex.addon.authservice.internal.account.Identifier
import com.davils.kortex.addon.authservice.internal.account.IdentifierKind

internal class IdentifierChecks(private val asked: Map<IdentifierKind, Presence>) {
    fun problems(submitted: Map<IdentifierKind, String>): Map<String, FieldProblem> {
        val found = IdentifierKind.entries.associate { kind -> kind.stored to problem(kind, submitted[kind]) }
        return found.mapNotNull { (name, problem) -> problem?.let { known -> name to known } }.toMap()
    }

    fun identifiers(submitted: Map<IdentifierKind, String>): List<Identifier> =
        submitted.mapNotNull { (kind, text) -> Identifier.of(kind, text) }

    private fun problem(kind: IdentifierKind, text: String?): FieldProblem? {
        val presence = asked[kind] ?: Presence.Off
        val missing = FieldProblem.Missing.takeIf { text.isNullOrBlank() && presence == Presence.Required }
        val present = text?.takeUnless(String::isBlank)
        val unknown = FieldProblem.Unknown.takeIf { present != null && presence == Presence.Off }
        val malformed = FieldProblem.Malformed.takeIf { present != null && Identifier.of(kind, present) == null }
        return missing ?: unknown ?: malformed
    }
}
