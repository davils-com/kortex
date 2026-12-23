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

import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.fixture.server.Docker
import com.davils.kortex.fixture.server.EtcdServer
import com.davils.kortex.testing.withTestService
import com.davils.kvant.core.EtcdClient
import com.davils.kvant.core.failure.EtcdException
import com.davils.kvant.core.failure.EtcdFailure
import com.davils.kvant.core.failure.ServerError
import com.davils.kvant.core.failure.attempt
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.withTimeout
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.encodeToByteString
import kotlin.time.Duration.Companion.seconds

private const val SPEC_TIMEOUT: Long = 300_000L

private val patience = 60.seconds
private val original: ByteString = "value".encodeToByteString()
private val again: ByteString = "again".encodeToByteString()

private suspend fun confirmedOf(client: EtcdClient, key: ByteString, value: ByteString): ByteString {
    while (true) {
        attempt { client.kv.put(key = key, value = value) }
        val read = attempt { client.kv.get(key) }
        val found = read.getOrNull()?.run { kvs.singleOrNull() }
        if (found?.value == value) return value
    }
}

class EtcdIntegrationTest : FunSpec({
    timeout = SPEC_TIMEOUT

    context(
        "a service with etcd of three members under mutual TLS and roles",
    ).config(enabledIf = { Docker.isAvailable }) {
        test("writes below its prefix, is denied outside of it and keeps working while one member is paused") {
            EtcdServer.start().use { server ->
                val tls = server.tls()
                withTestService(configure = {
                    kaddon {
                        install(Etcd) {
                            server.configure(this, tls) {
                                timeouts {
                                    call = 5.seconds
                                    attempt = 1.seconds
                                }
                            }
                        }
                    }
                }) { tested ->
                    val client = checkNotNull(tested.addon(Etcd))
                    val inside = "${EtcdServer.PREFIX}test".encodeToByteString()
                    client.kv.put(key = inside, value = original)
                    val read = client.kv.get(inside)
                    read.kvs.single().value shouldBe original
                    val denied = shouldThrow<EtcdException> {
                        client.kv.put(key = "/elsewhere".encodeToByteString(), value = original)
                    }
                    val failure = denied.failure.shouldBeInstanceOf<EtcdFailure.Server>()
                    failure.error shouldBe ServerError.PERMISSION_DENIED
                    server.pause(0)
                    try {
                        val written = withTimeout(patience) {
                            confirmedOf(client = client, key = inside, value = again)
                        }
                        written shouldBe again
                    } finally {
                        server.unpause(0)
                    }
                }
            }
        }

        test("refuses to start for a user etcd does not know") {
            EtcdServer.start(members = 1).use { server ->
                val tls = server.tls(user = "stranger")
                shouldThrow<IllegalStateException> {
                    withTestService(configure = { kaddon { install(Etcd) { server.configure(this, tls) } } }) { }
                }
            }
        }
    }
})
