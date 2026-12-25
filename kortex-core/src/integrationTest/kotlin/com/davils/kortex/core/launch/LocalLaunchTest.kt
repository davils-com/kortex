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

package com.davils.kortex.core.launch

import com.davils.knot.shutdown.Shutdown
import com.davils.kore.core.version.SemanticVersion
import com.davils.kortex.core.launch.fixture.EchoSection
import com.davils.kortex.core.launch.fixture.OWNER_ONLY
import com.davils.kortex.core.launch.fixture.SHARED
import com.davils.kortex.core.launch.fixture.directory
import com.davils.kortex.core.launch.fixture.isPresent
import com.davils.kortex.core.launch.fixture.linked
import com.davils.kortex.core.launch.fixture.mounted
import com.davils.kortex.core.launch.fixture.stopping
import com.davils.kortex.core.launch.fixture.written
import com.davils.kortex.fixture.configuration.MemoryMaterials
import com.davils.kortex.fixture.configuration.yamlOf
import com.davils.kortex.fixture.pki.TestPki
import com.davils.krypt.keystore.material.MaterialRead
import com.davils.krypt.keystore.material.MaterialRef
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.io.bytestring.decodeToString

private const val NAME: String = "echoes"
private const val VERSION: String = "1.0.0"
private const val FILE: String = "application.yaml"
private const val PHRASE: String = "phrase-for-tests"
private const val CHECK: String = "--check"
private const val PRINT: String = "--print-config"
private const val PHRASE_FILE: String = "token"
private const val ECHO: String = "echo:\n"
private const val GREETED: String = "greeting: from-disk"
private const val GREETING: String = "  $GREETED\n"
private const val PHRASE_LINE: String = "  token: \${file:token}\n"
private const val CERTIFICATES: String = "tls.crt"
private const val KEY: String = "tls.key"
private const val ANCHOR: String = "ca.crt"
private const val SHARES_KEY: String = """the key material "$KEY" may be read by others than its owner"""
private const val LEAVES: String = "is a link that leads out of its directory"

private fun configOf(directory: String): String = "--config=$directory"

private fun secretsOf(directory: String): String = "--secrets=$directory"

private suspend fun echoes(
    vararg arguments: String,
    running: CompletableDeferred<Shutdown> = CompletableDeferred(),
): LaunchExit = coroutineScope {
    launch(arguments = arguments.toList(), scope = this) {
        name = NAME
        version = SemanticVersion.parse(VERSION)
        sections(EchoSection)
        kortex { settings ->
            kaddon { install(stopping(running)) }
            check(settings.fingerprint.isNotEmpty()) { "No fingerprint" }
        }
    }
}

class LocalLaunchTest : FunSpec({
    context("an application on the local disk") {
        test("reads its configuration and its secrets from confined directories") {
            val config = directory()
            val secrets = directory()
            written(directory = config, name = FILE, text = ECHO + GREETING + PHRASE_LINE)
            written(directory = secrets, name = PHRASE_FILE, text = PHRASE, permissions = OWNER_ONLY)
            val exit = echoes(configOf(config), secretsOf(secrets), PRINT)
            exit.code shouldBe LaunchExit.SUCCESS
            exit.output shouldContain GREETED
            exit.output shouldNotContain PHRASE
            echoes(configOf(config), secretsOf(secrets), CHECK).code shouldBe LaunchExit.SUCCESS
        }

        test("refuses a secret file that others may read") {
            val config = directory()
            val secrets = directory()
            written(directory = config, name = FILE, text = ECHO + PHRASE_LINE)
            written(directory = secrets, name = PHRASE_FILE, text = PHRASE, permissions = SHARED)
            val exit = echoes(configOf(config), secretsOf(secrets), CHECK)
            exit.code shouldBe LaunchExit.CONFIGURATION
            exit.errors shouldContain "/echo/token"
        }

        test("never follows a link out of a configuration directory") {
            val outside = directory()
            val config = directory()
            written(directory = outside, name = FILE, text = "echo:\n  greeting: from-outside\n")
            linked(directory = config, name = FILE, target = "$outside/$FILE")
            val exit = echoes("--config=$config", PRINT)
            exit.output shouldNotContain "from-outside"
            exit.code shouldBe LaunchExit.CONFIGURATION
            exit.errors shouldContain LEAVES
        }

        test("reads the volumes of a ConfigMap and a Secret, whose files are links within the volume") {
            val config = directory()
            val secrets = directory()
            mounted(directory = config, name = FILE, text = ECHO + GREETING + PHRASE_LINE)
            mounted(directory = secrets, name = PHRASE_FILE, text = PHRASE, permissions = OWNER_ONLY)
            val exit = echoes(configOf(config), secretsOf(secrets), PRINT)
            exit.errors shouldBe ""
            exit.code shouldBe LaunchExit.SUCCESS
            exit.output shouldContain GREETED
        }

        test("checks the permissions of the file a link leads to and names what it refuses") {
            val config = directory()
            val secrets = directory()
            written(directory = config, name = FILE, text = ECHO + PHRASE_LINE)
            mounted(directory = secrets, name = PHRASE_FILE, text = PHRASE)
            val exit = echoes(configOf(config), secretsOf(secrets), CHECK)
            exit.code shouldBe LaunchExit.CONFIGURATION
            exit.errors shouldContain """the secret file "token" may be read by others than its owner"""
        }

        test("names a secret link that leaves its directory and one without a target") {
            val config = directory()
            val outside = directory()
            written(directory = config, name = FILE, text = ECHO + PHRASE_LINE)
            written(directory = outside, name = PHRASE_FILE, text = PHRASE, permissions = OWNER_ONLY)
            val targets = mapOf(
                "$outside/$PHRASE_FILE" to LEAVES,
                "../${outside.substringAfterLast(delimiter = '/')}/$PHRASE_FILE" to LEAVES,
                "..data/$PHRASE_FILE" to "target is missing",
            )
            targets.forEach { (target, reason) ->
                val secrets = directory()
                linked(directory = secrets, name = PHRASE_FILE, target = target)
                val exit = echoes(configOf(config), secretsOf(secrets), CHECK)
                exit.code shouldBe LaunchExit.CONFIGURATION
                exit.errors shouldContain reason
            }
        }

        test("names key material whose link leaves its directory") {
            val config = directory()
            val secrets = directory()
            val outside = directory()
            val tls = yamlOf("  tls:", "    identity: { certificates: $CERTIFICATES }")
            written(directory = config, name = FILE, text = ECHO + tls)
            written(directory = outside, name = CERTIFICATES, text = PHRASE)
            linked(directory = secrets, name = CERTIFICATES, target = "$outside/$CERTIFICATES")
            val exit = echoes(configOf(config), secretsOf(secrets), CHECK)
            exit.code shouldBe LaunchExit.CONFIGURATION
            exit.errors shouldContain """the key material "$CERTIFICATES" $LEAVES"""
        }

        test("follows an absolute link within its directory and ends a chain of links that never ends") {
            val config = directory()
            val secrets = directory()
            written(directory = config, name = FILE, text = ECHO + PHRASE_LINE)
            written(directory = secrets, name = "held", text = PHRASE, permissions = OWNER_ONLY)
            linked(directory = secrets, name = PHRASE_FILE, target = "$secrets/held")
            echoes(configOf(config), secretsOf(secrets), CHECK).code shouldBe LaunchExit.SUCCESS
            val looping = directory()
            linked(directory = looping, name = PHRASE_FILE, target = "other")
            linked(directory = looping, name = "other", target = PHRASE_FILE)
            val exit = echoes(configOf(config), secretsOf(looping), CHECK)
            exit.code shouldBe LaunchExit.CONFIGURATION
            exit.errors shouldContain "/echo/token"
        }

        test("follows a private key within its directory and checks its permissions at the target") {
            val pki = TestPki.create()
            val materials = MemoryMaterials()
            materials.identity(certificates = CERTIFICATES, key = KEY, identity = pki.svid(NAME))
            materials.anchor(ANCHOR, pki.anchor)
            val tls = yamlOf(
                "  tls:",
                "    identity: { certificates: $CERTIFICATES, key: $KEY }",
                "    anchors: [$ANCHOR]",
                "    serverName: echoes.internal",
            )
            val names = listOf(CERTIFICATES, KEY, ANCHOR)
            val texts = names.associateWith { name ->
                val read = materials.read(MaterialRef(name), Int.MAX_VALUE) as MaterialRead.Found
                read.bytes.decodeToString()
            }
            val config = directory()
            written(directory = config, name = FILE, text = ECHO + tls)
            val expected = mapOf(OWNER_ONLY to LaunchExit.SUCCESS, SHARED to LaunchExit.CONFIGURATION)
            expected.forEach { (permissions, code) ->
                val secrets = directory()
                texts.forEach { (name, text) ->
                    mounted(directory = secrets, name = name, text = text, permissions = permissions)
                }
                val exit = echoes(configOf(config), secretsOf(secrets), CHECK)
                exit.code shouldBe code
                (SHARES_KEY in exit.errors) shouldBe (permissions == SHARED)
            }
        }

        test("refuses a directory that is missing and names its option and position") {
            val config = directory()
            written(directory = config, name = FILE, text = ECHO + GREETING)
            val missing = echoes(configOf(config), configOf("$config/conf.d"), CHECK)
            missing.code shouldBe LaunchExit.CONFIGURATION
            missing.errors shouldContain """--config #2 "$config/conf.d": the directory is missing"""
            missing.output shouldContain "# refused"
            val unsealed = echoes(configOf(config), secretsOf("$config/secrets"), CHECK)
            unsealed.code shouldBe LaunchExit.CONFIGURATION
            unsealed.errors shouldContain """--secrets "$config/secrets": the directory is missing"""
            echoes(configOf("$config/../missing-$NAME"), CHECK).code shouldBe LaunchExit.CONFIGURATION
        }

        test("reads a directory whose path climbs, also through a link") {
            val config = directory()
            val links = directory()
            written(directory = config, name = FILE, text = ECHO + GREETING)
            written(directory = config, name = "nested/$FILE", text = ECHO)
            linked(directory = links, name = "link", target = "$config/nested")
            val name = config.substringAfterLast(delimiter = '/')
            listOf("$config/../$name", "$links/link/..").forEach { climbing ->
                val exit = echoes(configOf(climbing), PRINT)
                exit.errors shouldBe ""
                exit.code shouldBe LaunchExit.SUCCESS
                exit.output shouldContain GREETED
            }
        }

        test("names the option and the position of a path that is none") {
            val exit = echoes(configOf(directory()), configOf("/etc/\u0000"), CHECK)
            exit.code shouldBe LaunchExit.USAGE
            exit.errors shouldContain "--config #2"
            exit.errors shouldContain "is no path of a directory of this system"
        }

        test("writes the schemas into a directory it creates") {
            val schema = directory() + "/schema"
            echoes("--schema=$schema").code shouldBe LaunchExit.SUCCESS
            isPresent(directory = schema, name = "index.json") shouldBe true
        }

        test("runs its service until the service shut down") {
            val config = directory()
            written(directory = config, name = FILE, text = ECHO + GREETING)
            val running = CompletableDeferred<Shutdown>()
            coroutineScope {
                val exit = async { echoes("--config=$config", running = running) }
                running.await().initiate()
                exit.await().code shouldBe LaunchExit.SUCCESS
            }
        }
    }
})
