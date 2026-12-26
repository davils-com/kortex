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

package com.davils.kortex.core.end.fixture

import com.davils.kaddon.core.addon.createAddon
import com.davils.kore.core.version.SemanticVersion
import com.davils.kortex.core.kortex
import com.davils.kortex.core.process.Process
import kotlinx.coroutines.launch

internal const val FATAL: String = "fatal"
internal const val UNSTARTED: String = "unstarted"
internal const val ORDERLY: String = "orderly"

private fun endingBy(way: String) = createAddon<Unit>(id = "com.acme.ending") {
    start {
        check(way != UNSTARTED) { "The port is taken" }
        scope.launch {
            if (way == FATAL) throw OutOfMemoryError("synthetic")
            val _ = shutdown.initiate()
        }
    }
}

internal suspend fun main(arguments: Array<String>) {
    val service = kortex {
        identity {
            name = "ending"
            version = SemanticVersion.parse("1.0.0")
        }
        kaddon {
            install(Process)
            install(endingBy(arguments.first()))
        }
    }
    val _ = service.run()
}
