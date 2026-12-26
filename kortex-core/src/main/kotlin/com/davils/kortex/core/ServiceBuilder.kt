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

import com.davils.kaddon.core.HostBuilder
import com.davils.kaddon.core.HostIdentityBuilder
import com.davils.kaddon.core.TelemetryBuilder
import com.davils.knot.failure.FailureHandlerBuilder
import com.davils.knot.shutdown.ShutdownBuilder
import com.davils.knot.shutdown.log.FailureLogging
import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import com.davils.kore.core.validation.violation.ViolationPath
import com.davils.kortex.core.internal.Plan
import com.davils.kortex.core.internal.Problem
import com.davils.kortex.core.internal.Refusals

/**
 * Describes a service for [kortex]. Every block is declared at most once, and only [identity] is required.
 *
 * Not thread-safe: a builder is used only while its block runs.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class ServiceBuilder internal constructor() : ValidatingBuilder<ServiceConfiguration>() {
    private val declared: MutableSet<String> = mutableSetOf()

    internal val plan: Plan = Plan()

    override val subject: String get() = "service"

    /**
     * How much of a failure the shutdown and the failure handler show in the log; [FailureLogging.Type] by default,
     * because the message of a failure may hold secrets or personal data. It also decides what the text of the crash
     * reports of [com.davils.kortex.core.extension.ServiceFailureSinks] shows, but neither the cause in such a report
     * nor the sinks the service declares in `failure { sinks { } }`, whose renderers decide for themselves.
     *
     * @since 1.0.0
     */
    public var failureDetail: FailureLogging
        get() = plan.failureDetail
        set(value) {
            checkOpen()
            plan.failureDetail = value
        }

    /**
     * Declares the identity of the service, which its host, its shutdown and its telemetry carry; required.
     *
     * @param block the identity.
     * @since 1.0.0
     */
    public fun identity(block: HostIdentityBuilder.() -> Unit) {
        once(Plan.IDENTITY) { plan.identity = block }
    }

    /**
     * Declares the event bus, the meters, the tracer, the clocks and the randomness of the service. The shutdown,
     * the failure handler and every addon share them; a bus and meters that are not set are created and closed by the
     * service. The failure handler is declared with [failure], never here.
     *
     * @param block the telemetry.
     * @since 1.0.0
     */
    public fun telemetry(block: TelemetryBuilder.() -> Unit) {
        once(Plan.TELEMETRY) { plan.telemetry = block }
    }

    /**
     * Tunes the coordinated shutdown of the service: its budgets, its exit codes and the tasks of the service.
     * Its name, its telemetry and its logging are those of the service and cannot be changed here.
     *
     * @param block the shutdown.
     * @since 1.0.0
     */
    public fun shutdown(block: ShutdownBuilder.() -> Unit) {
        once(Plan.SHUTDOWN) { plan.shutdown = block }
    }

    /**
     * Tunes the failure handler of the service: which failures are fatal or ignored, its storm protection and the
     * sinks of its crash reports. Its telemetry, its logging and the shutdown a fatal failure runs are those of the
     * service and cannot be changed here.
     *
     * @param block the failure handler.
     * @since 1.0.0
     */
    public fun failure(block: FailureHandlerBuilder.() -> Unit) {
        once(Plan.FAILURE) { plan.failure = block }
    }

    /**
     * Describes the host of the service: the addons it starts with, among them the logging and the tie to the
     * process, their settings, the services it offers them and its timeouts and limits. Its identity, its telemetry,
     * its logger and its shutdown are those of the service and cannot be changed here.
     *
     * Unless the block declares `timeouts { }`, the stop of one addon may take two fifths of the grace period of the
     * shutdown, at most 30 seconds, so that one that hangs leaves time for the other addons, for the tasks that follow
     * and for closing the logging. A block that declares its own timeouts keeps `stop` well below the grace period.
     *
     * @param block the host.
     * @since 1.0.0
     */
    public fun kaddon(block: HostBuilder.() -> Unit) {
        once(Plan.KADDON) { plan.kaddon = block }
    }

    internal fun refuse(refusals: Refusals) {
        refusals.all.forEach { refusal -> adopt(violations = refusal.violations, path = refusal.path) }
    }

    override fun assemble(): ServiceConfiguration = ServiceConfiguration(plan.failureDetail)

    private fun once(name: String, declare: () -> Unit) {
        checkOpen()
        if (declared.add(name)) return declare()
        adopt(violations = Problem.REPEATED.violations, path = ViolationPath.named(name))
    }
}
