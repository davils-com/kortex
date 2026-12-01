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

package com.davils.kortex.plugin.kron.internal

import com.davils.kortex.core.coordination.Fence
import com.davils.kortex.plugin.kron.fixture.FakeCoordination
import com.davils.kron.core.JobId
import com.davils.kron.core.JobOutcome
import com.davils.kron.core.JobRecord
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.time.Instant

private const val LEASE: String = "kron.default.jobs"
private const val FINGERPRINT: String = "every:PT1S"
private const val EPOCH_SECONDS: Long = 1_700_000_000L

private val coordinated: JobId = JobId("coordinated")
private val local: JobId = JobId("local")
private val at: Instant = Instant.fromEpochSeconds(EPOCH_SECONDS)

class StoreTest : FunSpec({
    context("the records of coordinated jobs") {
        test("are kept only by the leader, read for coordinated jobs only and survive a round trip") {
            val fake = FakeCoordination()
            val fence = MutableStateFlow<Fence?>(null)
            val store = CoordinatedJobStore(
                coordination = fake,
                lease = LEASE,
                fence = fence,
                coordinated = setOf(coordinated),
            )
            val full = JobRecord(
                id = coordinated,
                fingerprint = FINGERPRINT,
                lastFiredAt = at,
                nextFireAt = at,
                lastOutcome = JobOutcome.Succeeded,
            )
            store.save(full)
            fake.records.isEmpty() shouldBe true
            fence.value = Fence(1L)
            store.save(JobRecord(id = local, fingerprint = FINGERPRINT))
            fake.records.isEmpty() shouldBe true
            store.save(full)
            val loaded = store.load(coordinated)
            loaded?.lastFiredAt shouldBe at
            loaded?.lastOutcome shouldBe JobOutcome.Succeeded
            store.load(local) shouldBe null
            fake.records["local.record"] = Records.encode(JobRecord(id = local, fingerprint = FINGERPRINT))
            store.load(local) shouldBe null
            fake.records.remove("local.record")
            store.remove(local)
            fake.records.size shouldBe 1
            store.remove(coordinated)
            store.load(coordinated) shouldBe null
            fence.value = null
            store.remove(coordinated)
            fence.value = Fence(1L)
            store.save(JobRecord(id = coordinated, fingerprint = FINGERPRINT))
            store.load(coordinated)?.lastFiredAt shouldBe null
            fake.isLoadFailing = true
            store.load(coordinated) shouldBe null
        }

        test("are unreadable when their text is broken") {
            Records.decode(coordinated, "not json") shouldBe null
            Records.decode(coordinated, """{"fingerprint":"f","lastFiredAt":"yesterday"}""") shouldBe null
            Records.decode(coordinated, """{"fingerprint":"f","lastOutcome":"Unknown"}""") shouldBe null
            Records.decode(coordinated, """{"fingerprint":"f"}""")?.nextFireAt shouldBe null
            Records.decode(coordinated, """{"lastOutcome":"Succeeded"}""") shouldBe null
            Records.decode(coordinated, "[]") shouldBe null
        }
    }
})
