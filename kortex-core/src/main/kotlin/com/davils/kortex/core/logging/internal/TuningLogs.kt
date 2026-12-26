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

package com.davils.kortex.core.logging.internal

import com.davils.kore.kheck.Logger
import com.davils.kore.kheck.warn
import com.davils.kortex.core.tuning.TuningEvent

internal fun Logger.log(event: TuningEvent) {
    when (event) {
        is TuningEvent.PatchRefused -> {
            warn {
                field(name = "section", value = event.section)
                field(name = "source", value = event.source)
                field(name = "revision", value = event.revision.toString())
                field(name = "problems", value = event.problems.joinToString(", "))
                "A section refused a patch and keeps its last valid value"
            }
        }
    }
}
