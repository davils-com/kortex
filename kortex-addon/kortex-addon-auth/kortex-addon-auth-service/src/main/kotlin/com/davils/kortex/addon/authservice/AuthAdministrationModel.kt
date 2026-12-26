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
import com.davils.kore.core.collection.immutableMap
import com.davils.kore.core.collection.immutableSet
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kortex.addon.authservice.internal.configuration.between
import com.davils.kortex.addon.authservice.internal.configuration.owners
import com.davils.kortex.core.configuration.DurationText
import com.davils.kortex.network.server.Exposure
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days

/**
 * Who administers the tenants and where: the users, the roles and the audit trail.
 *
 * Immutable and thread-safe.
 *
 * @property auditTime how long the audit trail is kept; never less than 90 days.
 * @property isLeavingAllowed whether a user can delete the own account.
 * @param allowedExposures the listeners with the API of the administrators; only the mesh by default. A frontend in a
 * browser needs `Public`.
 * @param ownerCodes the file with the code of the first owner, by the name of the tenant.
 * @since 1.0.0
 */
@Serializable
public class AuthAdministrationModel(
    @Serializable(with = DurationText::class)
    public val auditTime: Duration = 365.days,
    @SerialName("allowLeaving")
    public val isLeavingAllowed: Boolean = true,
    @SerialName("exposures")
    private val allowedExposures: Set<Exposure> = setOf(Exposure.Mesh),
    @SerialName("owners")
    private val ownerCodes: Map<String, String> = emptyMap(),
) : Validatable {
    /**
     * The listeners with the API of the administrators; none turns it off.
     *
     * @since 1.0.0
     */
    @Transient
    public val exposures: Set<Exposure> = allowedExposures.immutableSet()

    /**
     * The names of the files of the directory `--secrets` with the code of the first owner, by the name of the tenant:
     * 32 random bytes in base64url. The user who sends the code first gets the role `platform.owner`; after that the
     * code is worth nothing.
     *
     * @since 1.0.0
     */
    @Transient
    public val owners: Map<String, String> = ownerCodes.immutableMap()

    private val facts: List<Any?> get() = listOf(auditTime, isLeavingAllowed, allowedExposures, ownerCodes)

    /**
     * Requires every value to be one the start accepts.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        between(property = ::auditTime, duration = auditTime, range = Limits.audits)
        owners(::owners, owners)
    }

    /**
     * Compares the values.
     *
     * @param other the other object.
     * @return `true` if [other] says the same.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is AuthAdministrationModel && facts == other.facts

    /**
     * Hashes the values.
     *
     * @return the hash code.
     * @since 1.0.0
     */
    override fun hashCode(): Int = facts.hashCode()

    /**
     * Shows the values, never a code.
     *
     * @return the model as text.
     * @since 1.0.0
     */
    override fun toString(): String =
        "AuthAdministrationModel(auditTime=$auditTime, isLeavingAllowed=$isLeavingAllowed, exposures=$exposures, " +
            "owners=${owners.keys})"
}
