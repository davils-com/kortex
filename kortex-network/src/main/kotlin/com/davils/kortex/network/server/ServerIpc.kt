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

package com.davils.kortex.network.server

import com.davils.konnect.ipc.core.address.IpcName
import com.davils.konnect.ipc.core.address.IpcScope
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.text.SafeText
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kortex.network.server.internal.checkConnections
import kotlinx.serialization.Serializable

/**
 * The IPC listener of the section `server`, for services on the same host, under a name Konnect places in the
 * directory it manages.
 *
 * ```yaml
 * ipc:
 *   name: orders
 * ```
 *
 * Immutable and thread-safe.
 *
 * @property name the name of the address, lower-case letters, digits, dots, dashes and underscores; required.
 * @property scope whether the address lies with the user or the system.
 * @property maxConnections the most connections at once.
 * @property admission the admission of the listener, or `null` for the defaults of its kind.
 * @since 1.0.0
 */
@Serializable
public class ServerIpc(
    public val name: String = "",
    public val scope: IpcScope = IpcScope.User,
    public val maxConnections: Int = IpcListenerBuilder.DEFAULT_MAX_CONNECTIONS,
    public val admission: ServerAdmission? = null,
) : Validatable {
    private val facts: List<Any?> get() = listOf(name, scope, maxConnections, admission)

    /**
     * Requires a name Konnect accepts, a number of connections in range and limits of the admission in order.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        val admitting = admission
        if (admitting != null) within(::admission) { with(admitting.over(Admission.IPC)) { validate() } }
        checkConnections(::maxConnections)
        val isNamed = IpcName.parseOrNull(name) != null
        if (!isNamed) fail(::name, "must be an IPC name such as orders", ViolationCodes.INVALID_IPC_NAME)
    }

    /**
     * Compares the section.
     *
     * @param other the other object.
     * @return `true` if [other] is the same section.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is ServerIpc && facts == other.facts

    /**
     * Hashes the section.
     *
     * @return the hash code.
     * @since 1.0.0
     */
    override fun hashCode(): Int = facts.hashCode()

    /**
     * Shows the section.
     *
     * @return the section as text.
     * @since 1.0.0
     */
    override fun toString(): String =
        "ServerIpc(name=${SafeText.quoted(name)}, scope=$scope, maxConnections=$maxConnections, " +
            "admission=${admission ?: "default"})"
}
