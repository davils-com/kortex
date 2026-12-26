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

package com.davils.kortex.network.enrollment

import com.davils.konnect.core.port.Port
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.validation.violation.ViolationCode
import com.davils.kortex.fixture.pki.TestFederation
import com.davils.kortex.network.client.Clients
import com.davils.kortex.testing.withTestService
import com.davils.krypt.core.SecretText
import com.davils.krypt.core.algorithm.KeyType
import com.davils.krypt.primitive.Crypto
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

private const val TRUST_DOMAIN: String = "kortex.test"
private const val HANDED_OVER: String = "0011223344556677.handed"

private val paths: List<String> = listOf("hosts", "trustDomain", "anchors", "token")

private fun EnrollmentBuilder.refusals(): List<String> = validate().errors.map { violation ->
    violation.code shouldBe ViolationCodes.MISSING
    violation.path.toString()
}

class EnrollmentTest : FunSpec({
    context("the description of an enrollment") {
        test("needs the authority, the trust domain, the anchors and the token") {
            EnrollmentBuilder().refusals() shouldContainExactlyInAnyOrder paths
            val blank = EnrollmentBuilder()
            blank.port = Port(0)
            blank.service = " "
            blank.refusals() shouldContainExactlyInAnyOrder paths + listOf("port", "service")
        }

        test("asks at most as many hosts as it is allowed to") {
            val root = TestFederation.create()

            fun described(count: Int): List<ViolationCode> {
                val builder = EnrollmentBuilder()
                builder.hosts = List(count) { index -> "authority-$index" }
                builder.trustDomain = TRUST_DOMAIN
                builder.anchors = listOf(root.certificate)
                builder.token = SecretText.of(HANDED_OVER)
                return builder.validate().errors.map { violation -> violation.code }
            }
            described(EnrollmentBuilder.MAX_HOSTS) shouldBe emptyList()
            described(EnrollmentBuilder.MAX_HOSTS + 1) shouldBe listOf(ViolationCodes.OUT_OF_RANGE)
        }

        test("asks no host that is more than a host") {
            val root = TestFederation.create()
            val builder = EnrollmentBuilder()
            builder.hosts = listOf("authority", "user@authority")
            builder.trustDomain = TRUST_DOMAIN
            builder.anchors = listOf(root.certificate)
            builder.token = SecretText.of(HANDED_OVER)
            builder.refusals() shouldBe listOf("hosts")
        }

        test("refuses a type of key TLS has no signature scheme for") {
            val root = TestFederation.create()
            KeyType.entries.forEach { type ->
                val builder = EnrollmentBuilder()
                builder.hosts = listOf("authority")
                builder.trustDomain = TRUST_DOMAIN
                builder.anchors = listOf(root.certificate)
                builder.token = SecretText.of(HANDED_OVER)
                builder.keyType = type
                val codes = builder.validate().errors.map { violation -> violation.code }
                val refused = listOf(ViolationCodes.INVALID_KEY_TYPE)
                codes shouldBe refused.filter { type !in MeshKeyTypes.allowed }
            }
        }

        test("hands out what it describes, never its token in its text, and refuses every change once evaluated") {
            val root = TestFederation.create()
            val builder = EnrollmentBuilder()
            builder.hosts = listOf("authority.local")
            builder.trustDomain = TRUST_DOMAIN
            builder.anchors = listOf(root.certificate)
            builder.token = SecretText.of(HANDED_OVER)
            builder.keyType = KeyType.P256
            builder.token?.length shouldBe HANDED_OVER.length
            val configuration = builder.build()
            listOf(
                configuration.port,
                configuration.service,
            ) shouldBe listOf(EnrollmentBuilder.DEFAULT_PORT, EnrollmentBuilder.DEFAULT_SERVICE)
            configuration.keyType shouldBe KeyType.P256
            configuration.toString() shouldContain "authority.local"
            configuration.toString() shouldNotContain HANDED_OVER
            shouldThrow<IllegalStateException> { builder.hosts = emptyList() }
            shouldThrow<IllegalStateException> { builder.port = Port(1) }
            shouldThrow<IllegalStateException> { builder.service = "" }
            shouldThrow<IllegalStateException> { builder.trustDomain = "" }
            shouldThrow<IllegalStateException> { builder.anchors = emptyList() }
            shouldThrow<IllegalStateException> { builder.token = null }
            shouldThrow<IllegalStateException> { builder.keyType = KeyType.P256 }
        }
    }

    context("a renewal over the mesh") {
        test("refuses a type of key TLS has no signature scheme for before it asks the authority") {
            val refused = KeyType.entries.first { type -> type !in MeshKeyTypes.allowed }
            withTestService(configure = { kaddon { install(Clients) } }) { tested ->
                val clients = checkNotNull(tested.addon(Clients))
                shouldThrow<IllegalArgumentException> { renew(clients = clients, crypto = Crypto(), keyType = refused) }
                clients.toString() shouldBe "ServiceClients([])"
            }
        }
    }

    context("an enrollment that was never validated") {
        test("hands out none of the parts it lacks") {
            val enrollment = EnrollmentConfiguration(
                hosts = listOf("h"),
                port = Port(1),
                service = "s",
                trustDomain = null,
                anchors = emptyList(),
                token = null,
                keyType = KeyType.P256,
            )
            shouldThrow<IllegalStateException> { enrollment.tokenOrThrow() }
            shouldThrow<IllegalStateException> { enrollment.trustDomainOrThrow() }
            enrollment.toString() shouldBe "EnrollmentConfiguration([h]:1, s, )"
        }
    }

    context("the failures of an enrollment") {
        test("name themselves") {
            val failures = listOf(
                EnrollmentFailure.Refused,
                EnrollmentFailure.Denied,
                EnrollmentFailure.Unreachable,
                EnrollmentFailure.Unavailable,
                EnrollmentFailure.Malformed,
                EnrollmentFailure.Unusable,
            )
            failures.map(EnrollmentFailure::toString) shouldBe
                listOf("Refused", "Denied", "Unreachable", "Unavailable", "Malformed", "Unusable")
        }
    }
})
