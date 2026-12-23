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

package com.davils.kortex.fixture.etcd

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.controlplane.etcd.EtcdBuilder
import com.davils.kortex.controlplane.etcd.EtcdConnector
import com.davils.kortex.fixture.pki.TestPki
import com.davils.krypt.tls.TlsContext
import com.davils.krypt.tls.TlsRole
import com.davils.kvant.testing.Faults
import com.davils.kvant.testing.TestEtcd
import com.davils.kvant.testing.TestMember

public class MemoryEtcd internal constructor(
    public val etcd: TestEtcd,
    public val tls: TlsContext,
) : AutoCloseable {
    public val faults: Faults get() = etcd.faults

    public val members: List<TestMember> get() = etcd.members

    public val revision: Long get() = etcd.revision

    public val connector: EtcdConnector = EtcdConnector { scope, _, configure ->
        etcd.client(scope = scope, configure = configure)
    }

    public fun configure(builder: EtcdBuilder) {
        builder.tls = tls
        builder.connector = connector
        builder.client { }
    }

    override fun close() {
        etcd.close()
    }

    public companion object {
        public const val CLIENT: String = "etcd-client"
        private const val H2: String = "h2"

        public suspend fun clientContext(pki: TestPki): TlsContext {
            val identity = pki.server(CLIENT)
            return pki.context(role = TlsRole.Client, identity = identity) {
                applicationProtocols = listOf(H2)
            }
        }
    }
}
