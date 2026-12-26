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

import com.davils.katalog.files.Disk
import com.davils.katalog.files.DiskDirectory
import com.davils.katalog.files.readText
import com.davils.katalog.files.withTempDirectory
import com.davils.kortex.example.AI
import com.davils.kortex.example.AUTH
import com.davils.kortex.example.CONTROL_PLANE
import com.davils.kortex.example.OPERATOR
import com.davils.kortex.example.PAYMENT
import com.davils.kortex.example.RoleExit
import com.davils.kortex.example.fixture.Node.Companion.startNode
import com.davils.kortex.example.operator.Mesh
import com.davils.kortex.example.operator.issue
import com.davils.kortex.example.operator.onMesh
import com.davils.kortex.example.run
import com.davils.kortex.fixture.server.EtcdFiles
import com.davils.kortex.fixture.server.EtcdMembers
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val UNAVAILABLE: String = "ServiceUnavailable"
private val patience: Duration = 60.seconds
private val pause: Duration = 500.milliseconds

internal class Example private constructor(
    private val layout: Layout,
    val etcd: EtcdMembers,
    val stores: StoreServers,
    private val scope: CoroutineScope,
    private val dispatcher: CoroutineDispatcher,
) {
    private val nodes: MutableMap<String, Node> = mutableMapOf()

    fun nodeOf(name: String): Node = nodes.getValue(name)

    fun start(name: String): Node {
        val role = name.substringBeforeLast('-')
        val shipped = CONTROL_PLANE.takeIf { found -> found == role } ?: "agent"
        val arguments = listOf(role) + optionsOf(shipped = shipped, name = name)
        val node = scope.startNode(arguments, dispatcher)
        nodes[name] = node
        return node
    }

    fun addressOf(instance: String): String = "$LOOPBACK:${layout.portOf(instance)}"

    suspend fun pauseClosing(isPaused: Boolean): Unit = layout.payments(stores = stores, isPaused = isPaused)

    suspend fun operator(vararg words: String): RoleExit = operated(directory = OPERATOR, words = words.toList())

    suspend fun operatorTo(instance: String, vararg words: String): RoleExit =
        operated(directory = "$OPERATOR-$instance", words = words.toList())

    suspend fun answered(call: suspend () -> RoleExit): RoleExit {
        var exit = call()
        eventually("an answer") {
            val isRefused = UNAVAILABLE in exit.errors
            if (isRefused) exit = call()
            !isRefused
        }
        return exit
    }

    suspend fun startUnwatched(name: String): RoleExit =
        run(arguments = listOf(AI) + optionsOf(shipped = "agent", name = name)) { }

    suspend fun asService(service: String, work: suspend (Mesh) -> Unit): RoleExit =
        onMesh(options = operatorOptions(OPERATOR), service = service, work = work)

    suspend fun handOutTokens() {
        eventually("tokens") {
            val exit = onMesh(operatorOptions(OPERATOR)) { mesh -> issue(mesh) }
            exit.code == 0
        }
    }

    suspend fun eventually(what: String, every: Duration = pause, condition: suspend () -> Boolean) {
        try {
            withTimeout(patience) { while (!condition()) delay(every) }
        } catch (failure: TimeoutCancellationException) {
            throw AssertionError("not in time: $what\n${report()}", failure)
        }
    }

    suspend fun eventuallyIs(service: String, condition: String, ready: Int, stale: Int? = null) {
        val ending = stale?.let { count -> " stale=$count" }.orEmpty()
        eventually("$service $condition ready=$ready") {
            val listed = operator("fleets")
            val lines = listed.output.lines()
            lines.any { line ->
                val isWanted = line.startsWith("$service $condition ") && " ready=$ready " in line
                isWanted && line.endsWith(ending)
            }
        }
    }

    private suspend fun report(): String {
        val fleets = operator("fleets")
        val logs = nodes.map { (name, node) -> "$name: ${node.output}" }
        return (listOf(fleets.output, fleets.errors) + logs).joinToString(separator = "\n")
    }

    private suspend fun operated(directory: String, words: List<String>): RoleExit =
        run(arguments = listOf(OPERATOR) + words + operatorOptions(directory)) { }

    private fun operatorOptions(directory: String): List<String> =
        layout.options(shipped = listOf(OPERATOR), own = listOf(directory), material = OPERATOR)

    private fun optionsOf(shipped: String, name: String): List<String> {
        val material = CONTROL_PLANE.takeIf { found -> found == shipped } ?: name
        val service = name.substringBeforeLast('-')
        val isStoring = service in stored
        val documents = listOf(shipped) + listOf(service).filter { isStoring }
        val own = listOf(name) + listOf("$name-stores").filter { isStoring }
        return layout.options(shipped = documents, own = own, material = material)
    }

    private suspend fun used(block: suspend (Example) -> Unit) {
        try {
            started()
            block(this)
        } finally {
            withContext(NonCancellable) { nodes.values.forEach { node -> node.kill() } }
        }
    }

    private suspend fun started() {
        eventually("guard") { isDone("guard") }
        controlPlanes.forEach { name -> start(name) }
        eventually("apply") { isDone("apply") }
        handOutTokens()
        val wanted = layout.instances.filter { name -> name != Layout.SURPLUS }
        wanted.forEach { name -> start(name) }
    }

    private suspend fun isDone(command: String): Boolean {
        val exit = operator(command)
        return exit.code == 0
    }

    companion object {
        private val stored: Set<String> = setOf(PAYMENT, AUTH)

        val controlPlanes: List<String> = List(Layout.REPLICAS) { index -> "$CONTROL_PLANE-${index + 1}" }

        suspend fun withExample(dispatcher: CoroutineDispatcher = Dispatchers.IO, block: suspend (Example) -> Unit) {
            Disk(dispatcher).withTempDirectory("kortex-example") { root ->
                val layout = Layout(root)
                layout.operator()
                val options = layout.options(
                    shipped = listOf(OPERATOR),
                    own = listOf(OPERATOR),
                    material = OPERATOR,
                )
                val prepared = run(listOf(OPERATOR, "prepare") + options.dropSecrets()) { }
                check(prepared.code == 0) { "The material was not prepared: ${prepared.errors}" }
                StoreServers.start(root.directory(Layout.MATERIAL), layout.stored).use { stores ->
                    val ledger = Disk(dispatcher).file("deploy/config/payment/migrations/${Layout.LEDGER}")
                    layout.ledger(ledger.readText())
                    layout.payments(stores)
                    layout.accounts(stores)
                    EtcdMembers.start(filesOf(root)).use { etcd ->
                        layout.operator(etcd.endpoints)
                        layout.nodes(etcd.endpoints)
                        coroutineScope {
                            val example = Example(
                                layout = layout,
                                etcd = etcd,
                                stores = stores,
                                scope = this,
                                dispatcher = dispatcher,
                            )
                            example.used(block)
                        }
                    }
                }
            }
        }

        private fun List<String>.dropSecrets(): List<String> {
            val position = indexOf("--secrets")
            return take(position) + drop(position + 2)
        }

        private suspend fun filesOf(root: DiskDirectory): List<EtcdFiles> =
            listOf("etcd-1", "etcd-2", "etcd-3").map { member ->
                val material = root.directory(Layout.MATERIAL).directory(member)
                EtcdFiles(
                    certificate = material.file("member.pem").readText(),
                    key = material.file("member-key.pem").readText(),
                    authority = material.file("etcd-ca.pem").readText(),
                )
            }
    }
}
