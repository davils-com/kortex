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

package com.davils.kortex.controlplane.etcd

import com.davils.kaml.serialization.yamlFormat
import com.davils.knot.environment.environment
import com.davils.konfig.core.resolve.Resolution
import com.davils.konfig.core.secret.Secret
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.core.configuration.Configured
import com.davils.kortex.core.configuration.SectionFailure
import com.davils.kortex.core.configuration.install
import com.davils.kortex.fixture.configuration.MemoryMaterials
import com.davils.kortex.fixture.configuration.resolutionOf
import com.davils.kortex.fixture.configuration.valueOf
import com.davils.kortex.fixture.configuration.yamlOf
import com.davils.kortex.fixture.etcd.MemoryEtcd
import com.davils.kortex.fixture.etcd.memoryEtcd
import com.davils.kortex.fixture.pki.TestPki
import com.davils.kortex.testing.withTestService
import com.davils.kvant.core.endpoint.Endpoint
import com.davils.kvant.core.etcdClient
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlin.time.Duration.Companion.seconds

private const val CHAIN: String = "etcd/client.pem"
private const val KEY: String = "etcd/client.key"
private const val ANCHOR: String = "etcd/ca.pem"
private const val MEMBER: String = "https://etcd-0.internal:2379"
private const val USER: String = "kortex"
private const val PHRASE: String = "phrase-for-tests"
private const val TLS_LINE: String = "tls:"
private const val IDENTITY_LINE: String = "  identity:"
private const val CHAIN_LINE: String = "    certificates: $CHAIN"
private const val KEY_LINE: String = "    key: $KEY"
private const val ANCHORS_LINE: String = "  anchors: [$ANCHOR]"
private const val MEMBERS_LINE: String = "endpoints: [$MEMBER]"
private const val USER_LINE: String = "user: $USER"
private const val SERVER_LINE: String = "  serverName: ${TestPki.HOST}"
private const val IDLE_LINE: String = "connectOnStart: false"

private val format = yamlFormat { isDefaultEncoded = false }

private val defaults = yamlFormat { isDefaultEncoded = true }

private val idle = EtcdConnector { scope, blocking, configure ->
    etcdClient(scope = scope, blocking = blocking, configure = configure)
}

private suspend fun materialsOf(pki: TestPki): MemoryMaterials {
    val source = MemoryMaterials()
    source.identity(certificates = CHAIN, key = KEY, identity = pki.server(MemoryEtcd.CLIENT))
    source.anchor(name = ANCHOR, anchor = pki.anchor)
    return source
}

private fun endpointsOf(etcd: MemoryEtcd): String =
    etcd.members.joinToString(prefix = "endpoints: [", postfix = "]") { member -> member.endpoint.toString() }

private fun Outcome<Configured<EtcdBuilder>, SectionFailure>.configured(): Configured<EtcdBuilder> =
    shouldBeInstanceOf<Outcome.Success<Configured<EtcdBuilder>>>().value

class EtcdSectionTest : FunSpec({
    context("the section etcd") {
        test("configures the client of a service with the members, the key material and the timeouts of the text") {
            val pki = TestPki.create()
            val text = yamlOf(
                MEMBERS_LINE,
                TLS_LINE,
                IDENTITY_LINE,
                CHAIN_LINE,
                KEY_LINE,
                ANCHORS_LINE,
                SERVER_LINE,
                "timeouts:",
                "  call: 5s",
                "  attempt: 1s",
                IDLE_LINE,
            )
            val model = EtcdSection.definition.valueOf(text)
            model.timeouts.connect shouldBe EtcdTimeouts().connect
            val configured = EtcdSection.prepare(model, materialsOf(pki).materials()).configured()
            val described = withTestService(configure = {
                kaddon {
                    install(Etcd, configured) { connector = idle }
                }
            }) { tested -> checkNotNull(tested.addon(Etcd)).configuration }
            described.discovery.endpoints shouldBe listOf(Endpoint.parse(MEMBER))
            described.timeouts.call shouldBe 5.seconds
            described.timeouts.attempt shouldBe 1.seconds
            val tls = checkNotNull(described.tls).context
            tls.configuration.identities.size shouldBe 1
            tls.configuration.applicationProtocols shouldBe listOf("h2")
        }

        test("authenticates by a password from a secret reference and shows it nowhere") {
            val pki = TestPki.create()
            memoryEtcd(pki = pki).use { etcd ->
                val text = yamlOf(
                    endpointsOf(etcd),
                    TLS_LINE,
                    ANCHORS_LINE,
                    SERVER_LINE,
                    USER_LINE,
                    "password: \${env:ETCD_PASSWORD}",
                    IDLE_LINE,
                )
                val variables = environment { variable(name = "ETCD_PASSWORD", value = PHRASE) }
                val model = EtcdSection.definition.valueOf(text, variables)
                model.isConnectedOnStart shouldBe false
                model.toString() shouldNotContain PHRASE
                val configured = EtcdSection.prepare(model, materialsOf(pki).materials()).configured()
                val builder = EtcdBuilder()
                configured.applyTo(builder)
                builder.connector = etcd.connector
                val built = builder.build()
                built.toString() shouldBe "EtcdConfiguration(authentication=Password, indicator=etcd, impact=Critical)"
                built.isConnectedOnStart shouldBe false
            }
        }

        test("authenticates by the certificate when it names a user without a password") {
            val pki = TestPki.create()
            val text = yamlOf(MEMBERS_LINE, TLS_LINE, IDENTITY_LINE, CHAIN_LINE, KEY_LINE, ANCHORS_LINE, USER_LINE)
            val model = EtcdSection.definition.valueOf(text)
            val configured = EtcdSection.prepare(model, materialsOf(pki).materials()).configured()
            val builder = EtcdBuilder()
            configured.applyTo(builder)
            builder.build().toString() shouldBe
                "EtcdConfiguration(authentication=Certificate, indicator=etcd, impact=Critical)"
        }

        test("refuses a section without members and a password without a user") {
            val text = yamlOf("endpoints: [not a url]", "password: hidden")
            val rejected = EtcdSection.definition.resolutionOf(text).shouldBeInstanceOf<Resolution.Rejected>()
            val errors = rejected.diagnostics.filter { diagnostic -> diagnostic.isError }
            errors.map { diagnostic -> diagnostic.code } shouldContainExactlyInAnyOrder listOf(
                ViolationCodes.INVALID_ENDPOINT,
                ViolationCodes.MISSING_USER,
            )
        }

        test("reports missing key material at the place of the material") {
            val pki = TestPki.create()
            val text = yamlOf(MEMBERS_LINE, TLS_LINE, IDENTITY_LINE, CHAIN_LINE, KEY_LINE)
            val model = EtcdSection.definition.valueOf(text)
            val source = materialsOf(pki)
            source.remove(KEY)
            val failure = EtcdSection.prepare(model, source.materials())
            val problems = failure.shouldBeInstanceOf<Outcome.Failure<SectionFailure>>().failure.problems
            problems.map { problem -> problem.at } shouldBe listOf("/tls/identity")
        }
    }

    context("the model of the section") {
        test("is read with every field left out and with every field set") {
            val missing = EtcdSection.definition.resolutionOf(IDLE_LINE).shouldBeInstanceOf<Resolution.Rejected>()
            missing.diagnostics.map { diagnostic -> diagnostic.code } shouldBe
                listOf(ViolationCodes.MISSING_ENDPOINTS, ViolationCodes.TLS_MISMATCH)
            val empty = format.decodeFromString(EtcdModel.serializer(), "{}")
            empty shouldBe EtcdModel()
            empty.endpoints shouldBe emptyList()
            val full = yamlOf(
                MEMBERS_LINE,
                TLS_LINE,
                ANCHORS_LINE,
                USER_LINE,
                "password: $PHRASE",
                "timeouts: {connect: 1s, call: 2s, attempt: 500ms, streamProbe: 3s}",
                IDLE_LINE,
            )
            val model = format.decodeFromString(EtcdModel.serializer(), full)
            val timeouts = EtcdTimeouts(
                connect = 1.seconds,
                call = 2.seconds,
                attempt = 0.5.seconds,
                streamProbe = 3.seconds,
            )
            model.timeouts shouldBe timeouts
            model shouldBe EtcdModel(
                endpointUrls = listOf(MEMBER),
                tls = model.tls,
                user = USER,
                password = Secret(PHRASE),
                timeouts = timeouts,
                isConnectedOnStart = false,
            )
            model.hashCode() shouldBe model.hashCode()
            model shouldNotBe empty
            model shouldNotBe USER
            timeouts.hashCode() shouldBe timeouts.hashCode()
            timeouts shouldNotBe USER
            timeouts.toString() shouldBe "EtcdTimeouts(connect=1s, call=2s, attempt=500ms, streamProbe=3s)"
            empty.toString() shouldBe "EtcdModel(endpoints=[], authentication=Certificate, " +
                "timeouts=${EtcdTimeouts()}, isConnectedOnStart=true)"
            format.encodeToString(EtcdModel.serializer(), empty).trim() shouldBe "{}"
            format.decodeFromString(EtcdTimeouts.serializer(), "{}") shouldBe EtcdTimeouts()
            listOf(EtcdTimeouts().call, EtcdTimeouts().attempt) shouldBe listOf(5.seconds, 2.seconds)
            format.decodeFromString(EtcdTimeouts.serializer(), "call: 2s") shouldBe EtcdTimeouts(call = 2.seconds)
            EtcdModel(endpointUrls = listOf(MEMBER)).endpoints shouldBe listOf(MEMBER)
            val partly = EtcdTimeouts(call = 2.seconds)
            format.encodeToString(EtcdTimeouts.serializer(), partly).trim() shouldBe "call: 2s"
            val everything = defaults.encodeToString(EtcdModel.serializer(), EtcdModel(timeouts = partly))
            everything shouldContain "connectOnStart: true"
            everything shouldContain "streamProbe: 10s"
            format.encodeToString(EtcdModel.serializer(), model) shouldNotContain "Certificate"
        }
    }
})
