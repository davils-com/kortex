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
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope

/**
 * Describes a service and assembles its plugins. Nothing starts until [Service.start].
 *
 * The setup of every plugin runs here, so every problem of the description, the configurations of the plugins and
 * the dependencies between them is reported at once. The service lives in a child of [scope]: cancelling [scope]
 * ends the service and its plugins.
 *
 * @param scope the scope the service and its plugins live in.
 * @param dispatcher the dispatcher every plugin starts and works on. Work that blocks a thread runs on it too, such
 *   as the reads and accepts of IPC sockets, which hold a thread for as long as their connection is open, and the
 *   delegated tasks of TLS; it must therefore grow with that work, as `Dispatchers.IO` or a view of it with
 *   `limitedParallelism` does. On a dispatcher with a fixed number of threads, such as `Dispatchers.Default`,
 *   open IPC connections can take every thread, and the service stops making progress.
 * @param instances where the instance of the service comes from; secure, time-ordered random identifiers by
 *   default. Tests hand in a deterministic generator.
 * @param configure the description of the service.
 * @return the assembled service.
 * @throws com.davils.kore.core.validation.report.ValidationException when the description is invalid.
 * @since 1.0.0
 */
public fun service(
    scope: CoroutineScope,
    dispatcher: CoroutineDispatcher,
    instances: UuidGenerator<UuidV7> = UuidV7Generator,
    configure: ServiceBuilder.() -> Unit,
): Service {
    val builder = ServiceBuilder(instances.next())
    builder.configure()
    return Service(configuration = builder.build(), scope = scope, dispatcher = dispatcher)
}
