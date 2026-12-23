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

package com.davils.kortex.network.server

import com.davils.konnect.ipc.core.address.IpcAddress
import com.davils.kore.core.annotation.DavilsInternal
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi

/**
 * The listeners of a running service, the instance of [Server].
 *
 * Thread-safe. The values are known once every addon of the service started and the listeners are bound.
 *
 * @since 1.0.0
 */
@OptIn(ExperimentalAtomicApi::class)
public class Listeners @DavilsInternal constructor() {
    private val boundPort: AtomicReference<Int?> = AtomicReference(null)
    private val boundAddress: AtomicReference<IpcAddress?> = AtomicReference(null)
    private val boundMeshPort: AtomicReference<Int?> = AtomicReference(null)
    private val boundBootstrapPort: AtomicReference<Int?> = AtomicReference(null)

    /**
     * The port the public listener is bound to, such as the one the system chose for port 0.
     *
     * @since 1.0.0
     */
    public val httpPort: Int? get() = boundPort.load()

    /**
     * The port the mesh listener is bound to.
     *
     * @since 1.0.0
     */
    public val meshPort: Int? get() = boundMeshPort.load()

    /**
     * The port the bootstrap listener is bound to.
     *
     * @since 1.0.0
     */
    public val bootstrapPort: Int? get() = boundBootstrapPort.load()

    /**
     * The address the IPC listener is bound to.
     *
     * @since 1.0.0
     */
    public val ipcAddress: IpcAddress? get() = boundAddress.load()

    internal fun bindHttp(port: Int) {
        boundPort.store(port)
    }

    internal fun bindMesh(port: Int) {
        boundMeshPort.store(port)
    }

    internal fun bindBootstrap(port: Int) {
        boundBootstrapPort.store(port)
    }

    internal fun bindIpc(address: IpcAddress) {
        boundAddress.store(address)
    }

    override fun toString(): String {
        val port: Any = httpPort ?: NONE
        val address: Any = ipcAddress ?: NONE
        return "Listeners(http=$port, ipc=$address)"
    }

    private companion object {
        private const val NONE: String = "none"
    }
}
