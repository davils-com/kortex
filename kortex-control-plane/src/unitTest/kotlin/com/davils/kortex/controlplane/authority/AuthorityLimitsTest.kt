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

package com.davils.kortex.controlplane.authority

import com.davils.kortex.controlplane.authority.fixture.rootOf
import com.davils.kortex.fixture.configuration.LimitCheck
import com.davils.kortex.fixture.configuration.MemoryMaterials
import io.kotest.core.spec.style.FunSpec

private const val CERTIFICATE: String = "authority/ca.pem"
private const val DESCRIPTION: String = "trustDomain: prod.example\ncertificate: $CERTIFICATE"

private fun anchorsOf(count: Int): String = List(count) { CERTIFICATE }.joinToString()

class AuthorityLimitsTest : FunSpec({
    context("the limits of the section authority") {
        test("are the same for the check and for the start") {
            val root = rootOf()
            val source = MemoryMaterials(root.crypto)
            source.certificate(name = CERTIFICATE, certificate = root.certificate)
            val limits = LimitCheck(
                section = AuthoritySection,
                serializer = AuthorityModel.serializer(),
                materials = source.materials(),
                builder = { AuthorityBuilder().apply { signer = root.signer } },
            )
            val accepted = listOf(
                "admins: ['spiffe://prod.example/service/operator']",
                "crlInterval: 30m\ncrlValidity: 31m",
                "bundleSequence: 0",
                "crlValidity: 30d",
                "anchors: [${anchorsOf(AuthorityBuilder.MAX_ANCHORS)}]",
            )
            accepted.forEach { line -> limits.accepts("$DESCRIPTION\n$line") }
            val refused = listOf(
                "admins: ['spiffe://other.example/service/operator']",
                "crlInterval: 30m\ncrlValidity: 30m",
                "bundleSequence: -1",
                "crlValidity: 31d",
                "anchors: [${anchorsOf(AuthorityBuilder.MAX_ANCHORS + 1)}]",
                "validity: 0s",
                "leadership: 61s",
            )
            refused.forEach { line -> limits.refuses("$DESCRIPTION\n$line") }
        }
    }
})
