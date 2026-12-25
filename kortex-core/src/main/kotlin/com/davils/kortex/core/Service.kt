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

import com.davils.kaddon.core.Host
import com.davils.kaddon.core.HostIdentity
import com.davils.kaddon.core.HostOutcome
import com.davils.kaddon.core.StartFailure
import com.davils.kaddon.core.addon.Addon
import com.davils.knot.failure.FailureHandler
import com.davils.knot.shutdown.Shutdown
import com.davils.knot.shutdown.ShutdownReason
import com.davils.knot.shutdown.exit.ExitCode
import com.davils.knot.shutdown.report.ShutdownReport
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.outcome.getOrNull
import com.davils.kore.core.outcome.map
import com.davils.kore.kheck.Logger
import com.davils.kortex.core.internal.ProcessSlot
import com.davils.kortex.core.internal.SinkRelay
import com.davils.kortex.core.process.ServiceProcess
import kotlinx.coroutines.Deferred

/**
 * A service of Kortex, as [kortex] describes it: a [host] of Kaddon with the coordinated [shutdown] and the [failures]
 * every service has.
 *
 * It has no lifecycle of its own: it starts and stops its [host], whose state is that of the service.
 *
 * Thread-safe.
 *
 * @property host the host of the addons of the service.
 * @property logger the root of every logger of the service, which writes nothing unless an addon brings a logging.
 * @param slot holds the tie of the service to its process.
 * @param released completes once the shutdown ended and the service let go of its process.
 * @param sinks hands crash reports to the sinks of the addons and remembers why a start failed.
 * @since 1.0.0
 */
public class Service internal constructor(
    public val host: Host,
    public val logger: Logger,
    private val slot: ProcessSlot,
    private val released: Deferred<Unit>,
    private val sinks: SinkRelay,
) {
    /**
     * Who the service is: its name, its version and the identifier of this instance.
     *
     * @since 1.0.0
     */
    public val identity: HostIdentity get() = host.identity

    /**
     * The coordinated shutdown of the service. A component registers its tasks here.
     *
     * @since 1.0.0
     */
    public val shutdown: Shutdown get() = host.shutdown

    /**
     * The failure handler of the service, for a failure that the application catches and wants reported.
     *
     * @since 1.0.0
     */
    public val failures: FailureHandler get() = host.failures

    /**
     * The tie of the service to its process, or `null` while no addon brings one.
     *
     * @since 1.0.0
     */
    public val process: ServiceProcess? get() = slot.process

    internal val startReason: String? get() = sinks.startReason

    /**
     * Starts the addons of the service in the order of their dependencies.
     *
     * When it fails, every addon that had started is stopped again; the service still holds its logging and its tie
     * to the process until [stop] releases them.
     *
     * Do not cancel the start, such as with `withTimeoutOrNull`: the addons that had started would then never be
     * stopped, not even by [stop], and their connections and threads would last until the process ends. The start of
     * each addon already has a time limit, `timeouts { start }` in `kaddon { }`.
     *
     * @return [HostOutcome.Running] once the service runs, [HostOutcome.Concluded] when an addon concluded the start,
     *   or why it does not run.
     * @since 1.0.0
     */
    public suspend fun start(): Outcome<HostOutcome, StartFailure> = host.start()

    /**
     * Starts the service and waits until its shutdown ended and its tie to the process learned of it. When the start
     * fails or an addon concludes it, the shutdown runs at once; a failed start is returned as its failure.
     *
     * A service that installs `Process` does not return from here after a fatal failure or a failed start: its process
     * ends with the exit code of the shutdown, 70 by default for both. Without `Process` the caller ends the process
     * with the exit code of the report, or with one of its own after a failed start.
     *
     * @return the report of the shutdown, or why the service did not start.
     * @since 1.0.0
     */
    public suspend fun run(): Outcome<ShutdownReport, StartFailure> = ran(slot::unstarted)

    /**
     * Shuts the service down and waits until the shutdown ended and the tie to the process learned of it. A second call
     * waits for the same shutdown.
     *
     * @param reason why the service stops.
     * @return the report of the shutdown.
     * @since 1.0.0
     */
    public suspend fun stop(reason: ShutdownReason = ShutdownReason.Requested()): ShutdownReport {
        val report = host.stop(reason)
        released.await()
        return report
    }

    /**
     * Finds the instance of [addon].
     *
     * @param I the instance the addon provides.
     * @param addon the addon.
     * @return its instance, or `null` while it does not run.
     * @since 1.0.0
     */
    public fun <I : Any> addon(addon: Addon<*, *, I>): I? = host.addons.find(addon)

    /**
     * Shows the identity and the state of the service.
     *
     * @return the service as text.
     * @since 1.0.0
     */
    override fun toString(): String = "Service($identity, ${host.state.value})"

    internal suspend fun ran(unstarted: (StartFailure) -> Unit = {}): Outcome<ShutdownReport, StartFailure> {
        val outcome = start()
        val isRunning = outcome.getOrNull() == HostOutcome.Running
        if (isRunning) return Outcome.Success(terminated())
        val failure = outcome.failureOrNull()?.takeUnless { found -> found == StartFailure.ShuttingDown }
        failure?.let(unstarted)
        val code = ExitCode.SOFTWARE.takeIf { failure != null }
        val report = stop(ShutdownReason.Requested(source = RUN_SOURCE, exitCode = code))
        return outcome.map { _ -> report }
    }

    private suspend fun terminated(): ShutdownReport {
        val report = shutdown.awaitTermination()
        released.await()
        return report
    }

    private companion object {
        private const val RUN_SOURCE: String = "kortex.service.run"
    }
}
