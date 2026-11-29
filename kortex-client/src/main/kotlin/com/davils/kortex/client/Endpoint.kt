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

package com.davils.kortex.client

import com.davils.konnect.core.port.Port
import com.davils.konnect.ipc.core.address.IpcAddress

/**
 * Where an instance of a service is reached: on the mesh with mutual TLS, or on the same host over IPC.
 *
 * @since 1.0.0
 */
public sealed interface Endpoint {
    /**
     * An instance on the mesh.
     *
     * @property host the host name or IP address of the instance.
     * @property port the port of its mesh listener.
     * @throws IllegalArgumentException when [host] is blank or [port] is 0.
     * @since 1.0.0
     */
    public class Mesh(public val host: String, public val port: Port) : Endpoint {
        init {
            require(host.isNotBlank()) { "An endpoint on the mesh names its host" }
            require(port != Port.MIN) { "An endpoint on the mesh names its port" }
        }

        override fun equals(other: Any?): Boolean = other is Mesh && other.host == host && other.port == port

        override fun hashCode(): Int = listOf(host, port).hashCode()

        override fun toString(): String = "Mesh($host:${port.value})"
    }

    /**
     * An instance on the same host.
     *
     * @property address the address of its IPC listener.
     * @since 1.0.0
     */
    public class Ipc(public val address: IpcAddress) : Endpoint {
        override fun equals(other: Any?): Boolean = other is Ipc && other.address.toString() == address.toString()

        override fun hashCode(): Int = address.toString().hashCode()

        override fun toString(): String = "Ipc($address)"
    }
}
