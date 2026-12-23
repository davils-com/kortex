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

package com.davils.kortex.controlplane.etcd

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kvant.core.EtcdClient
import com.davils.kvant.core.config.ClientConfigurationBuilder
import com.davils.kvant.core.etcdClient
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope

/**
 * Opens the client of [Etcd]: [etcdClient] of kvant unless the test harness of Kortex hands in the etcd in memory.
 *
 * @since 1.0.0
 */
@DavilsInternal
public fun interface EtcdConnector {
    /**
     * Opens a client in [scope] that resolves and handshakes on [blocking] and is described by [configure].
     *
     * @param scope the scope of the background work of the client.
     * @param blocking the dispatcher of the work that may block.
     * @param configure the description of the client.
     * @return the client, not yet connected.
     * @throws com.davils.kore.core.validation.ValidationException when the description is invalid.
     * @since 1.0.0
     */
    public fun connect(
        scope: CoroutineScope,
        blocking: CoroutineDispatcher,
        configure: ClientConfigurationBuilder.() -> Unit,
    ): EtcdClient

    /**
     * The connector of production.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * Opens the client through [etcdClient] over the network.
         *
         * @since 1.0.0
         */
        public val Network: EtcdConnector = EtcdConnector { scope, blocking, configure ->
            etcdClient(scope = scope, blocking = blocking, configure = configure)
        }
    }
}
