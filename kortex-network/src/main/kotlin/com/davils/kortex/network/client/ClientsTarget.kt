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

package com.davils.kortex.network.client

import com.davils.konnect.ipc.core.address.IpcName
import com.davils.konnect.ipc.core.address.IpcScope
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kore.core.text.SafeText
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kortex.network.client.internal.isServiceName
import com.davils.kortex.network.internal.HostAddress
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

private const val MESH_PORT: Int = 9443
private const val MAX_PORT: Int = 65_535
private const val MAX_HOSTS: Int = 64

/**
 * A service of the section `clients` and where its instances are reached when no discovery finds them: an address
 * on the mesh, an IPC name on the same host, or both.
 *
 * ```yaml
 * targets:
 *   payments:
 *     hosts: [payments-0.prod.example, payments-1.prod.example]
 *     ipc: payments
 * ```
 *
 * A target whose endpoints belong to a service of another name, such as an authority within the control plane, names
 * that service as its `identity`; every other endpoint is refused.
 *
 * Immutable and thread-safe.
 *
 * @param hostNames the hosts of the instances of the service on the mesh, at most 64, written as `hosts`; one that
 *   listens on a port of its own names it, such as `10.0.0.7:19443` or `[fd00::7]:19443`.
 * @property port the port of every host that names none, 9443 by default.
 * @property ipc the IPC name of the service on the same host, or `null` for none.
 * @property ipcScope whether the IPC name lies with the user or the system.
 * @property resilience how the calls to the service are retried and throttled, or `null` for that of the clients.
 * @property locality how the calls to the service prefer near endpoints, or `null` for that of the clients.
 * @property identity the name the instances identify themselves with, or `null` for the name of the target.
 * @since 1.0.0
 */
@Serializable
public class ClientsTarget(
    @SerialName("hosts")
    private val hostNames: List<String> = emptyList(),
    public val port: Int = MESH_PORT,
    public val ipc: String? = null,
    public val ipcScope: IpcScope = IpcScope.User,
    public val resilience: ClientsResilience? = null,
    public val locality: ClientsLocality? = null,
    public val identity: String? = null,
) : Validatable {
    /**
     * The hosts of the instances of the service on the mesh.
     *
     * @since 1.0.0
     */
    @Transient
    public val hosts: List<String> = hostNames.immutableList()

    private val facts: List<Any?> get() = listOf(hostNames, port, ipc, ipcScope, resilience, locality, identity)

    /**
     * Requires at most 64 hosts that name something, a port and an IPC name Konnect accepts.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        val isAddressed = hosts.size <= MAX_HOSTS && hosts.all { text -> HostAddress.parseOrNull(text) != null }
        if (!isAddressed) fail(::hosts, "must name at most $MAX_HOSTS hosts", ViolationCodes.INVALID_ADDRESS)
        if (port !in 1..MAX_PORT) fail(::port, "must be a port from 1 to $MAX_PORT", ViolationCodes.INVALID_PORT)
        val isNamed = ipc?.let(IpcName::parseOrNull) != null || ipc == null
        if (!isNamed) fail(::ipc, "must be an IPC name such as payments", ViolationCodes.INVALID_IPC_NAME)
        val isIdentified = identity?.let(::isServiceName) != false
        if (!isIdentified) fail(::identity, "must be the name of a service", ViolationCodes.INVALID_SERVICE)
        val retrying = resilience
        if (retrying != null) within(::resilience) { with(retrying) { validate() } }
        val placing = locality
        if (placing != null) within(::locality) { with(placing) { validate() } }
    }

    /**
     * Compares the section.
     *
     * @param other the other object.
     * @return `true` if [other] is the same section.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is ClientsTarget && facts == other.facts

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
    override fun toString(): String {
        val shownHosts = hosts.joinToString(prefix = "[", postfix = "]") { name -> SafeText.quoted(name) }
        val shownIpc = listOfNotNull(ipc).joinToString { name -> SafeText.quoted(name) }
        val shownIdentity = listOfNotNull(identity).joinToString { name -> SafeText.quoted(name) }
        return "ClientsTarget(hosts=$shownHosts, port=$port, ipc=${shownIpc.ifEmpty { "none" }}, " +
            "ipcScope=$ipcScope, resilience=${resilience ?: "default"}, locality=${locality ?: "default"}, " +
            "identity=${shownIdentity.ifEmpty { "own" }})"
    }
}
