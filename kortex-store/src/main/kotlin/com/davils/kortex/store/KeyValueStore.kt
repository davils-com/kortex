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

package com.davils.kortex.store

import com.davils.kore.core.principal.Principal
import com.davils.kortex.store.internal.Backend
import com.davils.kortex.store.internal.Guarded

/**
 * The store of a service, the instance of the plugin [Store].
 *
 * Thread-safe.
 *
 * @property configuration how the store keeps its keys.
 * @since 1.0.0
 */
public class KeyValueStore internal constructor(
    public val configuration: StoreConfiguration,
    private val local: Backend,
) {
    /**
     * The client of the service itself, which may do everything.
     *
     * @since 1.0.0
     */
    public val client: StoreClient get() = local

    /**
     * Returns a client that may do only what the grants of [principal] permit, for calls on behalf of a peer. A
     * refused call fails with [StoreFailure.PermissionDenied]; a lease that another principal granted reads as
     * [StoreFailure.LeaseNotFound].
     *
     * @param principal the principal, such as the peer of a call.
     * @return the client.
     * @since 1.0.0
     */
    public fun clientFor(principal: Principal): StoreClient = Guarded(
        store = local,
        grants = configuration.access.grantsOf(principal),
        principal = principal.id,
    )

    override fun toString(): String = "KeyValueStore($configuration)"

    internal suspend fun close() {
        local.close()
    }
}
