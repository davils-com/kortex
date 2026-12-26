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

@file:OptIn(DavilsInternal::class)

package com.davils.kortex.addon.authservice

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlin.reflect.KProperty

private const val LONGEST_TEXT: Long = 4_096
private val reserved: Set<String> = setOf("username", "email", "phone", "password")
private val names: Regex = Regex("[a-z][a-z0-9_]{0,62}")

/**
 * A field a tenant asks for when a user registers, next to the identifiers and the password.
 *
 * Immutable and thread-safe.
 *
 * @property name the name: a lower-case letter, then at most 62 lower-case letters, digits and underscores, and none of
 * `username`, `email`, `phone` and `password`, which every registration has already.
 * @property kind what the field holds.
 * @property isRequired whether a user has to fill it in.
 * @property isUnique whether two accounts of the tenant may not have the same value.
 * @property isSealed whether the value is encrypted in the database, for personal data nobody searches for.
 * @property isClaim whether the value becomes a claim of the tokens the user agreed to share it with.
 * @property least the fewest characters of a text or the smallest number.
 * @property most the most characters of a text, at most 4,096, or the largest number.
 * @param offered the values of a [FieldKind.Choice].
 * @property version the version of the text of a [FieldKind.Consent].
 * @since 1.0.0
 */
@Serializable
public class RegistrationField(
    public val name: String,
    public val kind: FieldKind = FieldKind.Text,
    @SerialName("required")
    public val isRequired: Boolean = false,
    @SerialName("unique")
    public val isUnique: Boolean = false,
    @SerialName("sealed")
    public val isSealed: Boolean = false,
    @SerialName("claim")
    public val isClaim: Boolean = false,
    public val least: Long? = null,
    public val most: Long? = null,
    @SerialName("options")
    private val offered: List<String> = emptyList(),
    public val version: String? = null,
) : Validatable {
    /**
     * The values of a [FieldKind.Choice].
     *
     * @since 1.0.0
     */
    @Transient
    public val options: List<String> = offered.immutableList()

    private val facts: List<Any?>
        get() = listOf(name, kind, isRequired, isUnique, isSealed, isClaim, least, most, offered, version)

    /**
     * Requires a name that breaks no rule and is not taken, limits that fit each other, options for a choice and
     * a version for a consent.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        val smallest = least ?: Long.MIN_VALUE
        val largest = most ?: Long.MAX_VALUE
        val isText = kind == FieldKind.Text
        val longest = most ?: LONGEST_TEXT
        val isBounded = !isText || longest in 0..LONGEST_TEXT
        val isNamed = names.matches(name) && name !in reserved
        val isChoice = kind == FieldKind.Choice
        val isConsent = kind == FieldKind.Consent
        if (!isNamed) refuse(::name, "must be a free name of lower-case letters, digits and _")
        if (smallest > largest) refuse(::least, "must not be more than most")
        if (!isBounded) refuse(::most, "must be at most $LONGEST_TEXT characters")
        if (isChoice != options.isNotEmpty()) refuse(::options, "belong to a choice, which needs them")
        if (isConsent != (version != null)) refuse(::version, "belongs to a consent, which needs it")
    }

    /**
     * Compares the descriptions.
     *
     * @param other the other object.
     * @return `true` if [other] describes the same field.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is RegistrationField && facts == other.facts

    /**
     * Hashes the description.
     *
     * @return the hash code.
     * @since 1.0.0
     */
    override fun hashCode(): Int = facts.hashCode()

    /**
     * Shows the name and the kind.
     *
     * @return the field as text.
     * @since 1.0.0
     */
    override fun toString(): String = "RegistrationField($name, $kind)"

    private fun ValidationScope.refuse(property: KProperty<*>, reason: String) {
        fail(property, reason, ViolationCodes.INVALID_FIELD)
    }

    internal companion object {
        const val LONGEST: Long = LONGEST_TEXT
    }
}
