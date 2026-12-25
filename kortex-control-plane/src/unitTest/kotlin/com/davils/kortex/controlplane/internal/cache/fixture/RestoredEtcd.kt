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

package com.davils.kortex.controlplane.internal.cache.fixture

import com.davils.kvant.core.EtcdClient
import com.davils.kvant.core.kv.KeyValueStore
import com.davils.kvant.core.watch.Watcher

internal class RestoredEtcd(private val before: EtcdClient, private val after: EtcdClient) : EtcdClient by before {
    @Volatile
    var isRestored: Boolean = false

    private val current: EtcdClient get() = after.takeIf { isRestored } ?: before

    override val kv: KeyValueStore get() = current.kv

    override val watcher: Watcher get() = current.watcher
}
