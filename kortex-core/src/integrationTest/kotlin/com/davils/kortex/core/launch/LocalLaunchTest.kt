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
import com.davils.kortex.core.launch.fixture.stopping
import com.davils.kortex.core.launch.fixture.written
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

private const val NAME: String = "echoes"
private const val VERSION: String = "1.0.0"
private const val FILE: String = "application.yaml"
private const val PHRASE: String = "phrase-for-tests"
private const val CHECK: String = "--check"
private const val PHRASE_FILE: String = "token"
private const val ECHO: String = "echo:\n"
private const val GREETING: String = "  greeting: from-disk\n"
private const val PHRASE_LINE: String = "  token: \${file:token}\n"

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
            val exit = echoes(configOf(config), secretsOf(secrets), "--print-config")
            exit.code shouldBe LaunchExit.SUCCESS
            exit.output shouldContain "greeting: from-disk"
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
            val exit = echoes("--config=$config", "--print-config")
            exit.output shouldNotContain "from-outside"
            exit.code shouldBe LaunchExit.CONFIGURATION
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
