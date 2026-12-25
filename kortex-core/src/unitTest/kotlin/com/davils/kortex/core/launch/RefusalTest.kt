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
import com.davils.konfig.core.configuration
import com.davils.kore.core.version.SemanticVersion
import com.davils.kortex.core.configuration.Section
import com.davils.kortex.core.configuration.fixture.GatewayModel
import com.davils.kortex.core.configuration.install
import com.davils.kortex.core.configuration.section
import com.davils.kortex.core.launch.fixture.ANCHOR
import com.davils.kortex.core.launch.fixture.Greeted
import com.davils.kortex.core.launch.fixture.GreeterBuilder
import com.davils.kortex.core.launch.fixture.GreeterModel
import com.davils.kortex.core.launch.fixture.GreeterSection
import com.davils.kortex.core.launch.fixture.MemoryGround
import com.davils.kortex.core.launch.fixture.UNBOUND
import com.davils.kortex.core.launch.fixture.greeter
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
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope

private const val VERSION: String = "1.0.0"
private const val NAME: String = "refusals"
private const val FILE: String = "config-0://application.yaml"
private const val CONFIG: String = "--config=/etc/refusals"
private const val SEALED: String = "--secrets=/run/secrets"
private const val CHECK: String = "--check"
private const val SCHEMA: String = "--schema=/srv/schema"
private const val SERVICE: String = "10.0.0.11"
private const val LINE: String = "\n"
private const val PORT_VARIABLE: String = "KORTEX_GREETER_PORT"
private const val ANCHORS_AT: String = "/greeter/tls/anchors"
private const val GREETER_LINE: String = "greeter:"
private const val TLS_LINE: String = "tls:"
private const val ANCHORS_LINE: String = "  anchors: [$ANCHOR]"
private const val MOST_FILES: Int = 16
private const val MOST_OVERRIDES: Int = 256
private const val LARGE: Int = 2 * 1024 * 1024

private val OtherSection: Section<GreeterModel, GreeterBuilder> = section(configuration<GreeterModel>("other")) { }

private val DemandingSection: Section<GatewayModel, GreeterBuilder> =
    section(configuration<GatewayModel>("gateway")) { }

private fun testDispatcher(dispatcher: CoroutineDispatcher = Dispatchers.IO): CoroutineDispatcher = dispatcher

private fun greeterOf(vararg lines: String): String {
    val indented = lines.joinToString(separator = LINE) { line -> "  $line" }
    return yamlOf(GREETER_LINE, indented)
}

private suspend fun MemoryGround.ran(
    vararg arguments: String,
    assemble: HostBuilder.(Settings) -> Unit = {},
): LaunchExit = ranWith(arguments.toList(), assemble)

private suspend fun MemoryGround.ranWith(
    arguments: List<String>,
    assemble: HostBuilder.(Settings) -> Unit = {},
): LaunchExit = coroutineScope {
    launch(arguments = arguments, scope = this, dispatcher = testDispatcher(), ground = this@ranWith) {
        name = NAME
        version = SemanticVersion.parse(VERSION)
        sections(GreeterSection)
        kortex { settings -> kaddon { assemble(settings) } }
    }
}

class RefusalTest : FunSpec({
    context("the command line") {
        test("refuses a profile that is no name or is named twice, too many files and too many overrides") {
            val ground = MemoryGround()
            listOf("--profile=Production", "--profile=production, staging", "--profile=../staging").forEach { wrong ->
                val exit = ground.ran(CONFIG, wrong, CHECK)
                exit.code shouldBe LaunchExit.USAGE
                exit.errors shouldContain "--profile"
            }
            val twice = ground.ran(CONFIG, "--profile=staging,staging", CHECK)
            twice.code shouldBe LaunchExit.USAGE
            twice.errors shouldContain "names a profile twice"
            val directories = List(MOST_FILES) { index -> "/etc/refusals/$index" }
            val configs = "--config=${directories.joinToString(separator = ",")}"
            ground.ran(configs, CHECK).code shouldBe LaunchExit.SUCCESS
            val crowded = ground.ran(configs, "--profile=staging", CHECK)
            crowded.code shouldBe LaunchExit.USAGE
            crowded.errors shouldContain "at most $MOST_FILES are read"
            val overrides = List(MOST_OVERRIDES + 1) { index -> "--set=greeter/labels/l$index=v" }
            val overridden = ground.ranWith(overrides + CHECK)
            overridden.code shouldBe LaunchExit.USAGE
            overridden.errors shouldContain "--set"
        }
    }

    context("what the configuration does not reach") {
        test("refuses an option without a directory and never means the working directory") {
            listOf("--config=", "--secrets=", SCHEMA.substringBefore("/")).forEach { empty ->
                val exit = MemoryGround().ran(empty, CHECK)
                exit.code shouldBe LaunchExit.USAGE
                exit.errors shouldContain "names no directory: ${empty.dropLast(1)}"
            }
            listOf(listOf("-c", ""), listOf("--config", " "), listOf("-c=")).forEach { empty ->
                MemoryGround().ranWith(empty + CHECK).errors shouldContain "names no directory: --config"
            }
        }

        test("warns of an unknown section of a file and names the one that was meant") {
            val ground = MemoryGround()
            ground.file(path = FILE, content = yamlOf(GREETER_LINE, "  port: 1", "x-shared: 1", "greter:", "  port: 2"))
            val exit = ground.ran(CONFIG, CHECK)
            exit.code shouldBe LaunchExit.SUCCESS
            exit.errors.trim() shouldBe
                """warning: config:$FILE:4:1: "greter" is no section of the application; did you mean greeter?"""
        }

        test("warns of a variable that sets nothing, but not of those Kubernetes makes for a service") {
            val links = mapOf(
                "KORTEX_GREETER_SERVICE_HOST" to SERVICE,
                "KORTEX_GREETER_SERVICE_PORT_HTTPS" to "8443",
                "KORTEX_GREETER_PORT_8443_TCP_ADDR" to SERVICE,
                "KORTEX_GREETER_WEB_PORT" to "tcp://$SERVICE:8443",
                "KORTEX_CONFIG" to "/etc/refusals",
            )
            val used = mapOf("KORTEX_GREETER_TLS__SERVER_NAME" to "greeter.internal")
            val exit = MemoryGround(links + used + mapOf("KORTEX_GREETER_GREETNG" to "typo")).ran(CHECK)
            exit.code shouldBe LaunchExit.SUCCESS
            exit.errors.trim() shouldBe "warning: the environment variable KORTEX_GREETER_GREETNG sets no value of a " +
                "section; did you mean KORTEX_GREETER_GREETING?"
        }

        test("suggests nothing for a name that resembles none and leaves reserved keys alone") {
            val ground = MemoryGround(mapOf("KORTEX_GREETER_UNRELATED_THING" to "1"))
            ground.file(path = FILE, content = yamlOf("\$schema: greeter.json", "warehouses: {}"))
            val exit = ground.ran(CONFIG, CHECK)
            exit.code shouldBe LaunchExit.SUCCESS
            exit.errors.trim().lines() shouldBe listOf(
                """warning: config:$FILE:2:1: "warehouses" is no section of the application""",
                "warning: the environment variable KORTEX_GREETER_UNRELATED_THING sets no value of a section",
            )
        }

        test("names the variable of a value it refuses and the service of Kubernetes it may come from") {
            val exit = MemoryGround(mapOf(PORT_VARIABLE to "tcp://$SERVICE:8443")).ran(CHECK)
            exit.code shouldBe LaunchExit.CONFIGURATION
            exit.errors shouldContain "KORTEX_GREETER_PORT; Kubernetes sets such a variable"
            exit.errors shouldContain "-> /greeter/port"
            exit.errors shouldNotContain SERVICE
        }

        test("names only the variable when its value is no service of Kubernetes") {
            val exit = MemoryGround(mapOf(PORT_VARIABLE to "many")).ran(CHECK)
            exit.code shouldBe LaunchExit.CONFIGURATION
            exit.errors shouldContain "$PORT_VARIABLE -> /greeter/port"
        }

        test("names the command line and the variables among the sources of a section") {
            val variable = mapOf(PORT_VARIABLE to "7")
            MemoryGround(variable).ran("--set=greeter/greeting=cli", CHECK).output shouldContain
                "# section greeter: KORTEX_GREETER_PORT, --set"
            MemoryGround().ran(CHECK).output shouldContain "# section greeter: defaults"
        }
    }

    context("the place of a problem") {
        test("is the line and the column of the file") {
            val ground = MemoryGround()
            ground.file(path = FILE, content = yamlOf("# first", "", GREETER_LINE, "  greeting: fine", "  port: many"))
            ground.ran(CONFIG, CHECK).errors shouldContain "config:$FILE:5:9 -> /greeter/port"
        }

        test("is named once for a file that is no YAML") {
            val ground = MemoryGround()
            ground.file(path = FILE, content = listOf(GREETER_LINE, "\tport: 1").joinToString(LINE))
            val lines = coroutineScope {
                val exit = launch(
                    arguments = listOf(CONFIG, CHECK),
                    scope = this,
                    dispatcher = testDispatcher(),
                    ground = ground,
                ) {
                    name = NAME
                    version = SemanticVersion.parse(VERSION)
                    sections(GreeterSection, OtherSection)
                    kortex { }
                }
                exit.errors.trim().lines()
            }
            lines.size shouldBe 1
            lines.single() shouldContain "config:$FILE:2:"
        }
    }

    context("the files of the configuration") {
        test("refuses an override that is no JSON pointer") {
            MemoryGround().ran("--set=~2=1", CHECK).errors shouldContain "--set #1"
        }

        test("refuses a file of a newer version") {
            val ground = MemoryGround()
            ground.file(path = FILE, content = greeterOf("\$version: 99"))
            val exit = ground.ran(CONFIG, CHECK)
            exit.code shouldBe LaunchExit.CONFIGURATION
            exit.errors shouldContain "newer than"
        }

        test("refuses a text that is no YAML") {
            val ground = MemoryGround()
            ground.file(path = FILE, content = "greeter: [unclosed")
            val exit = ground.ran(CONFIG, CHECK)
            exit.code shouldBe LaunchExit.CONFIGURATION
            exit.errors shouldContain "config:$FILE:1:"
        }

        test("refuses a file larger than its limit") {
            val ground = MemoryGround()
            ground.file(path = FILE, content = greeterOf("greeting: ${"x".repeat(LARGE)}"))
            val exit = ground.ran(CONFIG, CHECK)
            exit.code shouldBe LaunchExit.CONFIGURATION
            exit.errors shouldContain "konfig.store.too-large"
        }

        test("names the command line as the place of an override it refuses") {
            val exit = MemoryGround().ran("--set=greeter/port=many", CHECK)
            exit.code shouldBe LaunchExit.CONFIGURATION
            exit.errors shouldContain "--set -> /greeter/port"
        }

        test("refuses a file it cannot read") {
            val ground = MemoryGround()
            ground.file(path = "$FILE/inside", content = "")
            val exit = ground.ran(CONFIG, CHECK)
            exit.code shouldBe LaunchExit.CONFIGURATION
            exit.errors shouldContain "cannot be read"
        }

        test("keeps an unknown key a warning even in production") {
            val ground = MemoryGround()
            ground.file(path = FILE, content = greeterOf("unknown: 1"))
            val exit = ground.ran(CONFIG, "--profile=production", CHECK)
            exit.code shouldBe LaunchExit.SUCCESS
            exit.output shouldContain "# warning"
        }

        test("ends with the code of a wrong command line when a directory cannot be mounted") {
            val exit = MemoryGround(isMountable = false).ran(CONFIG)
            exit.code shouldBe LaunchExit.USAGE
            exit.errors shouldContain "cannot be mounted"
        }
    }

    context("the preparation of a section") {
        test("reports a name the code did not bind") {
            val ground = MemoryGround()
            ground.file(path = FILE, content = greeterOf("greeting: $UNBOUND"))
            val exit = ground.ran(CONFIG, CHECK)
            exit.code shouldBe LaunchExit.CONFIGURATION
            exit.errors shouldContain "/greeter/greeting: names what the code"
        }

        test("reports key material that cannot be read or breaks a rule of TLS") {
            val ground = MemoryGround()
            ground.file(path = "secrets://greeter/ca.pem/inside", content = "")
            ground.file(path = FILE, content = greeterOf(TLS_LINE, ANCHORS_LINE))
            val unreadable = ground.ran(CONFIG, SEALED, CHECK)
            unreadable.code shouldBe LaunchExit.CONFIGURATION
            unreadable.errors shouldContain ANCHORS_AT
            val escaping = MemoryGround()
            escaping.file(path = FILE, content = greeterOf(TLS_LINE, "  anchors: [../escape.pem]"))
            escaping.ran(CONFIG, SEALED, CHECK).errors shouldContain ANCHORS_AT
            val pki = TestPki.create()
            val materials = MemoryMaterials()
            materials.anchor(ANCHOR, pki.anchor)
            val read = materials.read(MaterialRef(ANCHOR), Int.MAX_VALUE)
            val trusted = MemoryGround()
            trusted.file(
                path = "secrets://$ANCHOR",
                content = (read as MaterialRead.Found).bytes,
            )
            trusted.file(
                path = FILE,
                content = greeterOf(TLS_LINE, ANCHORS_LINE, "  serverName: \"not a name\""),
            )
            val refused = trusted.ran(CONFIG, SEALED, CHECK)
            refused.code shouldBe LaunchExit.CONFIGURATION
            refused.errors shouldContain "/greeter/tls"
        }

        test("refuses a secret file that escapes its directory or is missing") {
            val ground = MemoryGround()
            ground.file(path = FILE, content = greeterOf("token: \${file:../escape}"))
            ground.ran(CONFIG, SEALED, CHECK).errors shouldContain "/greeter/token"
            val missing = MemoryGround()
            missing.file(path = FILE, content = greeterOf("token: \${file:missing}"))
            missing.ran(CONFIG, SEALED, CHECK).errors shouldContain "/greeter/token"
        }
    }

    context("the assembly of the service") {
        test("reports the problems of an addon with their codes") {
            val greeted = CompletableDeferred<Greeted>()
            val exit = MemoryGround().ran { settings ->
                install(greeter(greeted), settings[GreeterSection]) { greeting = "" }
            }
            exit.code shouldBe LaunchExit.CONFIGURATION
            exit.errors shouldContain "must not be blank"
        }

        test("refuses a section the application did not declare") {
            val exit = MemoryGround().ran { settings -> settings[OtherSection] }
            exit.code shouldBe LaunchExit.CONFIGURATION
            exit.errors shouldContain "IllegalArgumentException"
        }
    }

    context("the inspection") {
        test("refuses to explain a pointer that is no JSON pointer") {
            val exit = MemoryGround().ran("--explain=greeter/~2")
            exit.code shouldBe LaunchExit.CONFIGURATION
            exit.errors shouldContain "--explain"
        }

        test("explains a value that is not set") {
            MemoryGround().ran("--explain=greeter/tls/anchors/0").output shouldContain "value: "
            val exit = MemoryGround().ran("--explain=greeter/token")
            exit.code shouldBe LaunchExit.SUCCESS
            exit.output shouldContain "value: null"
        }
    }

    context("the key material") {
        test("refuses a name that names no file and a file larger than its limit") {
            val empty = MemoryGround()
            empty.file(path = FILE, content = greeterOf(TLS_LINE, "  anchors: [.]"))
            empty.ran(CONFIG, SEALED, CHECK).errors shouldContain ANCHORS_AT
            val absent = MemoryGround()
            absent.file(path = FILE, content = greeterOf(TLS_LINE, ANCHORS_LINE))
            absent.ran(CONFIG, SEALED, CHECK).errors shouldContain ANCHORS_AT
            val large = MemoryGround()
            large.file(path = "secrets://$ANCHOR", content = "x".repeat(LARGE))
            large.file(path = FILE, content = greeterOf(TLS_LINE, ANCHORS_LINE))
            large.ran(CONFIG, SEALED, CHECK).errors shouldContain ANCHORS_AT
        }
    }

    context("the schemas") {
        test("refuses a directory whose lock of versions it cannot read") {
            val ground = MemoryGround()
            ground.file(path = "schema://versions.lock/inside", content = "")
            val exit = ground.ran(SCHEMA)
            exit.code shouldBe LaunchExit.CONFIGURATION
            exit.errors shouldContain "--schema"
        }

        test("reports a catalog it cannot write") {
            val ground = MemoryGround()
            ground.file(path = "schema://index.json/inside", content = "")
            val exit = ground.ran(SCHEMA)
            exit.code shouldBe LaunchExit.CONFIGURATION
            exit.errors shouldContain "--schema: Failed"
        }

        test("refuses to write over a catalog it cannot read") {
            val ground = MemoryGround()
            ground.file(path = "schema://index.json", content = "not json")
            ground.file(path = "schema://versions.lock", content = "not a lock")
            val exit = ground.ran(SCHEMA)
            exit.code shouldBe LaunchExit.CONFIGURATION
            exit.errors shouldContain "--schema"
        }

        test("writes them for a section that needs values nobody gave") {
            val exit = coroutineScope {
                launch(
                    arguments = listOf(SCHEMA),
                    scope = this,
                    dispatcher = testDispatcher(),
                    ground = MemoryGround(),
                ) {
                    name = NAME
                    version = SemanticVersion.parse(VERSION)
                    sections(DemandingSection)
                    kortex { }
                }
            }
            exit.code shouldBe LaunchExit.SUCCESS
            exit.errors shouldBe ""
            exit.output shouldContain "index.json"
        }

        test("refuses a new version that breaks a released one") {
            val ground = MemoryGround()
            ground.ran(SCHEMA).code shouldBe LaunchExit.SUCCESS
        }
    }
})
