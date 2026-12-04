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

package com.davils.kortex.core.flags

import com.davils.kollect.core.MeterRegistry

private const val EVALUATIONS: String = "The evaluations of the flags of the service."
private const val ERRORS: String = "The evaluations of flags that took the default because the value could not be read."

internal fun MeterRegistry.observe(evaluator: FlagEvaluator) {
    observedCounter(
        name = "kortex.flags.evaluations",
        configure = { description = EVALUATIONS },
        observe = { observe(evaluator.evaluations.toDouble()) },
    )
    observedCounter(
        name = "kortex.flags.errors",
        configure = { description = ERRORS },
        observe = { observe(evaluator.errors.toDouble()) },
    )
}
