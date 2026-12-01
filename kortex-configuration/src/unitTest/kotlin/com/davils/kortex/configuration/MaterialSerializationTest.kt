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

package com.davils.kortex.configuration

import com.davils.kaml.serialization.yamlFormat
import com.davils.knot.configuration.core.secret.Secret
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlinx.serialization.SerializationException

private const val CHAIN: String = "chain.pem"
private const val KEY: String = "chain.key"
private const val ANCHOR: String = "ca.pem"
private const val SERVER: String = "etcd.internal"

private val format = yamlFormat { isDefaultEncoded = false }

class MaterialSerializationTest : FunSpec({
    context("an identity of a text") {
        test("takes its key from the chain unless it names one and needs a chain") {
            val sparse = format.decodeFromString(IdentityMaterial.serializer(), "certificates: $CHAIN")
            sparse shouldBe IdentityMaterial(certificates = CHAIN)
            val full = format.decodeFromString(
                IdentityMaterial.serializer(),
                "certificates: $CHAIN\nkey: $KEY\npassword: hidden",
            )
            full shouldBe IdentityMaterial(certificates = CHAIN, key = KEY, password = Secret("hidden"))
            format.encodeToString(IdentityMaterial.serializer(), sparse).trim() shouldBe "certificates: $CHAIN"
            format.encodeToString(IdentityMaterial.serializer(), full) shouldContain "key: $KEY"
            shouldThrow<SerializationException> { format.decodeFromString(IdentityMaterial.serializer(), "key: $KEY") }
            val unlocked = IdentityMaterial(certificates = CHAIN, password = Secret("hidden"))
            unlocked.key shouldBe CHAIN
            TlsMaterial(isHostnameVerified = false).isHostnameVerified shouldBe false
            TlsMaterial(serverName = SERVER).toString() shouldContain SERVER
        }
    }

    context("the TLS material of a text") {
        test("is empty when the text sets nothing and keeps every field it sets") {
            val empty = format.decodeFromString(TlsMaterial.serializer(), "{}")
            empty shouldBe TlsMaterial()
            val text = listOf(
                "identity:",
                "  certificates: $CHAIN",
                "anchors: [$ANCHOR]",
                "serverName: $SERVER",
                "verifyHostnames: false",
            )
            val full = format.decodeFromString(TlsMaterial.serializer(), text.joinToString(separator = "\n"))
            val expected = TlsMaterial(
                identity = IdentityMaterial(certificates = CHAIN),
                anchorNames = listOf(ANCHOR),
                serverName = SERVER,
                isHostnameVerified = false,
            )
            full shouldBe expected
            full.anchors shouldBe listOf(ANCHOR)
            format.encodeToString(TlsMaterial.serializer(), empty).trim() shouldBe "{}"
            format.encodeToString(TlsMaterial.serializer(), full) shouldContain "verifyHostnames: false"
        }
    }
})
