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

import com.davils.kaddon.core.HostBuilder
import com.davils.kaddon.core.addon.createAddon
import com.davils.konfig.core.secret.SecretResolution
import com.davils.konfig.core.secret.SecretResolver
import com.davils.kore.core.validation.report.ValidationException
import com.davils.kore.core.version.SemanticVersion
import com.davils.kortex.core.configuration.install
import com.davils.kortex.core.extension.StartRefusedException
import com.davils.kortex.core.extension.explained
import com.davils.kortex.core.fixture.RecordingLogging
import com.davils.kortex.core.fixture.loggingAddon
import com.davils.kortex.core.launch.fixture.ANCHOR
import com.davils.kortex.core.launch.fixture.CERTIFICATES
import com.davils.kortex.core.launch.fixture.Greeted
import com.davils.kortex.core.launch.fixture.GreeterSection
import com.davils.kortex.core.launch.fixture.KEY
import com.davils.kortex.core.launch.fixture.MemoryGround
import com.davils.kortex.core.launch.fixture.SHARED
import com.davils.kortex.core.launch.fixture.greeter
import com.davils.kortex.fixture.configuration.MemoryMaterials
import com.davils.kortex.fixture.configuration.yamlOf
import com.davils.kortex.fixture.pki.TestPki
import com.davils.krypt.keystore.material.MaterialRead
import com.davils.krypt.keystore.material.MaterialRef
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldBeEmpty
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

private const val NAME: String = "greetings"
private const val VERSION: String = "1.2.3"
private const val FILE: String = "config-0://application.yaml"
private const val SECOND_FILE: String = "config-1://application.yaml"
private const val STAGED: String = "greeting: staging"
private const val STAGING: String = "application.staging.yaml"
private const val STAGING_FILE: String = "config-0://$STAGING"
private const val PHRASE: String = "phrase-for-tests"
private const val CONFIG: String = "--config=/etc/greetings"
private const val SECOND_CONFIG: String = "--config=/etc/greetings.d"
private const val SEALED: String = "--secrets=/run/secrets"
private const val CHECK: String = "--check"
private const val PRODUCTION: String = "--profile=production"
private const val PRINT: String = "--print-config"
private const val PHRASE_VARIABLE: String = "GREETER_PHRASE"
private const val CLI_GREETING: String = "--set=greeter/greeting=cli"
private const val DEFAULT_PORT: Int = 8080
private const val SHA256_DIGITS: Int = 64
private const val FINGERPRINT: String = "sha256:c3b9544313814d64acf35e361df49111978c87e915a58a23bb43918a87abb01c"
private const val ENVIRONMENT_PORT: Int = 9001

private fun testDispatcher(dispatcher: CoroutineDispatcher = Dispatchers.IO): CoroutineDispatcher = dispatcher

private fun greeterOf(vararg lines: String): String {
    val indented = lines.joinToString(separator = "\n") { line -> "  $line" }
    return yamlOf("greeter:", indented)
}

private suspend fun MemoryGround.ran(
    vararg arguments: String,
    configure: LaunchBuilder.() -> Unit = {},
    assemble: HostBuilder.(Settings) -> Unit = {},
): LaunchExit = coroutineScope {
    launch(
        arguments = arguments.toList(),
        scope = this,
        dispatcher = testDispatcher(),
        ground = this@ran,
    ) {
        name = NAME
        version = SemanticVersion.parse(VERSION)
        sections(GreeterSection)
        kortex { settings -> kaddon { assemble(settings) } }
        configure()
    }
}

private suspend fun MemoryGround.started(
    vararg arguments: String,
    configure: LaunchBuilder.() -> Unit = {},
): Pair<Greeted, Settings> = coroutineScope {
    val greeted = CompletableDeferred<Greeted>()
    val loaded = CompletableDeferred<Settings>()
    val running = async {
        ran(*arguments, configure = configure) { settings ->
            loaded.complete(settings)
            install(greeter(greeted), settings[GreeterSection])
        }
    }
    val found = greeted.await()
    found.shutdown.initiate()
    running.await().code shouldBe LaunchExit.SUCCESS
    found to loaded.await()
}

class LaunchTest : FunSpec({
    context("the command line") {
        test("shows the name and the version") {
            val exit = MemoryGround().ran("--version")
            exit.code shouldBe LaunchExit.SUCCESS
            exit.output shouldBe "$NAME $VERSION\n"
        }

        test("shows the help with every option") {
            val exit = MemoryGround().ran("--help")
            exit.code shouldBe LaunchExit.SUCCESS
            listOf("--config", "--profile", "--set", "--secrets", "--check", PRINT, "--explain", "--schema")
                .forEach { option -> exit.output shouldContain option }
        }

        test("refuses an unknown argument with the usage") {
            val exit = MemoryGround().ran("--unknown")
            exit.code shouldBe LaunchExit.USAGE
            exit.errors shouldContain "--config"
        }

        test("takes its options from the environment") {
            val ground = MemoryGround(mapOf("KORTEX_CONFIG" to "/etc/greetings", "KORTEX_PROFILE" to "staging"))
            ground.file(path = FILE, content = greeterOf("greeting: from-file"))
            ground.file(path = STAGING_FILE, content = greeterOf("greeting: from-staging"))
            val (greeted, settings) = ground.started()
            greeted.settings.greeting shouldBe "from-staging"
            settings.profiles shouldBe listOf("staging")
        }

        test("refuses an override that assigns nothing or names no section") {
            val exit = MemoryGround().ran("--set=greeter/port", "--set=other/port=1", "--set=greeter=1", CHECK)
            exit.code shouldBe LaunchExit.CONFIGURATION
            exit.errors shouldContain "--set #1"
            exit.errors shouldContain "--set #2"
            exit.errors shouldContain "--set #3"
        }

        test("refuses a declaration without a service, a version or a valid name") {
            val refused = shouldThrow<ValidationException> {
                coroutineScope {
                    launch(
                        arguments = emptyList(),
                        scope = this,
                        dispatcher = testDispatcher(),
                        ground = MemoryGround(),
                    ) {
                        name = "Greetings"
                        sections(GreeterSection, GreeterSection)
                        secrets(object : SecretResolver {
                            override val scheme: String = "env"

                            override suspend fun resolve(locator: String) = SecretResolution.Missing
                        })
                    }
                }
            }
            val codes = refused.report.violations.map { violation -> violation.code }
            codes shouldBe listOf(
                ViolationCodes.INVALID_NAME,
                ViolationCodes.MISSING_VERSION,
                ViolationCodes.DUPLICATE_SECTION,
                ViolationCodes.DUPLICATE_SCHEME,
                ViolationCodes.MISSING_SERVICE,
            )
        }
    }

    context("the layers of the configuration") {
        test("starts from the defaults without a directory") {
            val (greeted, settings) = MemoryGround().started()
            greeted.settings.greeting shouldBe "hello"
            greeted.settings.port shouldBe DEFAULT_PORT
            settings.fingerprint shouldBe FINGERPRINT
            settings.fingerprint.length shouldBe "sha256:".length + SHA256_DIGITS
        }

        test("overrides a file by a later directory, a profile, the environment and the command line in this order") {
            val ground = MemoryGround(mapOf("KORTEX_GREETER_PORT" to ENVIRONMENT_PORT.toString()))
            ground.file(path = FILE, content = greeterOf("greeting: first", "port: 1"))
            ground.file(path = SECOND_FILE, content = greeterOf("greeting: second"))
            ground.file(path = "config-1://$STAGING", content = greeterOf(STAGED))
            val (greeted, _) = ground.started(CONFIG, SECOND_CONFIG, "--profile=staging", CLI_GREETING)
            greeted.settings.greeting shouldBe "cli"
            greeted.settings.port shouldBe ENVIRONMENT_PORT
        }

        test("overrides every directory by the file of a profile, wherever that file lies") {
            val ground = MemoryGround()
            ground.file(path = FILE, content = greeterOf("greeting: base"))
            ground.file(path = "config-0://application.production.yaml", content = greeterOf("greeting: production"))
            ground.file(path = SECOND_FILE, content = greeterOf("greeting: second"))
            ground.file(path = "config-1://application.canary.yaml", content = greeterOf("greeting: canary"))
            val (one, _) = ground.started(CONFIG, SECOND_CONFIG, PRODUCTION)
            one.settings.greeting shouldBe "production"
            val (last, _) = ground.started(CONFIG, SECOND_CONFIG, "--profile=canary,production")
            last.settings.greeting shouldBe "production"
            val (other, _) = ground.started(CONFIG, SECOND_CONFIG, "--profile=production,canary")
            other.settings.greeting shouldBe "canary"
        }

        test("lets the code override the configuration") {
            val ground = MemoryGround()
            ground.file(path = FILE, content = greeterOf("greeting: from-file"))
            val greeted = CompletableDeferred<Greeted>()
            coroutineScope {
                val running = async {
                    ground.ran(CONFIG) { settings ->
                        install(greeter(greeted), settings[GreeterSection]) { greeting = "from-code" }
                    }
                }
                val found = greeted.await()
                found.settings.greeting shouldBe "from-code"
                found.shutdown.initiate()
                running.await().code shouldBe LaunchExit.SUCCESS
            }
        }

        test("reports every problem with its file, line and pointer at once") {
            val ground = MemoryGround()
            ground.file(path = FILE, content = greeterOf("greeting: fine", "port: not-a-number"))
            val exit = ground.ran(CONFIG, CHECK)
            exit.code shouldBe LaunchExit.CONFIGURATION
            exit.errors shouldContain "config:"
            exit.errors shouldContain "/greeter/port"
        }
    }

    context("secrets") {
        test("resolves a file that only its owner may read and an environment variable") {
            val ground = MemoryGround(mapOf(PHRASE_VARIABLE to PHRASE))
            ground.file(path = "secrets://token", content = PHRASE)
            ground.file(path = FILE, content = greeterOf("token: \${file:token}"))
            val (fromFile, _) = ground.started(CONFIG, SEALED)
            fromFile.settings.token?.reveal { characters -> characters.concatToString() } shouldBe PHRASE
            val environmental = MemoryGround(mapOf(PHRASE_VARIABLE to PHRASE))
            environmental.file(path = FILE, content = greeterOf("token: \${env:GREETER_PHRASE}"))
            val (fromEnvironment, _) = environmental.started(CONFIG)
            fromEnvironment.settings.token?.reveal { characters -> characters.concatToString() } shouldBe PHRASE
        }

        test("refuses a file that others may read") {
            val ground = MemoryGround()
            ground.file(path = "secrets://token", content = PHRASE, permissions = SHARED)
            ground.file(path = FILE, content = greeterOf("token: \${file:token}"))
            val exit = ground.ran(CONFIG, SEALED, CHECK)
            exit.code shouldBe LaunchExit.CONFIGURATION
            exit.errors shouldContain "/greeter/token"
            exit.errors shouldNotContain PHRASE
        }

        test("warns of a secret written as plain text and refuses it in production") {
            val ground = MemoryGround()
            ground.file(path = FILE, content = greeterOf("token: $PHRASE"))
            val warned = ground.ran(CONFIG, CHECK)
            warned.code shouldBe LaunchExit.SUCCESS
            warned.output shouldContain "# warning config:config-0://application.yaml"
            warned.output shouldContain "-> /greeter/token"
            val refused = ground.ran(CONFIG, PRODUCTION, CHECK)
            refused.code shouldBe LaunchExit.CONFIGURATION
            refused.errors shouldContain "/greeter/token"
            listOf(warned, refused).forEach { exit -> exit.output + exit.errors shouldNotContain PHRASE }
        }

        test("warns of a secret on the command line and refuses it in production") {
            val ground = MemoryGround()
            val set = "--set=greeter/token=$PHRASE"
            val warned = ground.ran(set, CHECK)
            warned.code shouldBe LaunchExit.SUCCESS
            warned.errors shouldContain "--set -> /greeter/token"
            val refused = ground.ran(set, PRODUCTION, CHECK)
            refused.code shouldBe LaunchExit.CONFIGURATION
            refused.errors shouldContain "--set -> /greeter/token"
            listOf(warned, refused).forEach { exit -> exit.output + exit.errors shouldNotContain PHRASE }
            ground.ran(CLI_GREETING, PRODUCTION, CHECK).code shouldBe LaunchExit.SUCCESS
        }

        test("never shows what an override without a name or a place to explain may hold") {
            val wrong = listOf("--set=greeter/token:$PHRASE", "--set=greeter/token:$PHRASE==", "--explain=$PHRASE")
            val exits = wrong.map { argument -> MemoryGround().ran(argument, CHECK) }
            exits.forEach { exit -> exit.output + exit.errors shouldNotContain PHRASE }
            exits.first().errors shouldContain "--set #1 assigns no value of a section"
            exits[1].errors shouldContain "--set #1: The key is not part of the configuration"
            exits.last().errors shouldContain "--explain names no value of a section"
        }

        test("warns where the system does not tell who may read a secret file") {
            val warned = MemoryGround(hasPermissions = false).ran(SEALED, CHECK)
            warned.code shouldBe LaunchExit.SUCCESS
            warned.errors shouldContain "--secrets: this system does not tell who may read a file"
            val silent = MemoryGround().ran(SEALED, CHECK)
            silent.errors.shouldBeEmpty()
        }

        test("loads key material that only its owner may read and refuses a key others may read") {
            val pki = TestPki.create()
            val materials = MemoryMaterials()
            materials.identity(certificates = CERTIFICATES, key = KEY, identity = pki.svid("greetings"))
            materials.anchor(ANCHOR, pki.anchor)
            val ground = MemoryGround()
            listOf(CERTIFICATES, KEY, ANCHOR).forEach { name ->
                val read = materials.read(MaterialRef(name), Int.MAX_VALUE) as MaterialRead.Found
                ground.file(path = "secrets://$name", content = read.bytes)
            }
            val tls = greeterOf(
                "tls:",
                "  identity:",
                "    certificates: $CERTIFICATES",
                "    key: $KEY",
                "  anchors: [$ANCHOR]",
                "  serverName: greetings.internal",
            )
            ground.file(path = FILE, content = tls)
            val (greeted, _) = ground.started(CONFIG, SEALED)
            greeted.settings.tls shouldNotBe null
            val read = materials.read(MaterialRef(KEY), Int.MAX_VALUE) as MaterialRead.Found
            ground.file(path = "secrets://$KEY", content = read.bytes, permissions = SHARED)
            val refused = ground.ran(CONFIG, SEALED, CHECK)
            refused.code shouldBe LaunchExit.CONFIGURATION
            refused.errors shouldContain "/greeter/tls/identity"
            val missing = MemoryGround()
            missing.file(path = FILE, content = tls)
            missing.ran(CONFIG, CHECK).errors shouldContain "/greeter/tls/identity"
        }
    }

    context("the profile production") {
        test("refuses the profile mock and a section that turns TLS off") {
            val ground = MemoryGround()
            ground.file(path = FILE, content = greeterOf("isPlaintext: true"))
            val exit = ground.ran(CONFIG, PRODUCTION, "--profile=mock", CHECK)
            exit.code shouldBe LaunchExit.CONFIGURATION
            exit.errors shouldContain "refuses the profile mock"
            exit.errors shouldContain "/greeter: turns TLS off"
        }

        test("is suggested for a profile without a file, whose warning a normal start logs") {
            val ground = MemoryGround()
            ground.file(path = STAGING_FILE, content = greeterOf(STAGED))
            val mistyped = "--profile=prodution"
            val checked = ground.ran(CONFIG, mistyped, "--profile=staging", CHECK)
            val warning = "application.prodution.yaml, so prodution changes nothing; did you mean production?"
            val lines = checked.errors.trim().lines()
            lines.size shouldBe 1
            checked.errors shouldContain warning
            val logging = RecordingLogging()
            val greeted = CompletableDeferred<Greeted>()
            coroutineScope {
                val running = async {
                    ground.ran(CONFIG, mistyped) { settings ->
                        install(loggingAddon(logging))
                        install(greeter(greeted), settings[GreeterSection])
                    }
                }
                val found = greeted.await()
                found.shutdown.initiate()
                running.await().code shouldBe LaunchExit.SUCCESS
            }
            logging.messages.count { message -> warning in message } shouldBe 1
        }

        test("tells the service which profiles are active") {
            val (_, mock) = MemoryGround().started("--profile=mock")
            mock.isMock shouldBe true
            mock.isProduction shouldBe false
            val (_, production) = MemoryGround().started(PRODUCTION)
            production.isProduction shouldBe true
            production.isMock shouldBe false
        }
    }

    context("the inspection of the configuration") {
        test("shows the effective configuration with every secret masked and its fingerprint") {
            val ground = MemoryGround(mapOf(PHRASE_VARIABLE to PHRASE))
            ground.file(path = FILE, content = greeterOf("greeting: shown", "token: \${env:GREETER_PHRASE}"))
            val exit = ground.ran(CONFIG, PRINT)
            exit.code shouldBe LaunchExit.SUCCESS
            exit.output shouldContain "greeter:"
            exit.output shouldContain "  greeting: shown"
            exit.output shouldContain "# fingerprint: sha256:"
            exit.output shouldNotContain PHRASE
            ground.ran(CONFIG, PRINT).output shouldBe exit.output
        }

        test("gives the same fingerprint to the same configuration and another to a changed one") {
            val first = MemoryGround()
            first.file(path = FILE, content = greeterOf("greeting: same"))
            val second = MemoryGround()
            second.file(path = FILE, content = greeterOf("greeting: same"))
            val changed = MemoryGround()
            changed.file(path = FILE, content = greeterOf("greeting: other"))
            val (_, firstSettings) = first.started(CONFIG)
            val (_, secondSettings) = second.started(CONFIG)
            val (_, changedSettings) = changed.started(CONFIG)
            firstSettings.fingerprint shouldBe secondSettings.fingerprint
            changedSettings.fingerprint shouldNotBe firstSettings.fingerprint
        }

        test("explains a value and where it came from") {
            val ground = MemoryGround()
            ground.file(path = FILE, content = greeterOf("greeting: explained"))
            val exit = ground.ran(CONFIG, "--explain=greeter/greeting")
            exit.code shouldBe LaunchExit.SUCCESS
            exit.output shouldContain "value: explained"
            exit.output shouldContain "origin: Document"
            val overridden = ground.ran(CONFIG, CLI_GREETING, "--explain=/greeter/greeting")
            overridden.output shouldContain "origin: Override"
            val unknown = ground.ran(CONFIG, "--explain=other/value")
            unknown.code shouldBe LaunchExit.CONFIGURATION
            unknown.output.shouldBeEmpty()
        }

        test("checks the configuration without starting the service") {
            val ground = MemoryGround()
            ground.file(path = FILE, content = greeterOf("greeting: checked"))
            val exit = ground.ran(CONFIG, CHECK) { _ -> error("The service must not be assembled") }
            exit.code shouldBe LaunchExit.SUCCESS
            exit.output shouldContain "# section greeter: config-0://application.yaml (Root)"
            exit.output shouldContain "# ready"
            exit.errors.shouldBeEmpty()
        }

        test("writes the schema of every section into a directory") {
            val ground = MemoryGround()
            val exit = ground.ran("--schema=/tmp/schema")
            exit.code shouldBe LaunchExit.SUCCESS
            val written = exit.output.lines()
            written.any { line -> line.endsWith("index.json") } shouldBe true
            written.any { line -> "greeter" in line } shouldBe true
        }
    }

    context("the service") {
        test("ends with the code of a configuration when its assembly fails") {
            val exit = MemoryGround().ran { _ -> error("broken") }
            exit.code shouldBe LaunchExit.CONFIGURATION
            exit.errors shouldContain "IllegalStateException"
        }

        test("may wait for something outside before it is described") {
            val greeted = CompletableDeferred<Greeted>()
            val exit = coroutineScope {
                val enrolled = async { "from-outside" }
                val running = async {
                    launch(
                        arguments = emptyList(),
                        scope = this,
                        dispatcher = testDispatcher(),
                        ground = MemoryGround(),
                    ) {
                        name = NAME
                        version = SemanticVersion.parse(VERSION)
                        sections(GreeterSection)
                        kortex { settings ->
                            val greeting = enrolled.await()
                            kaddon { install(greeter(greeted), settings[GreeterSection]) { this.greeting = greeting } }
                        }
                    }
                }
                val found = greeted.await()
                found.settings.greeting shouldBe "from-outside"
                found.shutdown.initiate()
                running.await()
            }
            exit.code shouldBe LaunchExit.SUCCESS
        }

        test("ends with the code of a software failure when it fails to start") {
            val failing = createAddon(id = "com.acme.failing") { start { error("broken") } }
            val exit = MemoryGround().ran { _ -> install(failing) }
            exit.code shouldBe LaunchExit.SOFTWARE
            exit.errors shouldContain "failing"
        }

        test("names the reason with which an addon refuses to start, and never the message of another failure") {
            val refusing = createAddon(id = "com.acme.refusing") {
                start { explained { throw StartRefusedException("the ledger is closed") } }
            }
            val refused = MemoryGround().ran { _ -> install(refusing) }
            refused.code shouldBe LaunchExit.SOFTWARE
            refused.errors shouldContain "cause=StartRefusedException): the ledger is closed"
            val logging = RecordingLogging()
            val failing = createAddon(id = "com.acme.failing") { start { explained { error(PHRASE) } } }
            val failed = MemoryGround().ran { _ ->
                install(loggingAddon(logging))
                install(failing)
            }
            failed.code shouldBe LaunchExit.SOFTWARE
            failed.errors shouldNotContain PHRASE
            logging.logger.records.any { record -> "startup" in record.fields.toString() } shouldBe true
        }
    }
})
