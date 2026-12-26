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

package com.davils.kortex.example.fixture

import com.davils.katalog.files.DiskDirectory
import com.davils.katalog.files.write
import com.davils.kortex.example.AI
import com.davils.kortex.example.AUTH
import com.davils.kortex.example.PAYMENT
import com.davils.kortex.fixture.pki.TestPki

private const val SHIPPED: String = "deploy/config"
private const val LOGGING: String = "logging: { level: Error }"
private const val DOCUMENT: String = "application.yaml"

internal class Layout(private val root: DiskDirectory) {
    private val materials: DiskDirectory = root.directory(MATERIAL)
    private val migrations: DiskDirectory = root.directory("migrations")
    private val ports: Iterator<Int> = freePorts(PORTS).iterator()
    val controlPlanes: List<Int> = List(REPLICAS) { ports.next() }
    val bootstraps: List<Int> = List(REPLICAS) { ports.next() }
    private val agents: Map<String, Int> =
        listOf("ai-1", "ai-2", "ai-3", "ai-4", "payment-1", "payment-2", "payment-3", "auth-1", "auth-2")
            .associateWith { ports.next() }
    val stored: List<String> = agents.keys.filter { name -> !name.startsWith(AI) }
    private val pages: Map<String, Int> = stored.associateWith { ports.next() }

    private val controlPlaneHosts: List<String> get() = controlPlanes.map(::addressOf)

    val instances: Set<String> get() = agents.keys

    fun portOf(instance: String): Int = agents.getValue(instance)

    suspend fun operator(endpoints: List<String> = emptyList()) {
        val etcd = etcdOf(endpoints).takeIf { endpoints.isNotEmpty() }
        operator(directory = OPERATOR, etcd = etcd, payments = hostsOf(PAYMENT))
        operator(directory = "$OPERATOR-$SECOND", etcd = null, payments = hostsOf(PAYMENT), login = SECOND)
        agents.filterKeys { name -> name.startsWith(PAYMENT) }.forEach { (name, port) ->
            operator(directory = "$OPERATOR-$name", etcd = null, payments = listOf(addressOf(port)))
        }
    }

    suspend fun nodes(endpoints: List<String>) {
        controlPlanes.zip(bootstraps).forEachIndexed { index, (mesh, bootstrap) ->
            document(
                directory = "control-plane-${index + 1}",
                lines = listOf(
                    LOGGING,
                    "server: { mesh: ${listenerOf(mesh)}, bootstrap: ${listenerOf(bootstrap)} }",
                    etcdOf(endpoints),
                    "authority: { leadership: 2s }",
                    "control-plane: { leadership: 2s }",
                ),
            )
        }
        agents.forEach { (name, port) ->
            val listeners = listOfNotNull("mesh" to port, pages[name]?.let { page -> "http" to page })
            val listening = listeners.joinToString { (listener, taken) -> "$listener: ${listenerOf(taken)}" }
            document(
                directory = name,
                lines = listOf(
                    LOGGING,
                    "server: { $listening }",
                    "enrollment: { hosts: ${quoted(bootstraps.map(::addressOf))} }",
                    "clients: { targets: { control-plane: { hosts: ${quoted(controlPlaneHosts)} } } }",
                    "agent: { host: $LOOPBACK, heartbeat: 500ms, instanceTtl: 4s }",
                ),
            )
        }
    }

    suspend fun ledger(script: String) {
        migrations.file(LEDGER).write(script) { createParents() }
    }

    suspend fun payments(stores: StoreServers, isPaused: Boolean = false) {
        val job = "{ cron: '* * * * * *', paused: $isPaused }"
        agents.filterKeys { name -> name.startsWith(PAYMENT) }.keys.forEach { name ->
            document(
                directory = "$name-stores",
                lines = listOf(
                    "filesystem: { mounts: { migrations: { directory: '${migrations.path}' } } }",
                    "postgres: { endpoint: { host: ${TestPki.HOST}, port: ${stores.postgres.port} } }",
                    "redis: { addresses: ['${TestPki.HOST}:${stores.redis.port}'] }",
                    "config: { interval: 1s }",
                    "jobs: { ttl: 3s, jobs: { payment.closing: $job } }",
                ),
            )
        }
    }

    suspend fun accounts(stores: StoreServers) {
        agents.keys.filter { name -> name.startsWith(AUTH) }.forEach { name ->
            val endpoint = "{ host: ${TestPki.HOST}, port: ${stores.postgres.port} }"
            document(directory = "$name-stores", lines = listOf("postgres: { endpoint: $endpoint }"))
        }
    }

    fun options(shipped: List<String>, own: List<String>, material: String): List<String> {
        val documents = shipped.map { name -> "$SHIPPED/$name" } + own.map { name -> "${root.directory(name).path}" }
        return documents.flatMap { document -> listOf("--config", document) } + secured(material)
    }

    private fun secured(material: String): List<String> = listOf(
        "--secrets",
        "${materials.directory(material).path}",
        "--profile",
        "production",
    )

    private fun hostsOf(service: String): List<String> =
        agents.filterKeys { name -> name.startsWith(service) && name != SURPLUS }.map { (_, port) -> addressOf(port) }

    private suspend fun operator(directory: String, etcd: String?, payments: List<String>, login: String = FIRST) {
        val targets = listOf(
            "control-plane: { hosts: ${quoted(controlPlaneHosts)} }",
            "ai: { hosts: ${quoted(hostsOf(AI))} }",
            "payment: { hosts: ${quoted(payments)} }",
        )
        val places = "material: '${materials.path}', data: '${root.directory("data").path}'"
        val lines = listOf(
            "operator: { $places }",
            "clients: { targets: { ${targets.joinToString()} } }",
            peopleOf(login),
        )
        document(directory, lines + listOfNotNull(etcd))
    }

    private fun peopleOf(auth: String): String {
        val login = "https://localhost:${pages.getValue(auth)}"
        return "people: { login: '$login', payment: 'https://localhost:${pages.getValue("payment-1")}' }"
    }

    private suspend fun document(directory: String, lines: List<String>) {
        val text = lines.joinToString(separator = "\n", postfix = "\n")
        val document = root.directory(directory).file(DOCUMENT)
        document.write(text) { createParents() }
    }

    private fun etcdOf(endpoints: List<String>): String = "etcd: { endpoints: ${quoted(endpoints)} }"

    private fun listenerOf(port: Int): String = "{ host: $LOOPBACK, port: $port }"

    private fun addressOf(port: Int): String = "$LOOPBACK:$port"

    private fun quoted(values: List<String>): String = values.joinToString(prefix = "[", postfix = "]") { "'$it'" }

    companion object {
        const val OPERATOR: String = "operator"
        const val MATERIAL: String = "material"
        const val SURPLUS: String = "ai-4"
        const val FIRST: String = "auth-1"
        const val SECOND: String = "auth-2"
        const val REPLICAS: Int = 3
        const val LEDGER: String = "V1__create_the_ledger.sql"
        private const val PORTS: Int = 20
    }
}
