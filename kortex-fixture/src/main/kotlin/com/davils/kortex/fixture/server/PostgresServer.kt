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

package com.davils.kortex.fixture.server

import com.davils.kortex.fixture.pki.TestPki
import com.davils.krypt.keystore.Identity
import com.davils.krypt.primitive.Crypto
import com.davils.krypt.x509.Certificates
import org.testcontainers.containers.GenericContainer
import org.testcontainers.containers.wait.strategy.Wait
import org.testcontainers.images.builder.Transferable
import org.testcontainers.utility.DockerImageName
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.incrementAndFetch

@OptIn(ExperimentalAtomicApi::class)
public class PostgresServer private constructor(private val container: GenericContainer<*>, public val pki: TestPki) :
    AutoCloseable {
    private val databases: AtomicInt = AtomicInt(0)

    public val port: Int get() = container.getMappedPort(PORT)

    public fun database(): PostgresAccount {
        val number = databases.incrementAndFetch()
        val account = PostgresAccount(database = "kortex_$number", user = "service_$number", owner = "owner_$number")
        execute("create role ${account.owner} login password '${account.phrase}'")
        execute("create role ${account.user} login password '${account.phrase}'")
        execute("create database ${account.database} owner ${account.owner}")
        return account
    }

    public fun execute(statement: String, database: String = MAINTENANCE): String {
        val result = container.execInContainer(
            "psql",
            "--username=$ADMIN",
            "--dbname=$database",
            "--set=ON_ERROR_STOP=1",
            "--no-align",
            "--tuples-only",
            "--command=$statement",
        )
        check(result.exitCode == 0) { "psql refused a statement: ${result.stderr}" }
        return result.stdout.trim()
    }

    public fun follow() {
        run("install -d -o postgres /tmp/wal && (setsid pg_receivewal -U $ADMIN -D /tmp/wal > /dev/null 2>&1 &)")
    }

    public fun identify(identity: Identity) {
        files(identity, pki).forEach { (path, text) -> container.copyFileToContainer(transferable(text), path) }
        run(INSTALL)
        execute("select pg_reload_conf()")
    }

    private fun run(script: String) {
        val result = container.execInContainer("bash", "-c", script)
        check(result.exitCode == 0) { "The script failed: ${result.stderr}" }
    }

    override fun close() {
        container.stop()
    }

    public companion object {
        private const val PORT: Int = 5432
        private const val STARTS: Int = 2
        private const val READABLE: Int = 0b110_100_100
        private const val ADMIN: String = "kortex_admin"
        private const val MAINTENANCE: String = "postgres"
        private const val SOURCE: String = "/run/kortex"
        private const val TARGET: String = "/etc/kortex"
        private const val INSTALL: String =
            "install -d -o postgres $TARGET && install -o postgres -m 600 $SOURCE/* $TARGET/"
        private const val READY: String = ".*database system is ready to accept connections.*"
        private const val IMAGE: String =
            "postgres:18.6-trixie@sha256:e3d24f6906d0760bf4da0dae872415391ededefad23fd471c47dc53b0ddf3c42"
        private val access: String = listOf(
            "local all all trust",
            "local replication all trust",
            "hostssl all certified all cert",
            "hostssl all all all scram-sha-256",
        ).joinToString(separator = "\n", postfix = "\n")
        private val options: String = listOf(
            "ssl=on",
            "ssl_cert_file=$TARGET/server.crt",
            "ssl_key_file=$TARGET/server.key",
            "ssl_ca_file=$TARGET/ca.crt",
            "ssl_min_protocol_version=TLSv1.3",
            "ssl_groups=X25519MLKEM768:X25519",
            "hba_file=$TARGET/hba.conf",
        ).joinToString(separator = " ") { option -> "-c $option" }

        public suspend fun start(pki: TestPki): PostgresServer {
            val container: GenericContainer<*> = GenericContainer(DockerImageName.parse(IMAGE))
            container.withExposedPorts(PORT)
            container.withEnv("POSTGRES_USER", ADMIN)
            container.withEnv("POSTGRES_HOST_AUTH_METHOD", "trust")
            container.waitingFor(Wait.forLogMessage(READY, STARTS))
            val files = files(pki.server(), pki)
            files.forEach { (path, text) -> container.withCopyToContainer(transferable(text), path) }
            container.withCommand("bash", "-c", "$INSTALL && exec docker-entrypoint.sh postgres $options")
            container.start()
            return PostgresServer(container = container, pki = pki)
        }

        private fun files(identity: Identity, pki: TestPki): Map<String, String> {
            val crypto = Crypto()
            val certificates = Certificates(crypto)
            return mapOf(
                "$SOURCE/server.crt" to certificates.encodePem(identity.certificate),
                "$SOURCE/server.key" to crypto.keys.encodePem(identity.privateKey),
                "$SOURCE/ca.crt" to certificates.encodePem(pki.certificate),
                "$SOURCE/hba.conf" to access,
            )
        }

        private fun transferable(text: String): Transferable = Transferable.of(text.encodeToByteArray(), READABLE)
    }
}
