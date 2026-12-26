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

package com.davils.kortex.addon.redis

import com.davils.kaddon.core.HostBuilder
import com.davils.kortex.addon.redis.fixture.installed
import com.davils.kortex.addon.redis.fixture.testMaterials
import com.davils.kortex.fixture.configuration.StartCheck
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private const val PLACE: String = "addresses: ['localhost:1']"
private const val FROM_REPLICA: String = "readFrom: Replica"
private const val CLUSTER: String = "topology: Cluster"
private const val SENTINEL: String = "topology: Sentinel"

private fun textOf(vararg lines: String): String {
    val keys = lines.map { line -> line.substringBefore(':') }
    val given = listOf(
        PLACE,
        "connectOnStart: false",
        "drainTimeout: 0s",
        "tls: { anchors: [ca.crt] }",
        "credentials: { user: orders, passwordFile: service }",
    )
    val kept = given.filter { line -> line.substringBefore(':') !in keys }
    return (kept + lines).joinToString(separator = "\n")
}

private suspend fun check(): StartCheck<RedisModel, RedisBuilder> = StartCheck(
    section = RedisSection,
    serializer = RedisModel.serializer(),
    materials = testMaterials(),
    install = HostBuilder::installed,
)

class RedisLimitTest : FunSpec({
    context("the check of the section") {
        test("accepts what the start accepts") {
            val check = check()
            val accepted = listOf(
                textOf(),
                textOf("addresses: ['[::1]:1']", "database: 65535", "clientName: orders-1"),
                textOf("replicas: ['a.internal:1', b.internal]", FROM_REPLICA),
                textOf("credentials: { password: phrase }", "classicKeyExchange: true", "diagnostics: true"),
                textOf("credentials: null", "rotationInterval: 1s"),
                textOf("plaintext: true", "tls: { }", "rotationInterval: 24h"),
                textOf("pool: { maxSize: 1024, minIdle: 0, borrowTimeout: 1ms, maxAge: 1h, maxIdle: 1ms }"),
                textOf("pool: { maxSize: 1, minIdle: 1 }"),
                textOf("connection: { connectTimeout: 1ms, commandTimeout: 1h, multiplexing: 64 }"),
                textOf("connection: { heartbeatInterval: 1ms, heartbeatTimeout: 1ms }"),
                textOf("resilience: { attempts: 10, retryUncertain: true }"),
                textOf("limits: { maxBulkLength: 536870912, maxElements: 1, maxReplyBytes: 65536 }"),
                textOf("limits: { maxBulkLength: 1 }"),
                textOf("pubSub: { enabled: true, bufferCapacity: 65536, overflow: DropLatest }"),
                textOf("caches: { products: { near: true, nearEntries: 10000000, nearLifetime: 1ms }, b.1_x: { } }"),
                textOf(CLUSTER, "addresses: ['a.internal:1', b.internal]", "readFrom: PreferReplica"),
                textOf(CLUSTER, "discovery: { refreshInterval: 1s, minRefreshInterval: 1s, maxRedirects: 16 }"),
                textOf(SENTINEL, "master: orders", "sentinelCredentials: { passwordFile: service }", "database: 1"),
                textOf(SENTINEL, FROM_REPLICA),
            )
            check.differences(accepted = accepted, refused = emptyList()) shouldBe emptyList()
        }

        test("refuses what the start refuses") {
            val check = check()
            val refused = listOf(
                textOf("addresses: []"),
                textOf("addresses: ['a b']"),
                textOf("addresses: ['localhost:0']"),
                textOf("addresses: ['localhost:65536']"),
                textOf("addresses: ['localhost:x']"),
                textOf("tls: { }"),
                textOf("database: -1"),
                textOf("database: 65536"),
                textOf("clientName: ''"),
                textOf("clientName: 'a b'"),
                textOf("replicas: [a.internal, a.internal]"),
                textOf(FROM_REPLICA),
                textOf("rotationInterval: 999ms"),
                textOf("rotationInterval: 25h"),
                textOf("drainTimeout: 6m"),
                textOf("pool: { maxSize: 0 }"),
                textOf("pool: { maxSize: 1025 }"),
                textOf("pool: { maxSize: 1, minIdle: 2 }"),
                textOf("pool: { borrowTimeout: 0s }"),
                textOf("pool: { maxAge: 0s }"),
                textOf("pool: { maxIdle: 0s }"),
                textOf("connection: { connectTimeout: 0s }"),
                textOf("connection: { commandTimeout: 0s }"),
                textOf("connection: { multiplexing: 65 }"),
                textOf("connection: { heartbeatInterval: 0s }"),
                textOf("connection: { heartbeatTimeout: 0s }"),
                textOf("resilience: { attempts: 0 }"),
                textOf("resilience: { attempts: 11 }"),
                textOf("limits: { maxBulkLength: 536870913 }"),
                textOf("limits: { maxElements: 0 }"),
                textOf("limits: { maxReplyBytes: 65535 }"),
                textOf("pubSub: { enabled: true, bufferCapacity: 0 }"),
                textOf("pubSub: { enabled: true, bufferCapacity: 65537 }"),
                textOf("caches: { Products: { } }"),
                textOf("caches: { products: { near: true, nearEntries: 0 } }"),
                textOf("caches: { products: { near: true, nearLifetime: 0s } }"),
                textOf(CLUSTER, "caches: { products: { } }"),
                textOf(CLUSTER, "pubSub: { enabled: true }"),
                textOf(CLUSTER, "discovery: { refreshInterval: 0s }"),
                textOf(CLUSTER, "discovery: { refreshInterval: 1s, minRefreshInterval: 2s }"),
                textOf(CLUSTER, "discovery: { refreshTimeout: 0s }"),
                textOf(CLUSTER, "discovery: { maxRedirects: 17 }"),
                textOf(SENTINEL, "master: ''"),
                textOf(SENTINEL, "caches: { products: { } }"),
            )
            check.differences(accepted = emptyList(), refused = refused) shouldBe emptyList()
        }
    }
})
