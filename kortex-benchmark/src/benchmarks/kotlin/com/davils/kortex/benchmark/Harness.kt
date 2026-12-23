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

import com.davils.kaddon.core.HostBuilder
import com.davils.kore.core.identity.UuidV7
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.version.SemanticVersion
import com.davils.kortex.core.Service
import com.davils.kortex.core.kortex
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.future.future
import kotlinx.coroutines.launch
import java.util.concurrent.Executors
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine

internal class Harness : AutoCloseable {
    private val executor = Executors.newCachedThreadPool()
    private val dispatcher = executor.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val started: MutableList<Service> = mutableListOf()

    fun <T> joined(block: suspend CoroutineScope.() -> T): T = scope.future(block = block).join()

    fun launched(block: suspend CoroutineScope.() -> Unit): Job = scope.launch(block = block)

    fun <T> immediate(block: suspend () -> T): T {
        var outcome: Result<T>? = null
        block.startCoroutine(Continuation(EmptyCoroutineContext) { result -> outcome = result })
        return checkNotNull(outcome) { "The block suspended" }.getOrThrow()
    }

    fun start(name: String, configure: HostBuilder.() -> Unit): Service {
        val running = kortex(scope = scope, dispatcher = dispatcher, instances = { UuidV7.random() }) {
            identity {
                this.name = name
                version = VERSION
            }
            kaddon { configure() }
        }
        val failure = joined { running.start().failureOrNull() }
        failure?.let { found -> error("The service $name did not start: $found") }
        started += running
        return running
    }

    override fun close() {
        started.asReversed().forEach { running -> joined { running.stop() } }
        scope.cancel()
        dispatcher.close()
    }

    private companion object {
        private val VERSION: SemanticVersion = SemanticVersion(major = 1, minor = 0, patch = 0)
    }
}
