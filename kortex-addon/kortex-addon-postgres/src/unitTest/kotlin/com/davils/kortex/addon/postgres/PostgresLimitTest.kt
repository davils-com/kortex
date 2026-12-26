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

package com.davils.kortex.addon.postgres

import com.davils.kaddon.core.HostBuilder
import com.davils.kortex.addon.postgres.fixture.installed
import com.davils.kortex.addon.postgres.fixture.testMaterials
import com.davils.kortex.fixture.configuration.StartCheck
import io.kotest.core.spec.style.FunSpec

private const val ROLE: String = "credentials: { user: orders, passwordFile: service }"
private const val BRIEF: String = "borrowTimeout: 251ms, validationTimeout: 250ms"
private const val OPEN: String = "plaintext: true"
private const val POOLED: String = "profile: TransactionPooler"
private const val PLACE: String = "endpoint: { port: 1, database: orders }"

private fun textOf(vararg lines: String): String {
    val keys = lines.map { line -> line.substringBefore(':') }
    val given = listOf(
        "applicationName: orders",
        "connectOnStart: false",
        "drainTimeout: 0s",
        "tls: { anchors: [ca.crt] }",
        ROLE,
        PLACE,
        "pool: { $BRIEF }",
    )
    val kept = given.filter { line -> line.substringBefore(':') !in keys }
    return (kept + lines).joinToString(separator = "\n")
}

private suspend fun check(): StartCheck<PostgresModel, PostgresBuilder> = StartCheck(
    section = PostgresSection,
    serializer = PostgresModel.serializer(),
    materials = testMaterials(),
    install = HostBuilder::installed,
)

class PostgresLimitTest : FunSpec({
    context("the check of the section") {
        test("accepts what the start accepts") {
            val check = check()
            val texts = listOf(
                textOf(),
                textOf("rotationInterval: 1s"),
                textOf("rotationInterval: 24h", "drainTimeout: 1s"),
                textOf("endpoint: { port: 65535, database: a.b-c_1, schema: sales, failover: [b.internal, 10.0.0.1] }"),
                textOf("credentials: { user: orders, password: phrase }"),
                textOf("credentials: { user: orders }"),
                textOf("owner: { user: owner, passwordFile: service }"),
                textOf("handshake: { channelBinding: Require, negotiation: Direct, classicKeyExchange: true }"),
                textOf(OPEN, "tls: { }"),
                textOf("pool: { $BRIEF, maxSize: 1024, minIdle: 0 }"),
                textOf(
                    "pool: { $BRIEF, maxSize: 1, maxLifetime: 31s, keepalive: 30s, " +
                        "idleTimeout: 10s, leakDetection: 2s }",
                ),
                textOf(
                    "connection: { connectTimeout: 1s, loginTimeout: 1s, cancelTimeout: 1s, prepareThreshold: 1000 }",
                ),
                textOf("connection: { statementCacheSize: 10000, fetchSize: 100000, prepareThreshold: 0 }"),
                textOf("transactions: { lockTimeout: 1ms, statementTimeout: 2ms, timeout: 2ms, attempts: 10 }"),
                textOf(
                    "replicas: { hosts: [a.internal], preference: ReplicaOnly, checkInterval: 100ms, maxLagBytes: 1 }",
                ),
                textOf("tenancy: { mode: Schema, schemaPrefix: '', sharedSchemas: [] }"),
                textOf("telemetry: { traceStatements: true, diagnostics: true, slowTransaction: 1ms }"),
                textOf("notifications: { enabled: true, bufferCapacity: 65536, pollInterval: 10ms, retry: 10s }"),
                textOf("outbox: { enabled: true, batchSize: 1000, pollInterval: 1h, lease: 1h, maxAttempts: 10000 }"),
                textOf("outbox: { enabled: true, pollInterval: 10ms, publishTimeout: 1ms, lease: 2ms, retry: 5m }"),
                textOf("exposed: { enabled: true, fetchSize: 100000, streamBuffer: 65536 }"),
                textOf(POOLED),
            )
            texts.forEach { text -> check.accepts(text) }
        }

        test("refuses what the start refuses") {
            val check = check()
            val texts = listOf(
                textOf("applicationName: ''"),
                textOf("applicationName: ' orders'"),
                textOf("applicationName: 'ördern'"),
                textOf("rotationInterval: 999ms"),
                textOf("rotationInterval: 25h"),
                textOf("drainTimeout: 6m"),
                textOf("credentials: { user: '', password: phrase }"),
                textOf("endpoint: { port: 1, database: '' }"),
                textOf("endpoint: { port: 1, database: 'a b' }"),
                textOf("endpoint: { port: 0, database: orders }"),
                textOf("endpoint: { port: 1, database: orders, host: 'a b' }"),
                textOf("endpoint: { port: 1, database: orders, failover: [localhost] }"),
                textOf("endpoint: { port: 1, database: orders, failover: ['a b'] }"),
                textOf("endpoint: { port: 1, database: orders, schema: '' }"),
                textOf("endpoint: { port: 1, database: orders, hostRecheck: 500ms }"),
                textOf("tls: { }"),
                textOf(POOLED, "migrations: { mode: Migrate, mount: scripts }"),
                textOf(OPEN, "handshake: { channelBinding: Require }"),
                textOf("pool: { maxSize: 0 }"),
                textOf("pool: { maxSize: 1025 }"),
                textOf("pool: { maxSize: 1, minIdle: 2 }"),
                textOf("pool: { borrowTimeout: 249ms, validationTimeout: 200ms }"),
                textOf("pool: { borrowTimeout: 3s, validationTimeout: 3s }"),
                textOf("pool: { maxLifetime: 29s }"),
                textOf("pool: { idleTimeout: 9s }"),
                textOf("pool: { keepalive: 29s }"),
                textOf("pool: { keepalive: 30m }"),
                textOf("pool: { leakDetection: 1s }"),
                textOf("connection: { connectTimeout: 500ms }"),
                textOf("connection: { connectTimeout: 16s }"),
                textOf("connection: { socketTimeout: 30s }"),
                textOf("connection: { cancelTimeout: 0s }"),
                textOf("connection: { prepareThreshold: 1001 }"),
                textOf("connection: { statementCacheSize: 10001 }"),
                textOf("connection: { fetchSize: 0 }"),
                textOf("transactions: { lockTimeout: 30s }"),
                textOf("transactions: { timeout: 29s }"),
                textOf("transactions: { idleTimeout: 0s }"),
                textOf("transactions: { attempts: 11 }"),
                textOf("replicas: { hosts: [a.internal, a.internal] }"),
                textOf("replicas: { checkInterval: 99ms }"),
                textOf("replicas: { maxDelay: 0s }"),
                textOf("replicas: { maxLagBytes: 0 }"),
                textOf("tenancy: { mode: Row, setting: tenant }"),
                textOf("tenancy: { mode: Row, setting: a.b.c }"),
                textOf("tenancy: { mode: Schema, schemaPrefix: pg_x }"),
                textOf("tenancy: { mode: Schema, sharedSchemas: [''] }"),
                textOf("telemetry: { slowTransaction: 0s }"),
                textOf("notifications: { enabled: true, bufferCapacity: 0 }"),
                textOf("notifications: { enabled: true, pollInterval: 9ms }"),
                textOf("notifications: { enabled: true, retry: 11s }"),
                textOf("outbox: { enabled: true, batchSize: 1001 }"),
                textOf("outbox: { enabled: true, pollInterval: 61m }"),
                textOf("outbox: { enabled: true, publishTimeout: 1m }"),
                textOf("outbox: { enabled: true, maxAttempts: 0 }"),
                textOf("outbox: { enabled: true, retry: 6m }"),
                textOf("outbox: { enabled: true, schema: '' }"),
                textOf("exposed: { enabled: true, fetchSize: 0 }"),
                textOf("exposed: { enabled: true, streamBuffer: 65537 }"),
                textOf("migrations: { mode: Migrate, mount: Scripts }"),
                textOf("migrations: { mode: Migrate, mount: scripts, directory: ../other }"),
                textOf("migrations: { mode: Migrate, mount: scripts, lockTimeout: 30m }"),
                textOf(POOLED, "connection: { prepareThreshold: 5 }"),
                textOf(POOLED, "endpoint: { port: 1, database: orders, schema: sales }"),
                textOf(POOLED, "notifications: { enabled: true }"),
            )
            texts.forEach { text -> check.refuses(text) }
        }
    }
})
