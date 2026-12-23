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
import kotlinx.io.bytestring.encodeToByteString
import org.testcontainers.DockerClientFactory
import org.testcontainers.containers.GenericContainer
import org.testcontainers.containers.Network
import org.testcontainers.containers.wait.strategy.Wait
import org.testcontainers.images.builder.Transferable
import org.testcontainers.lifecycle.Startables
import org.testcontainers.utility.DockerImageName
import java.time.Duration

public class EtcdServer private constructor(
    private val network: Network,
    private val containers: List<GenericContainer<*>>,
    private val pki: TestPki,
) : AutoCloseable {
    public val endpoints: List<String>
        get() = containers.map { container -> "https://localhost:${container.getMappedPort(CLIENT_PORT)}" }

    public val size: Int get() = containers.size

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
        val command = docker().pauseContainerCmd(containers[member].containerId)
        command.exec()
    }

    public fun kill(member: Int) {
        val command = docker().killContainerCmd(containers[member].containerId)
        command.exec()
    }

    public fun unpause(member: Int) {
        val command = docker().unpauseContainerCmd(containers[member].containerId)
        command.exec()
    }

    override fun close() {
        containers.forEach(GenericContainer<*>::stop)
        network.close()
    }

    private suspend fun secure() {
        coroutineScope {
            val root = tls(ROOT)
            val reached = endpoints
            val client = etcdClient(this) {
                discovery { static(reached.map(Endpoint::parse)) }
                tls(root)
                certificate()
            }
            client.use { opened -> rolesOf(opened) }
        }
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
        private const val CLIENT_PORT: Int = 2379
        private const val PEER_PORT: Int = 2380
        private const val CERTS: String = "/etc/etcd"
        private const val READY: String = ".*ready to serve client requests.*"
        private const val IMAGE: String =
            "gcr.io/etcd-development/etcd:v3.6.17@sha256:f84fa13db51b1458a5a51d7eb3fa303c179dd28f5d337935418a5bae4a305e5f"
        private val startup: Duration = Duration.ofMinutes(2)

        public suspend fun start(members: Int = 3): EtcdServer {
            val pki = testPki()
            val identity = pki.server("localhost", "127.0.0.1")
            val certificates = Certificates(pki.crypto)
            val files = mapOf(
                "server.crt" to certificates.encodePem(identity.certificate),
                "server.key" to pki.crypto.keys.encodePem(identity.privateKey),
                "ca.crt" to certificates.encodePem(identity.chain.last()),
            )
            val network = Network.newNetwork()
            val names = List(members) { index -> "etcd-$index" }
            val initial = names.joinToString(separator = ",") { name -> "$name=http://$name:$PEER_PORT" }
            val containers = names.map { name ->
                containerOf(
                    name = name,
                    initial = initial,
                    network = network,
                    files = files,
                )
            }
            Startables.deepStart(containers).join()
            val server = EtcdServer(network = network, containers = containers, pki = pki)
            server.secure()
            return server
        }

        private fun containerOf(
            name: String,
            initial: String,
            network: Network,
            files: Map<String, String>,
        ): GenericContainer<*> {
            val container = GenericContainer(DockerImageName.parse(IMAGE))
            container.withNetwork(network)
            container.withNetworkAliases(name)
            container.withExposedPorts(CLIENT_PORT)
            container.waitingFor(Wait.forLogMessage(READY, 1).withStartupTimeout(startup))
            files.forEach { (file, content) -> container.withCopyToContainer(Transferable.of(content), "$CERTS/$file") }
            container.withCommand(
                listOf(
                    "/usr/local/bin/etcd",
                    "--name=$name",
                    "--data-dir=/var/lib/etcd",
                    "--listen-client-urls=https://0.0.0.0:$CLIENT_PORT",
                    "--advertise-client-urls=https://localhost:$CLIENT_PORT",
                    "--listen-peer-urls=http://0.0.0.0:$PEER_PORT",
                    "--initial-advertise-peer-urls=http://$name:$PEER_PORT",
                    "--initial-cluster=$initial",
                    "--initial-cluster-state=new",
                    "--cert-file=$CERTS/server.crt",
                    "--key-file=$CERTS/server.key",
                    "--trusted-ca-file=$CERTS/ca.crt",
                    "--client-cert-auth",
                ).joinToString(separator = " "),
            )
            return container
        }

        private fun docker() = DockerClientFactory.instance().client()
    }
}
