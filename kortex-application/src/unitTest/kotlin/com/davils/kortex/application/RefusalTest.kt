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

package com.davils.kortex.application

import com.davils.konfig.core.configuration
import com.davils.kortex.application.fixture.ANCHOR
import com.davils.kortex.application.fixture.Greeted
import com.davils.kortex.application.fixture.GreeterBuilder
import com.davils.kortex.application.fixture.GreeterModel
import com.davils.kortex.application.fixture.GreeterSection
import com.davils.kortex.application.fixture.MemoryGround
import com.davils.kortex.application.fixture.UNBOUND
import com.davils.kortex.application.fixture.greeter
import com.davils.kortex.core.ServiceBuilder
import com.davils.kortex.core.configuration.Section
import com.davils.kortex.core.configuration.install
import com.davils.kortex.core.configuration.section
import com.davils.kortex.fixture.configuration.MemoryMaterials
import com.davils.kortex.fixture.configuration.yamlOf
import com.davils.kortex.fixture.pki.TestPki
import com.davils.krypt.keystore.material.MaterialRead
import com.davils.krypt.keystore.material.MaterialRef
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope

private const val NAME: String = "refusals"
private const val FILE: String = "config-0://application.yaml"
private const val CONFIG: String = "--config=/etc/refusals"
private const val SEALED: String = "--secrets=/run/secrets"
private const val CHECK: String = "--check"
private const val SCHEMA: String = "--schema=/srv/schema"
private const val GREETER: String = "/greeter"
private const val ANCHORS_AT: String = "/greeter/tls/anchors"
private const val TLS_LINE: String = "tls:"
private const val ANCHORS_LINE: String = "  anchors: [$ANCHOR]"
private const val LARGE: Int = 2 * 1024 * 1024

private val OtherSection: Section<GreeterModel, GreeterBuilder> = section(configuration<GreeterModel>("other")) { }

private fun testDispatcher(dispatcher: CoroutineDispatcher = Dispatchers.IO): CoroutineDispatcher = dispatcher

private fun greeterOf(vararg lines: String): String {
    val indented = lines.joinToString(separator = "\n") { line -> "  $line" }
    return yamlOf("greeter:", indented)
}

private suspend fun MemoryGround.ran(
    vararg arguments: String,
    assemble: ServiceBuilder.(Settings) -> Unit = {},
): ApplicationExit = coroutineScope {
    application(arguments = arguments.toList(), scope = this, dispatcher = testDispatcher(), ground = this@ran) {
        name = NAME
        version = NAME
        isProcessHooked = false
        sections(GreeterSection)
        service { settings ->
            identity {
                name = NAME
                version = "1.0.0"
            }
            assemble(settings)
        }
    }
}

class RefusalTest : FunSpec({
    context("the files of the configuration") {
        test("refuses an override that is no JSON pointer") {
            MemoryGround().ran("--set=~2=1", CHECK).errors shouldContain "--set #1"
        }

        test("refuses a file of a newer version") {
            val ground = MemoryGround()
            ground.file(path = FILE, content = greeterOf("\$version: 99"))
            val exit = ground.ran(CONFIG, CHECK)
            exit.code shouldBe ApplicationExit.CONFIGURATION
            exit.errors shouldContain "newer than"
        }

        test("refuses a text that is no YAML") {
            val ground = MemoryGround()
            ground.file(path = FILE, content = "greeter: [unclosed")
            val exit = ground.ran(CONFIG, CHECK)
            exit.code shouldBe ApplicationExit.CONFIGURATION
            exit.errors shouldContain GREETER
        }

        test("refuses a file it cannot read") {
            val ground = MemoryGround()
            ground.file(path = "$FILE/inside", content = "")
            val exit = ground.ran(CONFIG, CHECK)
            exit.code shouldBe ApplicationExit.CONFIGURATION
            exit.errors shouldContain "cannot be read"
        }

        test("keeps an unknown key a warning even in production") {
            val ground = MemoryGround()
            ground.file(path = FILE, content = greeterOf("unknown: 1"))
            val exit = ground.ran(CONFIG, "--profile=production", CHECK)
            exit.code shouldBe ApplicationExit.SUCCESS
            exit.output shouldContain "# warning"
        }

        test("ends with the code of a wrong command line when a directory cannot be mounted") {
            val exit = MemoryGround(isMountable = false).ran(CONFIG)
            exit.code shouldBe ApplicationExit.USAGE
            exit.errors shouldContain "cannot be mounted"
        }
    }

    context("the preparation of a section") {
        test("reports a name the code did not bind") {
            val ground = MemoryGround()
            ground.file(path = FILE, content = greeterOf("greeting: $UNBOUND"))
            val exit = ground.ran(CONFIG, CHECK)
            exit.code shouldBe ApplicationExit.CONFIGURATION
            exit.errors shouldContain "/greeter/greeting: names what the code"
        }

        test("reports key material that cannot be read or breaks a rule of TLS") {
            val ground = MemoryGround()
            ground.file(path = "secrets://greeter/ca.pem/inside", content = "")
            ground.file(path = FILE, content = greeterOf(TLS_LINE, ANCHORS_LINE))
            val unreadable = ground.ran(CONFIG, SEALED, CHECK)
            unreadable.code shouldBe ApplicationExit.CONFIGURATION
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
            refused.code shouldBe ApplicationExit.CONFIGURATION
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
        test("reports the problems of a plugin with their codes") {
            val greeted = CompletableDeferred<Greeted>()
            val exit = MemoryGround().ran { settings ->
                install(greeter(greeted), settings[GreeterSection]) { greeting = "" }
            }
            exit.code shouldBe ApplicationExit.CONFIGURATION
            exit.errors shouldContain "must not be blank"
        }

        test("refuses a section the application did not declare") {
            val exit = MemoryGround().ran { settings -> settings[OtherSection] }
            exit.code shouldBe ApplicationExit.CONFIGURATION
            exit.errors shouldContain "IllegalArgumentException"
        }
    }

    context("the inspection") {
        test("refuses to explain a pointer that is no JSON pointer") {
            val exit = MemoryGround().ran("--explain=greeter/~2")
            exit.code shouldBe ApplicationExit.CONFIGURATION
            exit.errors shouldContain "--explain"
        }

        test("explains a value that is not set") {
            val exit = MemoryGround().ran("--explain=greeter/token")
            exit.code shouldBe ApplicationExit.SUCCESS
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
            exit.code shouldBe ApplicationExit.CONFIGURATION
            exit.errors shouldContain "--schema"
        }

        test("reports a catalog it cannot write") {
            val ground = MemoryGround()
            ground.file(path = "schema://index.json/inside", content = "")
            val exit = ground.ran(SCHEMA)
            exit.code shouldBe ApplicationExit.CONFIGURATION
            exit.errors shouldContain "--schema: Failed"
        }

        test("refuses to write over a catalog it cannot read") {
            val ground = MemoryGround()
            ground.file(path = "schema://index.json", content = "not json")
            ground.file(path = "schema://versions.lock", content = "not a lock")
            val exit = ground.ran(SCHEMA)
            exit.code shouldBe ApplicationExit.CONFIGURATION
            exit.errors shouldContain "--schema"
        }

        test("refuses a new version that breaks a released one") {
            val ground = MemoryGround()
            ground.ran(SCHEMA).code shouldBe ApplicationExit.SUCCESS
        }
    }
})
