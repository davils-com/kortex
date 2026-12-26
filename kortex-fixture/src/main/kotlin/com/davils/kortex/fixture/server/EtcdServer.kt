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

package com.davils.kortex.fixture.server

import com.davils.kortex.controlplane.etcd.EtcdBuilder
import com.davils.krypt.tls.TlsContext
import com.davils.krypt.tls.TlsRole
import com.davils.krypt.tls.tls
import com.davils.krypt.tls.trust.RevocationMode
import com.davils.krypt.x509.Certificates
import com.davils.kvant.core.EtcdClient
import com.davils.kvant.core.auth.PermissionType
import com.davils.kvant.core.config.ClientConfigurationBuilder
import com.davils.kvant.core.endpoint.Endpoint
import com.davils.kvant.core.etcdClient
import com.davils.kvant.testing.TestPki
import com.davils.kvant.testing.testPki
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.toList
import kotlinx.io.Buffer
import kotlinx.io.bytestring.encodeToByteString
import kotlinx.io.readByteArray
import kotlinx.io.write

public class EtcdServer private constructor(
    private val members: EtcdMembers,
    private val pki: TestPki,
) : AutoCloseable {
    public val endpoints: List<String> get() = members.endpoints

    public val size: Int get() = members.size

    public suspend fun tls(user: String = USER): TlsContext {
        val identity = pki.client(user)
        val configuration = tls(TlsRole.Client, pki.crypto) {
            trust {
                anchors = listOf(pki.anchor)
                revocation = RevocationMode.Off
            }
            identities = listOf(identity)
            applicationProtocols = listOf(H2)
        }
        return TlsContext(configuration)
    }

    public fun configure(
        builder: EtcdBuilder,
        context: TlsContext,
        configure: ClientConfigurationBuilder.() -> Unit = {},
    ) {
        val reached = endpoints
        builder.tls = context
        builder.client {
            discovery { static(reached.map(Endpoint::parse)) }
            configure()
        }
    }

    public fun pause(member: Int) {
        members.pause(member)
    }

    public fun kill(member: Int) {
        members.kill(member)
    }

    public fun unpause(member: Int) {
        members.unpause(member)
    }

    public suspend fun backup(): ByteArray = withRoot { client ->
        val chunks = client.maintenance.snapshot().toList()
        Buffer().use { buffer ->
            chunks.forEach { chunk -> buffer.write(chunk) }
            buffer.readByteArray()
        }
    }

    public fun restore(backup: ByteArray, options: List<String> = emptyList()) {
        members.restore(backup, options)
    }

    override fun close() {
        members.close()
    }

    private suspend fun secure() {
        withRoot { client -> rolesOf(client) }
    }

    private suspend fun <R> withRoot(block: suspend (EtcdClient) -> R): R = coroutineScope {
        val root = tls(ROOT)
        val reached = endpoints
        val client = etcdClient(this) {
            discovery { static(reached.map(Endpoint::parse)) }
            tls(root)
            certificate()
        }
        client.use { opened -> block(opened) }
    }

    private suspend fun rolesOf(client: EtcdClient) {
        val auth = client.auth
        auth.roles.add(ROOT)
        auth.users.add(ROOT, null)
        auth.users.grantRole(ROOT, ROOT)
        auth.roles.add(USER)
        auth.roles.grantPermission(USER, PermissionType.READWRITE, PREFIX.encodeToByteString()) { prefix() }
        auth.users.add(USER, null)
        auth.users.grantRole(USER, USER)
        auth.enable()
    }

    public companion object {
        public const val USER: String = "kortex"
        public const val PREFIX: String = "/kortex/"
        private const val ROOT: String = "root"
        private const val H2: String = "h2"

        public suspend fun start(members: Int = 3): EtcdServer =
            secured { files -> EtcdMembers.start(List(members) { files }) }

        public suspend fun startRestorable(): EtcdServer = secured(EtcdMembers::startRestorable)

        private suspend fun secured(start: (EtcdFiles) -> EtcdMembers): EtcdServer {
            val pki = testPki()
            val identity = pki.server("localhost", "127.0.0.1")
            val certificates = Certificates(pki.crypto)
            val files = EtcdFiles(
                certificate = certificates.encodePem(identity.certificate),
                key = pki.crypto.keys.encodePem(identity.privateKey),
                authority = certificates.encodePem(identity.chain.last()),
            )
            val server = EtcdServer(members = start(files), pki = pki)
            server.secure()
            return server
        }
    }
}
