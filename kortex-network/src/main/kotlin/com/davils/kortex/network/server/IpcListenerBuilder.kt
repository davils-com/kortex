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

import com.davils.konnect.ipc.core.access.IpcAccess
import com.davils.konnect.ipc.core.address.IpcAddress
import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder

/**
 * Describes the IPC listener of a service: the local address of Konnect it listens on and the users of the
 * operating system it lets in. Every call it serves carries the user and the process of its caller.
 *
 * Not thread-safe: a builder is filled by one caller and sealed by its evaluation, after which every setter throws.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class IpcListenerBuilder internal constructor() : ValidatingBuilder<IpcListener>() {
    override val subject: String get() = "ipc"

    /**
     * The address to listen on, such as `IpcAddress.Named(IpcName("orders"))`; required. A named address is placed by
     * Konnect in the directory it manages for the user or the system.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var address: IpcAddress? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The users that may connect; only the user of this process by default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var access: IpcAccess = IpcAccess.CURRENT_USER
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The most connections the listener holds at once, between 1 and [MAX_CONNECTIONS]; [DEFAULT_MAX_CONNECTIONS] by
     * default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var maxConnections: Int = DEFAULT_MAX_CONNECTIONS
        set(value) {
            checkOpen()
            field = value
        }

    private var admission: Admission? = null

    /**
     * Configures the admission of the listener.
     *
     * @param block the configuration, starting at the defaults of a IPC listener.
     * @since 1.0.0
     */
    public fun admission(block: AdmissionBuilder.() -> Unit) {
        admission = nested(AdmissionBuilder(Admission.IPC), ::admission, block)
    }

    override fun assemble(): IpcListener = IpcListener(
        address = address,
        access = access,
        maxConnections = maxConnections,
        admission = admission ?: Admission.IPC,
    )

    /**
     * The defaults and limits of the IPC listener.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The most connections unless another number is set.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_MAX_CONNECTIONS: Int = 64

        /**
         * The most connections a listener may hold.
         *
         * @since 1.0.0
         */
        public const val MAX_CONNECTIONS: Int = 4_096
    }
}
