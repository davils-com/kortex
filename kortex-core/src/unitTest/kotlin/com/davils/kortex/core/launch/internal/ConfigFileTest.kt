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

package com.davils.kortex.core.launch.internal

import com.davils.kortex.fixture.configuration.yamlOf
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private const val NAME: String = "application.yaml"
private const val SERVER: String = "server"
private const val SERVER_LINE: String = "server:"
private const val PORT_LINE: String = "  port: 1"

class ConfigFileTest : FunSpec({
    context("a file of the configuration") {
        test("names its sections with their places and only those written as plain text") {
            ConfigFile(name = NAME, text = yamlOf(SERVER_LINE, PORT_LINE, "? [a, b]", ": 1", "etcd: {}")).keys shouldBe
                mapOf(SERVER to "$NAME:1:1", "etcd" to "$NAME:5:1")
        }

        test("has no section when it is empty, holds a list or is no YAML") {
            listOf("", "- server", "server: [").forEach { text ->
                ConfigFile(name = NAME, text = text).keys shouldBe emptyMap()
            }
        }

        test("finds the place of a value, of the nearest entry around one that is missing, and none without content") {
            val file = ConfigFile(name = NAME, text = yamlOf("# first", SERVER_LINE, PORT_LINE))
            file.placeOf(listOf(SERVER, "port")) shouldBe "$NAME:3:9"
            file.placeOf(listOf(SERVER, "tls", "anchors")) shouldBe "$NAME:3:3"
            ConfigFile(name = NAME, text = "").placeOf(listOf(SERVER)) shouldBe NAME
        }

        test("is its name alone when nobody could read it") {
            ConfigFiles(emptyMap()).of(NAME).syntaxPlace shouldBe NAME
        }

        test("finds the place where it stops being YAML") {
            ConfigFile(name = NAME, text = yamlOf(SERVER_LINE, "\tport: 1")).syntaxPlace shouldBe "$NAME:2:1"
            ConfigFile(name = NAME, text = "server: {}").syntaxPlace shouldBe NAME
        }
    }
})
