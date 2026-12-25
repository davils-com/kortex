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
package com.davils.kortex.core

import com.davils.kore.core.identity.UuidV7
import com.davils.kore.core.identity.generator.UuidGenerator
import com.davils.kore.core.identity.generator.UuidV7Generator
import com.davils.kortex.core.internal.Composition
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlin.coroutines.EmptyCoroutineContext

/**
 * Describes a service of Kortex: the one entry point of a service that runs alone as a monolith or in a mesh.
 *
 * ```kotlin
 * val service = kortex {
 *     identity {
 *         name = "orders"
 *         version = SemanticVersion.parse("1.0.0")
 *     }
 *     shutdown { gracePeriod = 20.seconds }
 *     kaddon {
 *         install(Logging) { kheck { console() } }
 *         install(Process)
 *         install(Orders)
 *     }
 * }
 * val ended = service.run()
 * exitProcess(ended.fold(onSuccess = { report -> report.exitCode.value }, onFailure = { 70 }))
 * ```
 *
 * Every service has a coordinated shutdown and a failure handler of Knot, whether [configure] mentions them or not,
 * and they cannot be switched off or replaced: [ServiceBuilder.shutdown] and [ServiceBuilder.failure] only tune them. A
 * fatal failure always runs the shutdown.
 *
 * What reaches outside of the service comes from an addon, installed in [ServiceBuilder.kaddon] like any other:
 *
 * - `install(Logging)` writes the log with kheck. Without it the service logs into nothing.
 * - `install(Process)` ties the service to the process of the JVM. Without it nothing runs the shutdown when the
 *   process ends, such as on `SIGTERM`, and an exception that no thread handled never reaches the failure handler. A
 *   service in production installs it.
 *
 * Both take effect before this function returns, although the addons themselves start with [Service.start].
 *
 * Every problem of the description is reported at once, except that an addon that brings the logging or the tie to the
 * process is opened only once everything else is valid; what it refuses then is reported under its id. A description
 * that is refused, or whose blocks throw, leaves nothing behind: the process is released and every coroutine ends. The
 * blocks run while this function runs, in the order identity, telemetry, shutdown, failure and kaddon, whatever order
 * they are written in.
 *
 * The shutdown runs in [scope], everything else in a child of it that ends once the shutdown ended, so [scope] must
 * outlive the service and is never cancelled by it.
 *
 * @param scope the scope the service runs in; one of its own by default.
 * @param dispatcher the dispatcher the addons start and work on; it must grow with blocking work, as `Dispatchers.IO`
 *   does, the default, because the listeners of the IPC hold a thread for as long as a connection is open.
 * @param instances the source of the identifier of this instance of the service.
 * @param configure describes the service.
 * @return the service, not started yet.
 * @throws com.davils.kore.core.validation.report.ValidationException if the description is invalid.
 * @since 1.0.0
 */
public fun kortex(
    scope: CoroutineScope = CoroutineScope(EmptyCoroutineContext),
    dispatcher: CoroutineDispatcher = Dispatchers.IO,
    instances: UuidGenerator<UuidV7> = UuidV7Generator,
    configure: ServiceBuilder.() -> Unit,
): Service {
    val builder = ServiceBuilder()
    builder.configure()
    return serviceOf(builder = builder, scope = scope, dispatcher = dispatcher, instances = instances)
}

internal fun serviceOf(
    builder: ServiceBuilder,
    scope: CoroutineScope,
    dispatcher: CoroutineDispatcher,
    instances: UuidGenerator<UuidV7> = UuidV7Generator,
): Service {
    val composition = Composition(plan = builder.plan, parent = scope, dispatcher = dispatcher)
    try {
        composition.compose(instances)
        builder.refuse(composition.refusals)
        val _ = builder.build()
        return composition.finish()
    } finally {
        composition.settle()
    }
}
