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

package com.davils.kortex.agent.internal

import com.davils.kapi.runtime.client.stream.StreamEvent
import com.davils.kapi.runtime.core.response.headersOf
import com.davils.kollect.core.meterRegistry
import com.davils.kollect.core.snapshot.GaugePoint
import com.davils.kortex.agent.fixture.FakeAccess
import com.davils.kortex.agent.fixture.FakeEndpoints
import com.davils.kortex.agent.fixture.FakeFlags
import com.davils.kortex.agent.fixture.policyOf
import com.davils.kortex.agent.fixture.sliceOf
import com.davils.kortex.agent.fixture.withFakes
import com.davils.kortex.network.api.controlplane.client.ControlPlaneAccessClient
import com.davils.kortex.network.api.controlplane.client.ControlPlaneEndpointsClient
import com.davils.kortex.network.api.controlplane.client.ControlPlaneFlagsClient
import com.davils.kortex.network.api.controlplane.model.ControlPlaneAccessPolicyEvent
import com.davils.kortex.network.api.controlplane.model.ControlPlaneEndpointSlice
import com.davils.kortex.network.api.controlplane.model.ControlPlaneEndpointSliceEvent
import com.davils.kortex.network.api.controlplane.model.ControlPlaneEventType
import com.davils.kortex.network.api.controlplane.model.ControlPlaneFlag
import com.davils.kortex.network.api.controlplane.model.ControlPlaneFlagEvent
import com.davils.kortex.network.api.controlplane.model.ControlPlaneMetadata
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.DurationUnit
import kotlin.time.TestTimeSource

private const val ORDERS: String = "orders"
private const val PAYMENTS: String = "payments"
private const val BILLING: String = "billing"
private const val SPEC_TIMEOUT: Long = 60_000L
private const val SEEN_AFTER_RUN: Int = 6

private fun eventOf(type: ControlPlaneEventType, name: String?, resource: ControlPlaneEndpointSlice? = null) =
    ControlPlaneEndpointSliceEvent(type = type, resourceVersion = 8L, name = name, resource = resource)

private const val LISTED: String = "listed"
private const val CHANGED: String = "changed"
private const val LISTED_REVISION: Long = 7L
private const val CHANGED_REVISION: Long = 9L
private const val WATCHED_REVISION: Long = 8L

private val old: Duration = 5.seconds

class InformerTest : FunSpec({
    timeout = SPEC_TIMEOUT

    context("an informer") {
        test("lists, follows the changes until the watch is cancelled, and lists again after a refusal") {
            val changes = listOf(
                eventOf(ControlPlaneEventType.PUT, BILLING, sliceOf(BILLING, "b1")),
                eventOf(ControlPlaneEventType.DELETED, ORDERS),
                eventOf(ControlPlaneEventType.CANCELLED, null),
                eventOf(ControlPlaneEventType.PUT, PAYMENTS, sliceOf(PAYMENTS)),
            )
            val fake = FakeEndpoints(slices = listOf(sliceOf(ORDERS, "o1"), sliceOf(PAYMENTS, "p1")), changes = changes)
            fake.refusals = 1
            withFakes(endpoints = fake) { api ->
                val seen = mutableListOf<Set<String>>()
                val informer = Informer(slicesOf(ControlPlaneEndpointsClient(api)), 50.milliseconds) { items ->
                    seen += items.keys
                }
                informer.follow()
                informer.isSynced shouldBe false
                informer.follow()
                informer.isSynced shouldBe true
                fake.watchedAfter shouldBe FakeEndpoints.LISTED_VERSION
                seen shouldBe listOf(
                    setOf(ORDERS, PAYMENTS),
                    setOf(ORDERS, PAYMENTS, BILLING),
                    setOf(PAYMENTS, BILLING),
                )
                val running = launch { informer.run() }
                withTimeout(10.seconds) {
                    while (seen.size < SEEN_AFTER_RUN) delay(20.milliseconds)
                }
                running.cancel()
            }
        }

        test("reads a list in pages and follows it from the revision of the first") {
            val slices = listOf(sliceOf(ORDERS), sliceOf(PAYMENTS), sliceOf(BILLING))
            val fake = FakeEndpoints(slices = slices, changes = emptyList())
            fake.isPaged = true
            withFakes(endpoints = fake) { api ->
                val seen = mutableListOf<Set<String>>()
                val source = slicesOf(ControlPlaneEndpointsClient(api))
                val informer = Informer(source = source, pause = 50.milliseconds) { items -> seen += items.keys }
                informer.follow()
                seen shouldBe listOf(setOf(ORDERS, PAYMENTS, BILLING))
                fake.watchedAfter shouldBe FakeEndpoints.LISTED_VERSION
            }
        }

        test("tells once why a list failed, until it was read") {
            val fake = FakeEndpoints(slices = listOf(sliceOf(ORDERS)), changes = emptyList())
            fake.refusals = 2
            withFakes(endpoints = fake) { api ->
                val told = mutableListOf<String>()
                val source = slicesOf(ControlPlaneEndpointsClient(api))
                val informer = Informer(source = source, pause = 50.milliseconds, unread = told::add) { }
                repeat(times = 3) { informer.follow() }
                told shouldBe listOf("ServiceUnavailable")
                informer.isSynced shouldBe true
            }
        }

        test("keeps running when its source fails") {
            val calls = MutableStateFlow(0)
            val source = Source<String>(list = {
                calls.value += 1
                error("unreachable")
            }, watch = { flow { } })
            val informer = Informer(source, 10.milliseconds) { }
            val running = launch { informer.run() }
            withTimeout(10.seconds) { calls.first { count -> count >= 2 } }
            running.cancel()
            informer.isSynced shouldBe false
        }
    }

    context("an informer whose watch ends") {
        test("resumes after the last change it saw when the stream broke, and lists again only once it is lost") {
            val lists = mutableListOf<Unit>()
            val watches = mutableListOf<Long>()
            val source = Source(list = {
                lists += Unit
                Listing(items = mapOf(ORDERS to LISTED), version = LISTED_REVISION)
            }, watch = { after ->
                watches += after
                flow {
                    if (watches.size == 1) {
                        emit(Seen.Put(name = PAYMENTS, resource = CHANGED, revision = CHANGED_REVISION))
                        error("the stream broke")
                    }
                    emit(Seen.Lost)
                }
            })
            val seen = mutableListOf<Map<String, String>>()
            val informer = Informer(source, 10.milliseconds) { items -> seen += items }
            val running = launch { informer.run() }
            withTimeout(10.seconds) {
                while (lists.size < 2) delay(10.milliseconds)
            }
            running.cancel()
            watches.take(n = 3) shouldBe listOf(LISTED_REVISION, CHANGED_REVISION, LISTED_REVISION)
            seen[1] shouldBe mapOf(ORDERS to LISTED, PAYMENTS to CHANGED)
            revisionOf(Seen.Deleted(name = ORDERS, revision = CHANGED_REVISION)) shouldBe CHANGED_REVISION
            val bookmark = seenOf<String>(
                type = ControlPlaneEventType.BOOKMARK,
                name = null,
                resource = null,
                revision = CHANGED_REVISION,
            )
            revisionOf(bookmark) shouldBe CHANGED_REVISION
            appliedOf(mapOf(ORDERS to LISTED), bookmark) shouldBe mapOf(ORDERS to LISTED)
            revisionOf(Seen.Lost) shouldBe null
        }
    }

    context("an informer of the client whose watch ends without a cancellation") {
        test("resumes after the last change once the connection broke, and reads no list again") {
            val changes = listOf(eventOf(ControlPlaneEventType.PUT, BILLING, sliceOf(BILLING, "b1")))
            val fake = FakeEndpoints(slices = listOf(sliceOf(ORDERS, "o1")), changes = changes)
            fake.isBreaking = true
            withFakes(endpoints = fake) { api ->
                val informer = Informer(slicesOf(ControlPlaneEndpointsClient(api)), 50.milliseconds) { }
                informer.follow()
                fake.watchedAfter shouldBe FakeEndpoints.LISTED_VERSION
                informer.follow()
                fake.watchedAfter shouldBe WATCHED_REVISION
                fake.lists shouldBe 1
            }
        }

        test("waits as long as a refusal asks before it resumes, and reads no list again") {
            val fake = FakeEndpoints(slices = listOf(sliceOf(ORDERS, "o1")), changes = emptyList())
            fake.watchesToRefuse = 1
            withFakes(endpoints = fake) { api ->
                val pause = 50.milliseconds
                val informer = Informer(slicesOf(ControlPlaneEndpointsClient(api)), pause) { }
                informer.follow()
                (informer.rest() >= FakeEndpoints.RETRY_AFTER_SECONDS.seconds) shouldBe true
                (informer.rest() < FakeEndpoints.RETRY_AFTER_SECONDS.seconds) shouldBe true
                informer.follow()
                fake.watchedAfter shouldBe FakeEndpoints.LISTED_VERSION
                fake.lists shouldBe 1
            }
        }

        test("spreads its pauses and bounds what a refusal may ask") {
            val informer = Informer<String>(Source(list = { Unread("") }, watch = { flow { } }), old) { }
            val pauses = List(size = 50) { informer.rest() }
            (pauses.distinct().size > 1) shouldBe true
            pauses.forEach { pause ->
                (pause >= old / 2) shouldBe true
                (pause <= old * 2) shouldBe true
            }
            retryAfterOf(headersOf(mapOf("Retry-After" to listOf("100000")))) shouldBe 5.minutes
            retryAfterOf(headersOf(mapOf("Retry-After" to listOf("tomorrow")))) shouldBe Duration.ZERO
        }
    }

    context("the age of what an informer knows") {
        test("grows from the last answer of the control plane, also while no list can be read, and is a meter") {
            val time = TestTimeSource()
            val answers = ArrayDeque<Read<String>>()
            answers += Listing(items = mapOf(ORDERS to LISTED), version = LISTED_REVISION)
            answers += Unread("unreachable")
            val informer = Informer(
                source = Source(list = { answers.removeFirst() }, watch = { flow { emit(Seen.Lost) } }),
                pause = 1.milliseconds,
                timeSource = time,
            ) { }
            val meters = meterRegistry()
            meters.observeAges(mapOf(ORDERS to informer))
            informer.age shouldBe null
            informer.follow()
            time += old
            informer.follow()
            informer.age shouldBe old
            val families = meters.snapshot().families
            val family = families.first { found -> found.descriptor.name.value == "kortex.agent.state.age" }
            family.points.map { point -> (point as GaugePoint).value } shouldBe
                listOf(old.toDouble(DurationUnit.SECONDS))
        }
    }

    context("an informer whose watch falls silent") {
        test("opens another watch after the last change it saw, without listing again") {
            val lists = mutableListOf<Unit>()
            val watches = Channel<Long>(Channel.UNLIMITED)
            val source = Source(list = {
                lists += Unit
                Listing(items = mapOf(ORDERS to LISTED), version = LISTED_REVISION)
            }, watch = { after ->
                val _ = watches.trySend(after)
                flow {
                    emit(Seen.Bookmark(CHANGED_REVISION))
                    awaitCancellation()
                }
            })
            val informer = Informer(source = source, pause = 1.milliseconds, silence = 20.milliseconds) { }
            val running = launch { informer.run() }
            withTimeout(10.seconds) { List(size = 3) { watches.receive() } } shouldBe
                listOf(LISTED_REVISION, CHANGED_REVISION, CHANGED_REVISION)
            running.cancel()
            lists.size shouldBe 1
        }
    }

    context("an informer of the access policies") {
        test("lists after a refusal and follows the changes") {
            val changes = listOf(
                ControlPlaneAccessPolicyEvent(
                    type = ControlPlaneEventType.PUT,
                    resourceVersion = 4L,
                    name = "billing-to-orders",
                    resource = policyOf(target = ORDERS, source = BILLING),
                ),
            )
            val fake = FakeAccess(policies = listOf(policyOf(target = ORDERS, source = PAYMENTS)), changes = changes)
            fake.refusals = 1
            withFakes(access = fake) { api ->
                val seen = mutableListOf<Int>()
                val informer = Informer(policiesOf(ControlPlaneAccessClient(api)), 50.milliseconds) { items ->
                    seen += items.size
                }
                informer.follow()
                informer.follow()
                seen shouldBe listOf(1, 2)
            }
        }
    }

    context("the informer of the flags") {
        test("lists the flags again after a refusal and follows their changes") {
            val flag = ControlPlaneFlag(
                metadata = ControlPlaneMetadata(name = BILLING),
                service = ORDERS,
                flag = "new-checkout",
                rules = emptyList(),
            )
            val changes = listOf(
                ControlPlaneFlagEvent(
                    type = ControlPlaneEventType.PUT,
                    resourceVersion = 4L,
                    name = PAYMENTS,
                    resource = flag,
                ),
            )
            val fake = FakeFlags(flags = listOf(flag), changes = changes)
            fake.refusals = 1
            withFakes(flags = fake) { api ->
                val seen = mutableListOf<Int>()
                val informer = Informer(flagsOf(ControlPlaneFlagsClient(api)), 50.milliseconds) { items ->
                    seen += items.size
                }
                informer.follow()
                informer.follow()
                seen shouldBe listOf(1, 2)
            }
        }
    }

    context("an event of a watch") {
        test("puts a resource, deletes a name, and loses the watch otherwise") {
            val slice = sliceOf(ORDERS)
            (seenOf(ControlPlaneEventType.PUT, ORDERS, slice) as Seen.Put).resource shouldBe slice
            val deleted = seenOf<ControlPlaneEndpointSlice>(ControlPlaneEventType.DELETED, ORDERS, null)
            (deleted as Seen.Deleted).name shouldBe ORDERS
            seenOf<ControlPlaneEndpointSlice>(ControlPlaneEventType.PUT, ORDERS, null) shouldBe Seen.Lost
            seenOf(ControlPlaneEventType.CANCELLED, ORDERS, slice) shouldBe Seen.Lost
            seenOf(ControlPlaneEventType.PUT, null, slice) shouldBe Seen.Lost
            listOf(Seen.Lost, Seen.Ended(old)).forEach { ending ->
                appliedOf(mapOf(ORDERS to 1), ending) shouldBe mapOf(ORDERS to 1)
                revisionOf(ending) shouldBe null
            }
            seenOf<String, String>(
                StreamEvent.Malformed("broken"),
            ) { value -> Seen.Put(name = ORDERS, resource = value) } shouldBe Seen.Lost
        }
    }
})
