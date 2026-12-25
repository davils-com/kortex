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

package com.davils.kortex.core.end

import com.davils.knot.shutdown.exit.ExitCode
import com.davils.kortex.core.end.fixture.FATAL
import com.davils.kortex.core.end.fixture.ORDERLY
import com.davils.kortex.core.end.fixture.UNSTARTED
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.future.await
import java.lang.management.ManagementFactory

private const val MAIN: String = "com.davils.kortex.core.end.fixture.EndingKt"

private suspend fun exitCodeOf(way: String): ExitCode {
    val own = ProcessHandle.current().info()
    val classPath = ManagementFactory.getRuntimeMXBean().classPath
    val command = listOf(own.command().orElseThrow(), "-Xmx128m", "-classpath", classPath, MAIN, way)
    val builder = ProcessBuilder(command).redirectErrorStream(true)
    val process = builder.redirectOutput(ProcessBuilder.Redirect.DISCARD).start()
    try {
        val ended = process.onExit().await()
        return ExitCode(ended.exitValue())
    } finally {
        val _ = process.destroyForcibly()
    }
}

class ProcessEndTest : FunSpec({
    context("the process of a service whose main ignores how the service ended") {
        test("ends with the fatal exit code after a fatal failure") {
            exitCodeOf(FATAL) shouldBe ExitCode.SOFTWARE
        }

        test("ends with the fatal exit code after a start that failed") {
            exitCodeOf(UNSTARTED) shouldBe ExitCode.SOFTWARE
        }

        test("ends with success after an orderly shutdown") {
            exitCodeOf(ORDERLY) shouldBe ExitCode.SUCCESS
        }
    }
})
