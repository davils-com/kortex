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

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.future.await
import kotlinx.coroutines.launch
import java.lang.management.ManagementFactory

internal class Node private constructor(private val process: Process) {
    private val lines: MutableStateFlow<List<String>> = MutableStateFlow(emptyList())

    val output: String get() = lines.value.joinToString(separator = "\n")

    suspend fun kill() {
        process.destroyForcibly()
        val _ = ended()
    }

    suspend fun ended(): Int {
        val ended = process.onExit().await()
        return ended.exitValue()
    }

    private fun read() {
        val reader = process.inputReader()
        reader.forEachLine { line -> lines.update { known -> (known + line).takeLast(KEPT) } }
    }

    companion object {
        private const val KEPT: Int = 20
        private const val MAIN: String = "com.davils.kortex.example.MainKt"

        fun CoroutineScope.startNode(arguments: List<String>, dispatcher: CoroutineDispatcher): Node {
            val own = ProcessHandle.current().info()
            val machine = ManagementFactory.getRuntimeMXBean()
            val options = listOf("-Xmx192m", "--enable-native-access=ALL-UNNAMED", "-Dslf4j.internal.verbosity=ERROR")
            val program = options + listOf("-classpath", machine.classPath, MAIN)
            val builder = ProcessBuilder(listOf(own.command().orElseThrow()) + program + arguments)
            val node = Node(builder.redirectErrorStream(true).start())
            launch(dispatcher) { node.read() }
            return node
        }
    }
}
