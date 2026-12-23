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

package com.davils.kortex.network.server

import com.davils.konnect.core.port.Port
import com.davils.kortex.network.server.fixture.LOOPBACK
import com.davils.kortex.network.server.fixture.Load
import com.davils.kortex.network.server.fixture.Tally
import com.davils.kortex.network.server.fixture.WORK_PATH
import com.davils.kortex.network.server.fixture.offer
import com.davils.kortex.network.server.fixture.plainClient
import com.davils.kortex.network.server.fixture.probe
import com.davils.kortex.network.server.fixture.working
import com.davils.kortex.network.server.standard.Health
import com.davils.kortex.testing.withTestService
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.doubles.shouldBeGreaterThanOrEqual
import io.kotest.matchers.ints.shouldBeGreaterThan
import io.kotest.matchers.longs.shouldBeLessThan
import io.kotest.matchers.shouldBe
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val SPEC_TIMEOUT: Long = 120_000L
private const val LIMIT: Int = 8
private const val THREEFOLD: Int = 3
private const val FIVEFOLD: Int = 5
private const val GOODPUT: Double = 0.9
private const val PROBE_MILLIS: Long = 500L
private const val LIVE: String = "/health/live"
private const val SHEDDABLE: String = "sheddable"
private const val CRITICAL: String = "critical"

private val serviceTime = 20.milliseconds
private val window = 3.seconds

private suspend fun <R> withWorkingServer(block: suspend (String) -> R): R = withTestService(configure = {
    kaddon {
        install(Server) {
            http {
                host = LOOPBACK
                port = Port(0)
                isTlsDisabled = true
                admission {
                    algorithm = AdmissionAlgorithm.Fixed
                    initialLimit = LIMIT
                    minLimit = 1
                    maxLimit = LIMIT
                }
            }
        }
        install(Health)
        install(working(serviceTime))
    }
}) { tested -> block("http://$LOOPBACK:${checkNotNull(checkNotNull(tested.addon(Server)).httpPort)}") }

class OverloadIntegrationTest : FunSpec({
    timeout = SPEC_TIMEOUT

    context("a listener under three times the load it can serve") {
        test("serves nine tenths of what it serves alone and refuses the rest at once as overloaded") {
            withWorkingServer { base ->
                plainClient().use { client ->
                    val url = base + WORK_PATH
                    val alone = Tally()
                    val crowded = Tally()
                    offer(client = client, load = Load(url = url, workers = LIMIT), window = window, tally = Tally())
                    offer(client = client, load = Load(url = url, workers = LIMIT), window = window, tally = alone)
                    val threefold = Load(url = url, workers = LIMIT * THREEFOLD)
                    offer(client = client, load = threefold, window = window, tally = crowded)
                    alone.refused shouldBe 0
                    crowded.served.toDouble() shouldBeGreaterThanOrEqual alone.served * GOODPUT
                    crowded.refused shouldBeGreaterThan 0
                    crowded.unmarked shouldBe 0
                }
            }
        }

        test("serves critical calls before sheddable ones and answers its probes at five times the load") {
            withWorkingServer { base ->
                plainClient().use { client ->
                    val url = base + WORK_PATH
                    val sheddable = Tally()
                    val critical = Tally()
                    val probes = coroutineScope {
                        val shedding = async {
                            val many = Load(url = url, workers = LIMIT * FIVEFOLD, criticality = SHEDDABLE)
                            offer(
                                client = client,
                                load = many,
                                window = window,
                                tally = sheddable,
                            )
                        }
                        val keeping = async {
                            val few = Load(url = url, workers = LIMIT / 2, criticality = CRITICAL)
                            offer(client = client, load = few, window = window, tally = critical)
                        }
                        val probing = async { probe(client = client, url = base + LIVE, times = LIMIT) }
                        shedding.await()
                        keeping.await()
                        probing.await()
                    }
                    probes.all { (status, _) -> status == HttpStatusCode.OK } shouldBe true
                    probes.maxOf { (_, millis) -> millis } shouldBeLessThan PROBE_MILLIS
                    critical.servedShare shouldBeGreaterThanOrEqual sheddable.servedShare
                }
            }
        }
    }
})
