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

import com.davils.kortex.fixture.pki.TestPki
import com.davils.krypt.keystore.Identity
import com.davils.krypt.primitive.Crypto
import com.davils.krypt.x509.Certificates
import org.testcontainers.containers.GenericContainer
import org.testcontainers.containers.wait.strategy.Wait
import org.testcontainers.images.builder.Transferable
import org.testcontainers.utility.DockerImageName

public class RedisServer private constructor(
    private val container: GenericContainer<*>,
    public val pki: TestPki,
    public val ports: List<Int>,
) : AutoCloseable {
    private val first: Int = ports.first()

    public val port: Int get() = mapped(first)

    public fun mapped(inner: Int): Int = container.getMappedPort(inner)

    public fun execute(command: String, at: Int = first): String =
        run("redis-cli $ACCESS -p $at --user $ADMIN --pass $PHRASE --no-auth-warning $command")

    public fun repass(phrase: String) {
        val _ = execute("acl setuser $USER resetpass '>$phrase'")
    }

    public suspend fun identify(identity: Identity) {
        files(server = identity, node = pki.client(NODE), pki = pki).forEach { (path, text) ->
            container.copyFileToContainer(transferable(text), path)
        }
        val _ = execute("config set tls-cert-file $HOME/server.crt tls-key-file $HOME/server.key")
    }

    public fun pause() {
        container.dockerClient.pauseContainerCmd(container.containerId).exec()
    }

    public fun resume() {
        container.dockerClient.unpauseContainerCmd(container.containerId).exec()
    }

    private fun run(script: String): String {
        val result = container.execInContainer("bash", "-c", script)
        check(result.exitCode == 0) { "The script failed: ${result.stderr}" }
        return result.stdout.trim()
    }

    override fun close() {
        container.stop()
    }

    public companion object {
        public const val USER: String = "orders"
        public const val PHRASE: String = "phrase-of-redis"
        public const val SENTINEL_PORT: Int = 26_379
        private const val ADMIN: String = "kortex-admin"
        private const val NODE: String = "redis-node"
        private const val PORT: Int = 6_379
        private const val FIRST_NODE: Int = 7_001
        private const val LAST_NODE: Int = 7_003
        private const val READABLE: Int = 0b110_100_100
        private const val HOME: String = "/run/kortex"
        private const val ACCESS: String = "--tls --insecure -h 127.0.0.1"
        private const val READY: String = "kortex is ready"
        private const val CLI: String = "redis-cli $ACCESS --user $ADMIN --pass $PHRASE --no-auth-warning"
        private const val IMAGE: String =
            "redis:8.10.5-trixie@sha256:94196287a8473df14770b5445be82d24b6ae204cdf0212d09c4339b18b8bf847"
        private val secured: List<String> = listOf(
            "port 0",
            "tls-cert-file $HOME/server.crt",
            "tls-key-file $HOME/server.key",
            "tls-client-cert-file $HOME/node.crt",
            "tls-client-key-file $HOME/node.key",
            "tls-ca-cert-file $HOME/ca.crt",
            "tls-auth-clients optional",
            "tls-protocols TLSv1.3",
            "tls-replication yes",
            "user default off",
            "user $ADMIN on >$PHRASE ~* &* +@all",
            "user $USER on >$PHRASE ~* &* +@all",
        )
        private val data: List<String> = secured +
            listOf(
                "tls-cluster yes",
                "masteruser $ADMIN",
                "masterauth $PHRASE",
                "save ''",
            )
        private val watching: List<String> = secured +
            listOf(
                "tls-port $SENTINEL_PORT",
                "sentinel monitor mymaster 127.0.0.1 $PORT 1",
                "sentinel auth-user mymaster $ADMIN",
                "sentinel auth-pass mymaster $PHRASE",
                "sentinel down-after-milliseconds mymaster 2000",
                "sentinel failover-timeout mymaster 10000",
            )
        private val alone: String = listOf(
            serverOf(port = PORT),
            awaited(command = "$CLI -p $PORT ping", answer = "PONG"),
        ).joinToString("\n")
        private val clustered: String = listOf(
            "for port in $(seq $FIRST_NODE $LAST_NODE); do",
            "redis-server $HOME/redis.conf --tls-port \$port --dir \$(mktemp -d) --cluster-enabled yes --daemonize yes",
            "done",
            awaited(command = "$CLI -p $LAST_NODE ping", answer = "PONG"),
            "$CLI --cluster create \$(seq -f '127.0.0.1:%g' $FIRST_NODE $LAST_NODE) --cluster-yes",
            awaited(command = "$CLI -p $LAST_NODE cluster info", answer = "cluster_state:ok"),
        ).joinToString("\n")
        private val watched: String = listOf(
            serverOf(port = PORT),
            awaited(command = "$CLI -p $PORT ping", answer = "PONG"),
            "${serverOf(port = PORT + 1)} --replicaof 127.0.0.1 $PORT",
            awaited(command = "$CLI -p ${PORT + 1} info replication", answer = "master_link_status:up"),
            "redis-server $HOME/sentinel.conf --sentinel --daemonize yes",
            awaited(command = "$CLI -p $SENTINEL_PORT sentinel replicas mymaster", answer = "${PORT + 1}"),
        ).joinToString("\n")

        public suspend fun start(pki: TestPki): RedisServer = started(pki = pki, script = alone, ports = listOf(PORT))

        public suspend fun cluster(pki: TestPki): RedisServer =
            started(pki = pki, script = clustered, ports = (FIRST_NODE..LAST_NODE).toList())

        public suspend fun sentinel(pki: TestPki): RedisServer =
            started(pki = pki, script = watched, ports = listOf(PORT, PORT + 1, SENTINEL_PORT))

        private suspend fun started(pki: TestPki, script: String, ports: List<Int>): RedisServer {
            val container: GenericContainer<*> = GenericContainer(DockerImageName.parse(IMAGE))
            ports.forEach(container::addExposedPort)
            container.waitingFor(Wait.forLogMessage(".*$READY.*", 1))
            val files = files(server = pki.server(), node = pki.client(NODE), pki = pki)
            val configured = files +
                mapOf(
                    "$HOME/redis.conf" to linesOf(data),
                    "$HOME/sentinel.conf" to linesOf(watching),
                )
            configured.forEach { (path, text) -> container.withCopyToContainer(transferable(text), path) }
            container.withCommand("bash", "-c", "$script\necho $READY\nexec sleep infinity")
            container.start()
            return RedisServer(container = container, pki = pki, ports = ports)
        }

        private fun serverOf(port: Int): String =
            "redis-server $HOME/redis.conf --tls-port $port --dir \$(mktemp -d) --daemonize yes"

        private fun awaited(command: String, answer: String): String =
            "until $command 2>&1 | grep -q $answer; do sleep 0.1; done"

        private fun files(server: Identity, node: Identity, pki: TestPki): Map<String, String> {
            val crypto = Crypto()
            val certificates = Certificates(crypto)
            return mapOf(
                "$HOME/server.crt" to certificates.encodePem(server.certificate),
                "$HOME/server.key" to crypto.keys.encodePem(server.privateKey),
                "$HOME/node.crt" to certificates.encodePem(node.certificate),
                "$HOME/node.key" to crypto.keys.encodePem(node.privateKey),
                "$HOME/ca.crt" to certificates.encodePem(pki.certificate),
            )
        }

        private fun linesOf(lines: List<String>): String = lines.joinToString(separator = "\n", postfix = "\n")

        private fun transferable(text: String): Transferable = Transferable.of(text.encodeToByteArray(), READABLE)
    }
}
