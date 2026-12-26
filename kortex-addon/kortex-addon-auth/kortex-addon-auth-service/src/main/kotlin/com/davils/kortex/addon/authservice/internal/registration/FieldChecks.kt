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

import com.davils.kore.core.failure.isolated
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.addon.authservice.FieldKind
import com.davils.kortex.addon.authservice.FieldProblem
import com.davils.kortex.addon.authservice.RegistrationField
import com.davils.kortex.addon.authservice.internal.account.Identifier
import com.davils.kortex.addon.authservice.internal.account.IdentifierKind
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.longOrNull
import java.time.LocalDate

internal class FieldChecks(private val fields: List<RegistrationField>) {
    private val known: Set<String> = fields.map(RegistrationField::name).toSet()

    fun check(submitted: Map<String, JsonElement>): FieldCheck {
        val unknown = submitted.keys.filterNot(known::contains).associateWith { FieldProblem.Unknown }
        val checked = fields.map { field -> field to checked(field, submitted[field.name]) }
        val problems = checked.mapNotNull { (field, outcome) ->
            outcome.failureOrNull()?.let { problem -> field.name to problem }
        }
        val values = checked.mapNotNull { (_, outcome) -> outcome.getOrNull() }
        return FieldCheck(values = values, problems = unknown + problems)
    }

    private fun checked(field: RegistrationField, element: JsonElement?): Outcome<FieldValue?, FieldProblem> {
        val primitive = element as? JsonPrimitive
        val isBlank = primitive != null && primitive.content.isBlank()
        val isAbsent = element == null || element == JsonNull || isBlank
        val missing = Outcome.Failure(FieldProblem.Missing).takeIf { field.isRequired } ?: Outcome.Success(null)
        return missing.takeIf { isAbsent }
            ?: primitive?.let { value -> valueOf(field, value) }
            ?: Outcome.Failure(FieldProblem.Malformed)
    }

    private fun valueOf(field: RegistrationField, value: JsonPrimitive): Outcome<FieldValue, FieldProblem> =
        when (field.kind) {
            FieldKind.Text -> text(field, value)
            FieldKind.Email -> found(field, emailOf(value))
            FieldKind.Phone -> found(field, phoneOf(value))
            FieldKind.Date -> found(field, dateOf(value))
            FieldKind.Number -> number(field, value)
            FieldKind.Choice -> found(field, textOf(value)?.takeIf(field.options::contains))
            FieldKind.Flag -> flag(field, value)
            FieldKind.Consent -> consent(field, value)
        }

    private fun text(field: RegistrationField, value: JsonPrimitive): Outcome<FieldValue, FieldProblem> {
        val text = textOf(value)?.trim() ?: return Outcome.Failure(FieldProblem.Malformed)
        val length = text.codePoints().count()
        val isFitting = length in (field.least ?: 0)..(field.most ?: RegistrationField.LONGEST)
        val isPrintable = text.codePoints().noneMatch { point -> Character.isISOControl(point) || isLone(point) }
        val found = found(field, text.takeIf { isPrintable })
        return found.takeIf { isFitting } ?: Outcome.Failure(FieldProblem.OutOfRange)
    }

    private fun number(field: RegistrationField, value: JsonPrimitive): Outcome<FieldValue, FieldProblem> {
        val number = value.takeUnless(JsonPrimitive::isString)?.longOrNull
            ?: return Outcome.Failure(FieldProblem.Malformed)
        val isFitting = number in (field.least ?: Long.MIN_VALUE)..(field.most ?: Long.MAX_VALUE)
        val found = FieldValue(field = field, value = JsonPrimitive(number), comparable = "$number")
        return Outcome.Success(found).takeIf { isFitting } ?: Outcome.Failure(FieldProblem.OutOfRange)
    }

    private fun flag(field: RegistrationField, value: JsonPrimitive): Outcome<FieldValue, FieldProblem> {
        val isSet = value.takeUnless(JsonPrimitive::isString)?.booleanOrNull
            ?: return Outcome.Failure(FieldProblem.Malformed)
        return Outcome.Success(FieldValue(field = field, value = JsonPrimitive(isSet), comparable = "$isSet"))
    }

    private fun consent(field: RegistrationField, value: JsonPrimitive): Outcome<FieldValue, FieldProblem> {
        val isGiven = value.takeUnless(JsonPrimitive::isString)?.booleanOrNull
            ?: return Outcome.Failure(FieldProblem.Malformed)
        val stored = buildJsonObject {
            put(key = "accepted", element = JsonPrimitive(isGiven))
            put(key = "version", element = JsonPrimitive(field.version))
        }
        val found = FieldValue(field = field, value = stored, comparable = "$isGiven")
        return Outcome.Success(found).takeIf { isGiven || !field.isRequired } ?: Outcome.Failure(FieldProblem.Declined)
    }

    private fun found(field: RegistrationField, text: String?): Outcome<FieldValue, FieldProblem> {
        val value = text?.let { found ->
            FieldValue(field = field, value = JsonPrimitive(found), comparable = found.lowercase())
        }
        return value?.let { found -> Outcome.Success(found) } ?: Outcome.Failure(FieldProblem.Malformed)
    }

    private fun textOf(value: JsonPrimitive): String? = value.takeIf(JsonPrimitive::isString)?.content

    private fun emailOf(value: JsonPrimitive): String? =
        textOf(value)?.let { text -> Identifier.of(IdentifierKind.Email, text) }?.lookup

    private fun phoneOf(value: JsonPrimitive): String? =
        textOf(value)?.let { text -> Identifier.of(IdentifierKind.Phone, text) }?.lookup

    private fun dateOf(value: JsonPrimitive): String? {
        val parsed = isolated { LocalDate.parse(textOf(value).orEmpty()) }
        return parsed.getOrNull()?.toString()
    }

    private fun isLone(point: Int): Boolean = Character.getType(point) == Character.SURROGATE.toInt()
}
