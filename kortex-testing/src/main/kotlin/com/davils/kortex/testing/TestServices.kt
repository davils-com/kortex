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

package com.davils.kortex.testing

import com.davils.kore.core.identity.UuidV7
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.version.SemanticVersion
import com.davils.kortex.core.Service
import com.davils.kortex.core.ServiceBuilder
import com.davils.kortex.core.kortex
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext

/**
 * Describes and starts a service with [kortex] for one test, runs [block] with it and stops it afterwards, also when [block]
 * fails, in the manner of `testApplication` of Ktor.
 *
 * The service lives in a child of the calling coroutine and has the identity [name], [version] and [instance], so
 * that every run of a test sees the same service; [configure] must not declare an identity of its own.
 *
 * @param R the result of the test.
 * @param name the name of the service.
 * @param version the version of the service.
 * @param instance the instance of the service.
 * @param dispatcher the dispatcher of the service; `Dispatchers.IO` by default, because IPC and TLS block threads of
 *   it, as [kortex] describes.
 * @param configure describes everything but the identity, such as the addons under test in `kaddon { }`.
 * @param block the test.
 * @return what [block] returns.
 * @throws com.davils.kore.core.validation.report.ValidationException when the description is invalid.
 * @throws IllegalStateException when the service does not start.
 * @since 1.0.0
 */
public suspend fun <R> withTestService(
    name: String = TestServiceDefaults.NAME,
    version: SemanticVersion = TestServiceDefaults.VERSION,
    instance: UuidV7 = TestServiceDefaults.INSTANCE,
    dispatcher: CoroutineDispatcher = Dispatchers.IO,
    configure: ServiceBuilder.() -> Unit,
    block: suspend (Service) -> R,
): R {
    val job = SupervisorJob(currentCoroutineContext()[Job])
    val scope = CoroutineScope(job + dispatcher)
    try {
        val tested = kortex(scope = scope, dispatcher = dispatcher, instances = { instance }) {
            identity {
                this.name = name
                this.version = version
            }
            configure()
        }
        return run(tested, block)
    } finally {
        job.cancel()
    }
}

private suspend fun <R> run(tested: Service, block: suspend (Service) -> R): R {
    val failure = tested.start().failureOrNull()
    try {
        if (failure != null) error("The service of the test did not start: $failure")
        return block(tested)
    } finally {
        withContext(NonCancellable) { tested.stop() }
    }
}
