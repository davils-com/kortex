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
import com.davils.kortex.addon.authservice.internal.configuration.between
import com.davils.kortex.addon.authservice.internal.configuration.bounded
import com.davils.kortex.core.configuration.DurationText
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours

/**
 * How accounts come to be, and what a user is asked for.
 *
 * Immutable and thread-safe.
 *
 * @property mode who may create an account.
 * @property username whether a user name is asked for.
 * @property email whether a mail address is asked for.
 * @property phone whether a phone number is asked for.
 * @property confirmationTime how long the link that verifies a mail address can be used.
 * @param askedFields what else a user is asked for.
 * @since 1.0.0
 */
@Serializable
public class AuthRegistrationModel(
    public val mode: RegistrationMode = RegistrationMode.Open,
    public val username: Presence = Presence.Optional,
    public val email: Presence = Presence.Required,
    public val phone: Presence = Presence.Off,
    @Serializable(with = DurationText::class)
    public val confirmationTime: Duration = 24.hours,
    @SerialName("fields")
    private val askedFields: List<RegistrationField> = emptyList(),
) : Validatable {
    /**
     * What else a user is asked for, in the order a frontend shows it.
     *
     * @since 1.0.0
     */
    @Transient
    public val fields: List<RegistrationField> = askedFields.immutableList()

    private val facts: List<Any?> get() = listOf(mode, username, email, phone, confirmationTime, askedFields)

    /**
     * Requires every value to be one the start accepts.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        between(property = ::confirmationTime, duration = confirmationTime, range = Limits.confirmations)
        val isNamed = username != Presence.Off || email != Presence.Off
        val isUnique = fields.distinctBy(RegistrationField::name).size == fields.size
        if (!isNamed) fail(::email, "or username must be asked for", ViolationCodes.MISSING_NAME)
        if (!isUnique) fail(::fields, "must not have a name twice", ViolationCodes.INVALID_FIELD)
        bounded(::fields, fields.size, 0..Limits.MAX_FIELDS)
        within(::fields) { fields.forEach { field -> with(field) { validate() } } }
    }

    /**
     * Compares the values.
     *
     * @param other the other object.
     * @return `true` if [other] says the same.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is AuthRegistrationModel && facts == other.facts

    /**
     * Hashes the values.
     *
     * @return the hash code.
     * @since 1.0.0
     */
    override fun hashCode(): Int = facts.hashCode()

    /**
     * Shows the values.
     *
     * @return the model as text.
     * @since 1.0.0
     */
    override fun toString(): String =
        "AuthRegistrationModel(mode=$mode, username=$username, email=$email, phone=$phone, " +
            "confirmationTime=$confirmationTime, fields=$fields)"
}
