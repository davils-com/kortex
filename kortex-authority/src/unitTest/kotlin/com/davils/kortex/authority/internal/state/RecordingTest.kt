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

package com.davils.kortex.authority.internal.state

import com.davils.kortex.authority.fixture.Broken
import com.davils.kortex.authority.fixture.rootOf
import com.davils.kortex.store.Store
import com.davils.kortex.testing.withTestService
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

private val pause = 20.milliseconds
private val outage = 100.milliseconds

class RecordingTest : FunSpec({
    context("the recording of the certificates issued before the store") {
        test("tries again until the store takes writes, and records each certificate once") {
            val root = rootOf()
            withTestService(configure = { install(Store) { } }) { tested ->
                val broken = Broken(checkNotNull(tested.plugin(Store)).client)
                val repository = StoreRepository(client = broken, crypto = root.crypto)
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
})
