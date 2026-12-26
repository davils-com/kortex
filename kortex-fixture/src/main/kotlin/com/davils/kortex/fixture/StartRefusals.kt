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

package com.davils.kortex.fixture

import com.davils.kaddon.core.HostBuilder
import com.davils.kaddon.core.addon.createAddon
import com.davils.knot.failure.sink.FailureSink
import com.davils.kore.core.failure.attempted
import com.davils.kore.core.validation.report.ValidationException
import com.davils.kortex.core.extension.ServiceFailureSinks
import com.davils.kortex.core.extension.StartRefusedException
import com.davils.kortex.testing.withTestService
import java.util.concurrent.CopyOnWriteArrayList

public suspend fun refusalOf(configure: HostBuilder.() -> Unit): String {
    val reasons = CopyOnWriteArrayList<String>()
    val sink = FailureSink { report ->
        val cause = report.failure.cause
        val invalid = cause as? ValidationException
        val reason = (cause as? StartRefusedException)?.reason ?: invalid?.message
        reason?.let { found -> reasons += found }
    }
    val witness = createAddon(id = "com.davils.kortex.fixture.witness") {
        extend(ServiceFailureSinks, sink)
        start { }
    }
    val started = attempted {
        withTestService(
            configure = {
                kaddon {
                    install(witness)
                    configure()
                }
            },
        ) { }
    }
    val failure = started.exceptionOrNull()
    check(failure != null && reasons.isNotEmpty()) { "No addon refused the start: ${failure ?: "it started"}" }
    return reasons.joinToString(separator = "; ")
}
