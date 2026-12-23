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

package com.davils.kortex.core.fixture

import com.davils.kore.core.validation.report.ValidationException
import com.davils.kore.core.version.SemanticVersion
import com.davils.kortex.core.Service
import com.davils.kortex.core.ServiceBuilder
import com.davils.kortex.core.kortex
import kotlinx.coroutines.CoroutineScope

internal const val NAME: String = "orders"

internal fun described(scope: CoroutineScope, configure: ServiceBuilder.() -> Unit = {}): Service = kortex(scope) {
    named()
    configure()
}

internal fun ServiceBuilder.named() {
    identity {
        name = NAME
        version = SemanticVersion(major = 1, minor = 2, patch = 3)
    }
}

internal fun problemsOf(scope: CoroutineScope, configure: ServiceBuilder.() -> Unit): Map<String, String> {
    val refusal = try {
        val accepted = kortex(scope = scope, configure = configure)
        error("The description was accepted: $accepted")
    } catch (refused: ValidationException) {
        refused
    }
    return refusal.report.violations.associate { found -> found.path.toString() to found.code.value }
}
