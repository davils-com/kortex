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

package com.davils.kortex.controlplane.authority.internal.state

import com.davils.kortex.controlplane.authority.fixture.rootOf
import com.davils.kortex.fixture.etcd.withClient
import com.davils.kortex.fixture.etcd.withMemoryEtcd
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private val pause = 20.milliseconds

private const val OUTAGE_PAUSES: Int = 5

class JournaledRepositoryTest : FunSpec({
    context("a record while etcd is down") {
        test("is kept in the journal and written once etcd takes writes again") {
            val root = rootOf()
            withMemoryEtcd { etcd ->
                etcd.withClient { broken ->
                    coroutineScope {
                        val inner = EtcdRepository(client = broken, crypto = root.crypto)
                        val journaled = JournaledRepository(inner = inner, pause = pause)
                        val flushing = launch { journaled.flush() }
                        broken.isBroken = true
                        journaled.record(root.certificate) shouldBe true
                        delay(pause * OUTAGE_PAUSES)
                        broken.isBroken = false
                        withTimeout(20.seconds) {
                            while (inner.find(root.certificate.serialNumber) == null) delay(pause)
                        }
                        journaled.find(root.certificate.serialNumber) shouldBe root.certificate
                        journaled.record(root.certificate) shouldBe false
                        flushing.cancelAndJoin()
                    }
                }
            }
        }

        test("is refused once the journal is full") {
            val root = rootOf()
            withMemoryEtcd { etcd ->
                etcd.withClient { broken ->
                    val journaled = JournaledRepository(
                        inner = EtcdRepository(client = broken, crypto = root.crypto),
                        pause = pause,
                        capacity = 1,
                    )
                    broken.isBroken = true
                    journaled.record(root.certificate) shouldBe true
                    journaled.record(root.certificate) shouldBe false
                    broken.isBroken = false
                    journaled.revocations() shouldBe emptyList()
                }
            }
        }
    }
})
