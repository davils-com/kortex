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

package com.davils.kortex.addon.config.internal

import com.davils.kore.kheck.Logger
import com.davils.kore.kheck.info
import com.davils.kore.kheck.warn
import com.davils.kortex.addon.config.ReloadEvent

private const val SECTION: String = "section"

internal fun Logger.log(event: ReloadEvent) {
    when (event) {
        is ReloadEvent.Changed -> {
            info {
                field(name = SECTION, value = event.section)
                field(name = "keys", value = event.keys.joinToString(", "))
                "The files of a section changed"
            }
        }

        is ReloadEvent.Refused -> {
            warn {
                field(name = SECTION, value = event.section)
                field(name = "problems", value = event.problems.joinToString(", "))
                "The files of a section are not valid, it keeps its last good values"
            }
        }

        is ReloadEvent.RestartRequired -> {
            warn {
                field(name = SECTION, value = event.section)
                "The files of a section hold a change that waits for the next start"
            }
        }
    }
}
