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

import org.testcontainers.DockerClientFactory
import org.testcontainers.containers.GenericContainer
import org.testcontainers.containers.Network
import org.testcontainers.containers.wait.strategy.Wait
import org.testcontainers.images.builder.Transferable
import org.testcontainers.lifecycle.Startables
import org.testcontainers.utility.DockerImageName
import java.time.Duration

public class EtcdMembers private constructor(
    private val network: Network,
    private val containers: List<GenericContainer<*>>,
    private val restorable: RestorableMember? = null,
) : AutoCloseable {
    public val endpoints: List<String>
        get() = restorable?.endpoints ?: containers.map { container ->
            "https://localhost:${container.getMappedPort(CLIENT_PORT)}"
        }

    public val size: Int get() = containers.size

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

    public fun restore(backup: ByteArray, options: List<String>) {
        val member = checkNotNull(restorable) { "Only a member started to be restored is" }
        member.restore(backup, options)
    }

    override fun close() {
        restorable?.close()
        containers.forEach(GenericContainer<*>::stop)
        network.close()
    }

    public companion object {
        internal const val CLIENT_PORT: Int = 2379
        private const val RESTORABLE: String = "default"
        private const val PEER_PORT: Int = 2380
        private const val CERTS: String = "/etc/etcd"
        private const val READY: String = ".*ready to serve client requests.*"
        private const val IMAGE: String =
            "gcr.io/etcd-development/etcd:v3.6.17@sha256:f84fa13db51b1458a5a51d7eb3fa303c179dd28f5d337935418a5bae4a305e5f"
        private val startup: Duration = Duration.ofMinutes(2)

        public fun start(members: List<EtcdFiles>): EtcdMembers {
            val network = Network.newNetwork()
            val names = List(members.size) { index -> "etcd-$index" }
            val initial = names.joinToString(separator = ",") { name -> "$name=http://$name:$PEER_PORT" }
            val containers = names.zip(members) { name, files ->
                containerOf(
                    name = name,
                    initial = initial,
                    network = network,
                    files = files,
                )
            }
            Startables.deepStart(containers).join()
            return EtcdMembers(network = network, containers = containers)
        }

        public fun startRestorable(files: EtcdFiles): EtcdMembers {
            val network = Network.newNetwork()
            val member = RestorableMember { directory ->
                containerOf(
                    name = RESTORABLE,
                    initial = "$RESTORABLE=http://$RESTORABLE:$PEER_PORT",
                    network = network,
                    files = files,
                    directory = directory,
                )
            }
            member.first.start()
            return EtcdMembers(network = network, containers = listOf(member.first), restorable = member)
        }

        internal fun containerOf(
            name: String,
            initial: String,
            network: Network,
            files: EtcdFiles,
            directory: String = RestorableMember.ORIGINAL,
        ): GenericContainer<*> {
            val container = GenericContainer(DockerImageName.parse(IMAGE))
            container.withNetwork(network)
            container.withNetworkAliases(name)
            container.withExposedPorts(CLIENT_PORT)
            container.waitingFor(Wait.forLogMessage(READY, 1).withStartupTimeout(startup))
            val copied = mapOf(
                "server.crt" to files.certificate,
                "server.key" to files.key,
                "ca.crt" to files.authority,
            )
            copied.forEach { (file, content) ->
                container.withCopyToContainer(Transferable.of(content), "$CERTS/$file")
            }
            container.withCommand(
                listOf(
                    "/usr/local/bin/etcd",
                    "--name=$name",
                    "--data-dir=$directory",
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
