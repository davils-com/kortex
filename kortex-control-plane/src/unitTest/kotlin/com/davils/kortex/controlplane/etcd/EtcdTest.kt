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

package com.davils.kortex.controlplane.etcd

import com.davils.kaddon.core.addon.createAddon
import com.davils.kollect.core.health.HealthStatus
import com.davils.kollect.core.health.Impact
import com.davils.kontinuity.core.backoff.fixed
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.validation.violation.ViolationCode
import com.davils.kortex.controlplane.fixture.Logs
import com.davils.kortex.controlplane.fixture.loggingOf
import com.davils.kortex.core.extension.serviceExtensions
import com.davils.kortex.core.health.IndicatorContribution
import com.davils.kortex.fixture.etcd.MemoryEtcd
import com.davils.kortex.fixture.etcd.memory
import com.davils.kortex.fixture.etcd.withMemoryEtcd
import com.davils.kortex.fixture.pki.TestPki
import com.davils.kortex.testing.withTestService
import com.davils.krypt.core.SecretText
import com.davils.krypt.tls.TlsContext
import com.davils.krypt.tls.TlsRole
import com.davils.krypt.tls.peer.SpiffeAuthorizer
import com.davils.kvant.core.failure.ServerError
import com.davils.kvant.core.failure.attempt
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.encodeToByteString
import kotlin.time.Duration.Companion.seconds

private val Indicators = createAddon<List<IndicatorContribution>>(id = "com.acme.indicators") {
    val extensions = serviceExtensions()
    start { extensions.get().healthIndicators }
}

private const val TLS_CONTEXT: String = "tlsContext"
private const val USER: String = "kortex"
private const val PHRASE: String = "phrase-for-tests"
private const val H2: String = "h2"

private fun refusalsOf(configure: EtcdBuilder.() -> Unit): List<Pair<String, ViolationCode>> {
    val builder = EtcdBuilder()
    builder.configure()
    return builder.validate().errors.map { violation -> violation.path.toString() to violation.code }
}

private fun TestPki.withH2(role: TlsRole, isHostnameVerified: Boolean = true): TlsContext = context(role) {
    applicationProtocols = listOf(H2)
    this.isHostnameVerified = isHostnameVerified
}

class EtcdTest : FunSpec({
    context("the description") {
        test("needs one client, a TLS context and an indicator kollect accepts") {
            refusalsOf {
                indicator = "Bad-Name"
                probe = ""
            } shouldContainExactlyInAnyOrder listOf(
                "probe" to ViolationCodes.INVALID_PROBE,
                "client" to ViolationCodes.MISSING_CLIENT,
                TLS_CONTEXT to ViolationCodes.TLS_REQUIRED,
                "indicator" to ViolationCodes.INVALID_NAME,
            )
            val pki = TestPki.create()
            val tls = MemoryEtcd.clientContext(pki)
            refusalsOf {
                this.tls = tls
                client { }
                client { }
                client { }
            } shouldContainExactlyInAnyOrder listOf("client" to ViolationCode.DUPLICATE)
            EtcdBuilder().tls shouldBe null
            val authorized = pki.context(TlsRole.Client, identity = pki.server(MemoryEtcd.CLIENT)) {
                applicationProtocols = listOf(H2)
                isHostnameVerified = false
                authorizer = SpiffeAuthorizer.trustDomains(pki.bundles, pki.trustDomain)
            }
            refusalsOf {
                this.tls = authorized
                client { }
            } shouldBe emptyList()
            val certified = EtcdBuilder()
            certified.tls = authorized
            certified.client { }
            certified.build().toString() shouldBe
                "EtcdConfiguration(authentication=Certificate, indicator=etcd, impact=Critical)"
        }

        test("refuses a TLS context that does not fit a client of etcd") {
            val pki = TestPki.create()
            val serverIdentity = pki.server()
            val protocols = listOf(H2)
            val server = pki.context(TlsRole.Server, identity = serverIdentity) { applicationProtocols = protocols }
            val serverRefusals = refusalsOf {
                tls = server
                client { }
            }
            serverRefusals.map { refusal -> refusal.second }.toSet() shouldBe setOf(ViolationCodes.TLS_MISMATCH)
            val system = pki.context(TlsRole.Client, isSystemIncluded = true) { applicationProtocols = listOf(H2) }
            refusalsOf {
                tls = system
                client { }
            } shouldContainExactlyInAnyOrder listOf(
                TLS_CONTEXT to ViolationCodes.TLS_MISMATCH,
                TLS_CONTEXT to ViolationCodes.TLS_MISMATCH,
            )
            val withoutH2 = pki.context(TlsRole.Client, identity = pki.server(MemoryEtcd.CLIENT))
            refusalsOf {
                tls = withoutH2
                client { }
            } shouldContainExactlyInAnyOrder listOf(TLS_CONTEXT to ViolationCodes.TLS_MISMATCH)
        }

        test("asks for verified host names when a password is sent and for no identity then") {
            val pki = TestPki.create()
            val unverified = pki.withH2(TlsRole.Client, isHostnameVerified = false)
            refusalsOf {
                tls = unverified
                password(USER, SecretText.of(PHRASE))
                client { }
            } shouldContainExactlyInAnyOrder listOf(
                TLS_CONTEXT to ViolationCodes.TLS_MISMATCH,
                TLS_CONTEXT to ViolationCodes.TLS_MISMATCH,
            )
            val verified = pki.withH2(TlsRole.Client)
            refusalsOf {
                tls = verified
                password(USER, SecretText.of(PHRASE))
                client { }
            } shouldBe emptyList()
            refusalsOf {
                tls = verified
                password(USER, SecretText.of(PHRASE))
                certificate()
                client { }
            } shouldContainExactlyInAnyOrder listOf(TLS_CONTEXT to ViolationCodes.TLS_MISMATCH)
        }

        test("starts from defaults that connect on start, are critical and name no secret") {
            val pki = TestPki.create()
            val builder = EtcdBuilder()
            builder.isConnectedOnStart shouldBe true
            builder.impact = Impact.Degrading
            builder.tls = pki.withH2(TlsRole.Client)
            builder.password(USER, SecretText.of(PHRASE))
            builder.client { }
            val configuration = builder.build()
            configuration.indicator shouldBe EtcdBuilder.DEFAULT_INDICATOR
            configuration.toString() shouldBe
                "EtcdConfiguration(authentication=Password, indicator=etcd, impact=Degrading)"
        }

        @OptIn(DavilsInternal::class)
        test("hands out its description and its context only when it is valid") {
            val configuration = EtcdConfiguration(
                client = null,
                isDescribedTwice = false,
                tlsContext = null,
                authentication = com.davils.kvant.core.security.Authentication.Certificate,
                isConnectedOnStart = false,
                probe = EtcdBuilder.DEFAULT_PROBE,
                indicator = EtcdBuilder.DEFAULT_INDICATOR,
                impact = Impact.Critical,
                connector = EtcdConnector.Network,
            )
            shouldThrow<IllegalStateException> { configuration.description }
            shouldThrow<IllegalStateException> { configuration.tls }
        }
    }

    context("a service with etcd") {
        test("reaches etcd, contributes its indicator and releases the client when it stops") {
            withMemoryEtcd { etcd ->
                val key = "/kortex/test".encodeToByteString()
                val client = withTestService(configure = {
                    kaddon {
                        install(Etcd) { memory(etcd) }
                        install(Indicators)
                    }
                }) { tested ->
                    val contributions = checkNotNull(tested.addon(Indicators))
                    contributions.map { contribution -> contribution.name } shouldBe listOf("etcd")
                    contributions
                        .single()
                        .indicator
                        .check()
                        .status shouldBe HealthStatus.Up
                    val client = checkNotNull(tested.addon(Etcd))
                    client.kv.put(key, "value".encodeToByteString())
                    client.kv
                        .get(key)
                        .kvs
                        .single()
                        .value shouldBe "value".encodeToByteString()
                    client
                }
                client.isClosed shouldBe true
            }
        }

        test("keeps the breaker of a member open for seconds and not for the minute of kontinuity") {
            withMemoryEtcd { etcd ->
                withTestService(configure = { kaddon { install(Etcd) { memory(etcd) } } }) { tested ->
                    val client = checkNotNull(tested.addon(Etcd))
                    val breaker = client.configuration.resilience.circuitBreaker
                    breaker?.waitInOpenState shouldBe fixed(5.seconds)
                }
            }
        }

        test("starts without etcd when it is told not to reach it on start") {
            withMemoryEtcd { etcd ->
                etcd.members.forEach { member -> member.down() }
                val client = withTestService(configure = {
                    kaddon {
                        install(Etcd) {
                            memory(etcd)
                            isConnectedOnStart = false
                        }
                    }
                }) { tested -> checkNotNull(tested.addon(Etcd)) }
                client.isClosed shouldBe true
            }
        }

        test("starts while etcd has an alarm and serves reads") {
            withMemoryEtcd { etcd ->
                etcd.faults.raiseNoSpace()
                withTestService(configure = { kaddon { install(Etcd) { memory(etcd) } } }) { tested ->
                    val client = checkNotNull(tested.addon(Etcd))
                    client.kv.get("/kortex/test".encodeToByteString()).kvs shouldBe emptyList()
                }
            }
        }

        test("fails the start when it cannot reach etcd") {
            withMemoryEtcd { etcd ->
                etcd.members.forEach { member -> member.down() }
                shouldThrow<IllegalStateException> {
                    withTestService(configure = { kaddon { install(Etcd) { memory(etcd) } } }) { }
                }
            }
        }

        test("fails the start when etcd does not let the service read its probe, and says why in the log") {
            withMemoryEtcd { etcd ->
                etcd.faults.fail(ServerError.PERMISSION_DENIED, times = 1, method = "etcdserverpb.KV/Range")
                val logs = Logs()
                shouldThrow<IllegalStateException> {
                    withTestService(configure = {
                        kaddon {
                            install(loggingOf(logs))
                            install(Etcd) { memory(etcd) }
                        }
                    }) { }
                }
                val told = logs.entries.single { (_, message) -> message.startsWith("The addon cannot start") }
                told.second shouldContain "etcd could not be reached or refused the service"
                told.second shouldContain "PERMISSION_DENIED"
            }
        }

        test("hands kvant the logger of the service, so that a write with an unknown outcome is logged") {
            withMemoryEtcd { etcd ->
                val logs = Logs()
                withTestService(configure = {
                    kaddon {
                        install(loggingOf(logs))
                        install(Etcd) { memory(etcd) }
                    }
                }) { tested ->
                    val client = checkNotNull(tested.addon(Etcd))
                    etcd.members.forEach { member -> member.down() }
                    val probe = EtcdBuilder.DEFAULT_PROBE.encodeToByteString()
                    val _ = attempt { client.kv.put(key = probe, value = ByteString()) }
                }
                logs.entries.map { (_, message) -> message } shouldContain
                    "A write to etcd may have been applied, its outcome is unknown"
            }
        }

        @OptIn(DavilsInternal::class)
        test("fails the start when the description of kvant switches plaintext on") {
            withMemoryEtcd { etcd ->
                shouldThrow<IllegalStateException> {
                    withTestService(configure = {
                        kaddon {
                            install(Etcd) {
                                tls = etcd.tls
                                connector = etcd.connector
                                client { insecureTransport() }
                            }
                        }
                    }) { }
                }
            }
        }
    }
})
