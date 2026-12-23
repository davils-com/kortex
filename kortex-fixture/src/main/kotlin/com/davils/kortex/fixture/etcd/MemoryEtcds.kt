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

package com.davils.kortex.fixture.etcd

import com.davils.kortex.controlplane.etcd.EtcdBuilder
import com.davils.kortex.fixture.pki.TestPki
import com.davils.kvant.testing.testEtcd
import kotlinx.coroutines.coroutineScope
import kotlin.time.TimeSource

public suspend fun memoryEtcd(
    members: Int = 1,
    timeSource: TimeSource = TimeSource.Monotonic,
    pki: TestPki? = null,
): MemoryEtcd {
    val authority = pki ?: TestPki.create()
    val tls = MemoryEtcd.clientContext(authority)
    val etcd = testEtcd {
        this.members = members
        this.timeSource = timeSource
    }
    return MemoryEtcd(etcd = etcd, tls = tls)
}

public suspend fun <R> withMemoryEtcd(
    members: Int = 1,
    timeSource: TimeSource = TimeSource.Monotonic,
    block: suspend (MemoryEtcd) -> R,
): R = memoryEtcd(members = members, timeSource = timeSource).use { etcd -> block(etcd) }

public fun EtcdBuilder.memory(etcd: MemoryEtcd) {
    etcd.configure(this)
}

public suspend fun <R> MemoryEtcd.withClient(block: suspend (BrokenEtcd) -> R): R = coroutineScope {
    val opened = etcd.client(this) { resilience { retry { maxAttempts = 1 } } }
    opened.use { client -> block(BrokenEtcd(client)) }
}
