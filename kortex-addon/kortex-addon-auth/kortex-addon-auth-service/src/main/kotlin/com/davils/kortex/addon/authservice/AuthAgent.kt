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
import com.davils.kore.core.collection.immutableSet
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kortex.addon.authservice.internal.configuration.agentRules
import com.davils.kortex.addon.authservice.internal.configuration.shown
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

/**
 * An agent that calls other agents for the users of every tenant, or for itself.
 *
 * ```yaml
 * agents:
 *   - { peer: "spiffe://example.org/service/orders", audience: orders, targets: [ payment ] }
 * ```
 *
 * It proves who it is with its certificate of the mesh and needs no secret. An agent that only checks tokens and calls
 * nobody is not named here.
 *
 * Immutable and thread-safe.
 *
 * @property peer the SPIFFE ID of the agent.
 * @property audience the audience the agent checks; it can only exchange tokens that are meant for it.
 * @param allowedTargets the audiences of the agents it may call, written as `targets`.
 * @since 1.0.0
 */
@Serializable
public class AuthAgent(
    public val peer: String = "",
    public val audience: String = "",
    @SerialName("targets")
    private val allowedTargets: Set<String> = emptySet(),
) : Validatable {
    /**
     * The audiences of the agents it may call.
     *
     * @since 1.0.0
     */
    @Transient
    public val targets: Set<String> = allowedTargets.immutableSet()

    private val facts: List<Any?> get() = listOf(peer, audience, allowedTargets)

    /**
     * Requires a SPIFFE ID and audiences without a blank.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        agentRules(this@AuthAgent)
    }

    /**
     * Compares the values.
     *
     * @param other the other object.
     * @return `true` if [other] says the same.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is AuthAgent && facts == other.facts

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
     * @return the agent as text.
     * @since 1.0.0
     */
    override fun toString(): String =
        "AuthAgent(peer=${shown(peer)}, audience=${shown(audience)}, targets=${shown(targets.toList())})"
}
