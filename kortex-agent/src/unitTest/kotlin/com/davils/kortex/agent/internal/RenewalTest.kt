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

@file:OptIn(DavilsInternal::class)

package com.davils.kortex.agent.internal

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.random.Entropy
import com.davils.kore.kheck.LogLevel
import com.davils.kortex.agent.AgentEvent
import com.davils.kortex.agent.fixture.Logs
import com.davils.kortex.agent.fixture.REMAINING
import com.davils.kortex.agent.fixture.RENEWALS
import com.davils.kortex.agent.fixture.fixed
import com.davils.kortex.agent.fixture.now
import com.davils.kortex.agent.fixture.probed
import com.davils.kortex.network.enrollment.EnrollmentFailure
import com.davils.kortex.network.enrollment.renewal.Renewal
import com.davils.kortex.network.enrollment.renewal.RenewalSchedule
import com.davils.kortex.network.enrollment.renewal.Validity
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldStartWith
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val INSTANCE: String = "instance"
private const val RENEWED: String = "renewed"
private const val RECOVERED: String = "recovered"
private const val ATTEMPTS: Int = 3
private const val EVENTS_UNTIL_RENEWED: Int = 4
private const val RUNS: Int = 1_000

private val lowest: Entropy = Entropy { 0L }

private fun renewalOf(
    answers: List<() -> Outcome<String, EnrollmentFailure>>,
    validity: () -> Validity,
    rotated: MutableList<String>,
    report: RenewalReports,
): Renewal<String> {
    val queue = ArrayDeque(answers)
    return Renewal(
        renewing = { queue.removeFirst().invoke() },
        validity = validity,
        rotate = { renewed -> rotated += renewed },
        clock = fixed,
        entropy = lowest,
        report = report,
    )
}

class RenewalTest : FunSpec({
    context("one attempt") {
        test("rotates and reports what it got and names what failed") {
            probed { probe ->
                val rotated = mutableListOf<String>()
                val validity = { Validity(notBefore = now - 1.hours, notAfter = now + 1.hours) }
                val answers = listOf<() -> Outcome<String, EnrollmentFailure>>(
                    { Outcome.Success(RENEWED) },
                    { Outcome.Failure(EnrollmentFailure.Unavailable) },
                    { error("unreachable") },
                )
                val renewal = renewalOf(
                    answers = answers,
                    validity = validity,
                    rotated = rotated,
                    report = probe.reportOf(validity),
                )
                renewal.renew() shouldBe null
                renewal.renew() shouldBe EnrollmentFailure.Unavailable
                renewal.renew() shouldBe EnrollmentFailure.Unreachable
                rotated shouldBe listOf(RENEWED)
                probe.total(RENEWALS) shouldBe 1.0
                probe.total(REMAINING) shouldBe 1.hours.inWholeSeconds.toDouble()
                probe.awaitEvents(1)
                probe.seen.first().toString() shouldBe "CertificateRenewed(notAfter=${now + 1.hours})"
            }
        }
    }

    context("the renewal of a certificate") {
        test("waits until its planned point and keeps trying with growing pauses until it renews") {
            probed { probe ->
                val rotated = mutableListOf<String>()
                val validity = { Validity(notBefore = now, notAfter = now + 10.hours) }
                val answers = listOf<() -> Outcome<String, EnrollmentFailure>>(
                    { Outcome.Failure(EnrollmentFailure.Unavailable) },
                    { Outcome.Failure(EnrollmentFailure.Denied) },
                    { Outcome.Success(RENEWED) },
                )
                val renewal = renewalOf(
                    answers = answers,
                    validity = validity,
                    rotated = rotated,
                    report = probe.reportOf(validity),
                )
                renewal.untilPlanned() shouldBe 4.hours
                renewal.renewUntilDone()
                rotated shouldBe listOf(RENEWED)
                probe.total(RENEWALS) shouldBe ATTEMPTS.toDouble()
                probe.awaitEvents(ATTEMPTS)
                val failed = probe.seen.filterIsInstance<AgentEvent.CertificateRenewalFailed>()
                failed.map { event -> event.attempt } shouldBe listOf(1, 1 + RenewalSchedule.PERMANENT_STEP)
                failed.first().toString() shouldBe "CertificateRenewalFailed(Unavailable, attempt=1, remaining=10h)"
            }
        }

        test("enrolls again through its recovery once the authority refuses to renew for good") {
            probed { probe ->
                val rotated = mutableListOf<String>()
                val validity = { Validity(notBefore = now, notAfter = now + 10.hours) }
                val renewal = Renewal(
                    renewing = { Outcome.Failure(EnrollmentFailure.Denied) },
                    validity = validity,
                    rotate = { renewed -> rotated += renewed },
                    recovering = { Outcome.Success(RECOVERED) },
                    clock = fixed,
                    entropy = lowest,
                    report = probe.reportOf(validity),
                )
                renewal.renewUntilDone()
                rotated shouldBe listOf(RECOVERED)
            }
        }

        test("reports once that the certificate expired") {
            probed { probe ->
                val rotated = mutableListOf<String>()
                val validity = { Validity(notBefore = now - 2.hours, notAfter = now - 1.hours) }
                val answers = listOf<() -> Outcome<String, EnrollmentFailure>>(
                    { Outcome.Failure(EnrollmentFailure.Unreachable) },
                    { Outcome.Failure(EnrollmentFailure.Unreachable) },
                    { Outcome.Success(RENEWED) },
                )
                val renewal = renewalOf(
                    answers = answers,
                    validity = validity,
                    rotated = rotated,
                    report = probe.reportOf(validity),
                )
                renewal.untilPlanned() shouldBe Duration.ZERO
                renewal.renewUntilDone()
                probe.awaitEvents(EVENTS_UNTIL_RENEWED)
                val expired = probe.seen.filterIsInstance<AgentEvent.CertificateExpired>()
                expired.size shouldBe 1
                expired.single().toString() shouldStartWith "CertificateExpired"
                probe.total(REMAINING) shouldBe 0.0
            }
        }

        test("renews again and again while it runs") {
            probed { probe ->
                val rotated = mutableListOf<String>()
                val validity = { Validity(notBefore = now - 2.hours, notAfter = now - 1.hours) }
                val answers = List<() -> Outcome<String, EnrollmentFailure>>(RUNS) { { Outcome.Success(RENEWED) } }
                val renewal = renewalOf(
                    answers = answers,
                    validity = validity,
                    rotated = rotated,
                    report = probe.reportOf(validity),
                )
                val running = launch { renewal.run() }
                withTimeout(10.seconds) {
                    while (rotated.size < 2) delay(10.milliseconds)
                }
                running.cancel()
            }
        }
    }

    context("the log of the agent") {
        test("writes a renewal as information, a failure as a warning and an expiry as an error") {
            val logs = Logs()
            logs.log(AgentEvent.CertificateRenewed(now))
            logs.log(AgentEvent.CertificateRenewalFailed(EnrollmentFailure.Denied, attempt = 1, remaining = 1.hours))
            logs.log(AgentEvent.CertificateExpired(now))
            logs.entries.map { entry -> entry.first } shouldBe listOf(LogLevel.Info, LogLevel.Warn, LogLevel.Error)
        }

        test("writes an order to drain as information that names the instance alone") {
            val logs = Logs()
            logs.log(AgentEvent.DrainOrdered(INSTANCE))
            logs.entries.map { entry -> entry.first } shouldBe listOf(LogLevel.Info)
        }

        test("writes a refusal, a failed deregistration and anchors that were not read as warnings") {
            val logs = Logs()
            logs.log(AgentEvent.RegistrationRefused(instance = INSTANCE, status = 400, code = "invalid"))
            logs.log(AgentEvent.DeregistrationFailed(INSTANCE))
            logs.log(AgentEvent.AnchorsNotRead(EnrollmentFailure.Unusable))
            logs.entries.map { entry -> entry.first } shouldBe List(logs.entries.size) { LogLevel.Warn }
            AgentEvent.AnchorsNotRead(EnrollmentFailure.Unusable).toString() shouldBe "AnchorsNotRead(Unusable)"
        }

        test("writes a lost registration as a warning and its return as information") {
            val logs = Logs()
            logs.log(AgentEvent.RegistrationLost(INSTANCE))
            logs.log(AgentEvent.RegistrationRestored(INSTANCE))
            logs.log(AgentEvent.ListFailed(resource = "endpointslices", reason = "ServiceUnavailable"))
            logs.entries.map { entry -> entry.first } shouldBe listOf(LogLevel.Warn, LogLevel.Info, LogLevel.Warn)
        }
    }
})
