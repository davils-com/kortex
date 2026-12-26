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

package com.davils.kortex.core.launch

import com.davils.kortex.core.launch.internal.Ground
import com.davils.kortex.core.launch.internal.Launcher
import com.davils.kortex.core.launch.internal.LocalGround
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.withContext
import kotlin.coroutines.EmptyCoroutineContext

/**
 * Runs the application [block] declares with the command line [arguments], until its service ended.
 *
 * ```kotlin
 * suspend fun main(arguments: Array<String>) {
 *     val exit = launch(arguments.toList()) {
 *         name = "orders"
 *         version = SemanticVersion.parse("1.0.0")
 *         sections(EtcdSection, LoggingSection)
 *         kortex { settings ->
 *             kaddon {
 *                 install(Logging, settings[LoggingSection]) { kheck { console() } }
 *                 install(Process)
 *                 install(Etcd, settings[EtcdSection])
 *             }
 *         }
 *     }
 *     print(exit.output)
 *     System.err.print(exit.errors)
 *     exitProcess(exit.code)
 * }
 * ```
 *
 * The configuration of every section is read from the key of its id in `application.yaml` of each directory named by
 * `--config`, a later directory overriding an earlier one, then from `application.<profile>.yaml` of every directory
 * for every profile named by `--profile`, a later profile overriding an earlier one, from the environment, such as
 * `KORTEX_ETCD_TIMEOUTS__CALL`, and from `--set etcd/timeouts/call=5s`, each overriding what came before; what the code
 * of [block] sets on an addon overrides them all. Every option may also come from the environment, such as
 * `KORTEX_CONFIG` and `KORTEX_PROFILE`.
 *
 * A secret is written as a reference, `${env:NAME}` or `${file:name}`, the latter read below the directory of
 * `--secrets` and refused unless only its owner may read it; key material is read there as well, and a private key
 * that others may read is refused. The configuration directories are mounted read-only and nothing is followed out of
 * them. The profile `production` refuses the profile `mock`, every section that turns TLS off and every secret written
 * as plain text in a file or given with `--set`, which every other profile warns about; a variable of a section may
 * hold a secret itself. On Windows, where the permissions of a file are not known, `launch` warns instead of refusing.
 *
 * A directory of `--config` or `--secrets` that is missing is refused. A profile other than `production` and `mock`
 * that has no file in any directory is a warning, and so are a top-level key of a file that is no section and a
 * variable with the prefix of a section that sets no value, apart from the variables Kubernetes makes for its services.
 * `--check` and the other options that end without starting show every warning, and a start writes them to the log of
 * the service.
 *
 * `--check` reads, validates and prepares the configuration and ends; `--print-config` shows the effective
 * configuration with every secret masked; `--explain etcd/timeouts/call` shows a value and where it came from;
 * `--schema <directory>` writes the schema of every section without reading a configuration; `--version` and `--help`
 * show what they name. Every problem of the configuration is reported at once, one of a file with the file, line and
 * column it was found at, one of a variable with the name of the variable.
 *
 * Otherwise the service is assembled with the [Settings] the application loaded and started; the
 * call returns once the shutdown of the service ended. Every coroutine the application started in [scope] has ended by
 * then. Only a service that installs [com.davils.kortex.core.process.Process] shuts down when its process is asked to
 * end, so an application in production installs it.
 *
 * @param arguments the command line, without the name of the program.
 * @param scope the scope the service runs in; one of its own by default.
 * @param dispatcher the dispatcher the service and the reads of the disk run on; it must grow with blocking work, as
 * `Dispatchers.IO` does, the default.
 * @param block declares the application.
 * @return how the application ended, with the exit code of the shutdown once the service ran.
 * @throws com.davils.kore.core.validation.report.ValidationException if [block] declares an invalid application.
 * @since 1.0.0
 */
public suspend fun launch(
    arguments: List<String>,
    scope: CoroutineScope = CoroutineScope(EmptyCoroutineContext),
    dispatcher: CoroutineDispatcher = Dispatchers.IO,
    block: LaunchBuilder.() -> Unit,
): LaunchExit = launch(
    arguments = arguments,
    scope = scope,
    dispatcher = dispatcher,
    ground = LocalGround,
    block = block,
)

internal suspend fun launch(
    arguments: List<String>,
    scope: CoroutineScope,
    dispatcher: CoroutineDispatcher,
    ground: Ground,
    block: LaunchBuilder.() -> Unit,
): LaunchExit {
    val builder = LaunchBuilder()
    builder.block()
    val configuration = builder.build()
    val job = SupervisorJob(scope.coroutineContext[Job])
    val owned = CoroutineScope(scope.coroutineContext + job)
    return try {
        Launcher(configuration = configuration, ground = ground, scope = owned, dispatcher = dispatcher).run(arguments)
    } finally {
        withContext(NonCancellable) { job.cancelAndJoin() }
    }
}
