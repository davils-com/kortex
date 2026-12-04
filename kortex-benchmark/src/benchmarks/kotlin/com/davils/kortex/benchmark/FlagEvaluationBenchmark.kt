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

package com.davils.kortex.benchmark

import com.davils.kortex.core.flags.Flag
import com.davils.kortex.core.flags.FlagBucket
import com.davils.kortex.core.flags.FlagDefinition
import com.davils.kortex.core.flags.FlagEvaluator
import com.davils.kortex.core.flags.FlagRule
import com.davils.kortex.core.flags.FlagSource
import com.davils.kortex.core.flags.FlagSources
import com.davils.kortex.core.flags.Flags
import com.davils.kortex.core.plugin.createPlugin
import kotlinx.benchmark.Benchmark
import kotlinx.benchmark.Scope
import kotlinx.benchmark.Setup
import kotlinx.benchmark.State
import kotlinx.benchmark.TearDown
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf

@State(Scope.Benchmark)
class FlagEvaluationBenchmark {
    private var harness: Harness? = null
    private var evaluator: FlagEvaluator? = null

    @Setup
    fun prepare() {
        val opened = Harness()
        harness = opened
        val definitions = listOf(
            FlagDefinition(
                name = CHECKOUT,
                salt = CHECKOUT,
                rules = listOf(
                    FlagRule(value = "false", zones = setOf("zone-b")),
                    FlagRule(value = "true", basisPoints = HALF, bucket = FlagBucket.Subject),
                ),
                fallback = "true",
            ),
        )
        val feeding = createPlugin(name = "feeding") {
            contribute(FlagSources, FlagSource { flowOf(definitions) })
            start { }
        }
        val running = opened.start(name = "flags-benchmark") {
            install(Flags) { zone = "zone-a" }
            install(feeding)
        }
        val started = checkNotNull(running.plugin(Flags)) { "The flags did not start" }
        evaluator = started
        opened.joined {
            while (started.toString() != LOADED) delay(1L)
        }
    }

    @TearDown
    fun release() {
        harness?.close()
    }

    @Benchmark
    fun byInstance(): Boolean = evaluatorOrThrow().valueOf(checkout)

    @Benchmark
    fun bySubject(): Boolean = evaluatorOrThrow().valueOf(checkout, SUBJECT)

    private fun evaluatorOrThrow(): FlagEvaluator = checkNotNull(evaluator) { "No evaluator is open" }

    private companion object {
        private const val CHECKOUT: String = "new-checkout"
        private const val SUBJECT: String = "user-42"
        private const val HALF: Int = 5_000
        private const val LOADED: String = "FlagEvaluator(1 flags)"

        private val checkout: Flag<Boolean> = Flag.bool(CHECKOUT, default = false)
    }
}
