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
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

private val pause = 20.milliseconds
private val outage = 100.milliseconds

class RecordingTest : FunSpec({
    context("the recording of the certificates issued before the authority ran") {
        test("tries again until etcd takes writes, and records each certificate once") {
            val root = rootOf()
            withMemoryEtcd { etcd ->
                etcd.withClient { broken ->
                    coroutineScope {
                        val repository = EtcdRepository(client = broken, crypto = root.crypto)
                        broken.isBroken = true
                        val recording = launch {
                            Recording(
                                repository = repository,
                                pause = pause,
                            ).run(listOf(root.certificate))
                        }
                        delay(outage)
                        recording.isCompleted shouldBe false
                        broken.isBroken = false
                        recording.join()
                        repository.find(root.certificate.serialNumber) shouldBe root.certificate
                        repository.record(root.certificate) shouldBe false
                    }
                }
            }
        }
    }
})
