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
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope

/**
 * The IPC listener of a service, as [IpcListenerBuilder] describes it.
 *
 * Immutable and thread-safe.
 *
 * @property access the users that may connect.
 * @property maxConnections the most connections it holds at once.
 * @property admission the admission of the listener.
 * @since 1.0.0
 */
public class IpcListener internal constructor(
    private val address: IpcAddress?,
    public val access: IpcAccess,
    public val maxConnections: Int,
    public val admission: Admission,
) : Validatable {
    /**
     * The address it listens on.
     *
     * @since 1.0.0
     */
    public val listenAddress: IpcAddress
        get() = checkNotNull(address) { "Only a valid listener is handed out" }

    override fun ValidationScope.validate() {
        if (address == null) fail(::address, "is required", ViolationCodes.MISSING_ADDRESS)
        if (maxConnections in 1..IpcListenerBuilder.MAX_CONNECTIONS) return
        fail(::maxConnections, CONNECTIONS_MESSAGE, ViolationCodes.INVALID_ADDRESS)
    }

    override fun toString(): String {
        val shown: Any = address ?: MISSING
        return "IpcListener($shown)"
    }

    private companion object {
        private const val MISSING: String = "missing"
        private const val CONNECTIONS_MESSAGE: String =
            "must be between 1 and ${IpcListenerBuilder.MAX_CONNECTIONS}"
    }
}
