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

package com.davils.kortex.example.operator

import com.davils.kaddon.core.addon.Addon
import com.davils.kaddon.core.addon.AddonContext
import com.davils.kaddon.core.addon.AddonSetup
import com.davils.kaddon.core.addon.Dependency
import com.davils.kaddon.core.addon.Unconfigured
import com.davils.kaddon.core.addon.UnconfiguredBuilder
import com.davils.kaddon.core.addon.createAddon
import com.davils.kore.core.failure.attempted
import kotlinx.coroutines.launch

internal fun <T : Any> errand(
    notes: Notes,
    needs: AddonSetup<*, *>.() -> Dependency<T>,
    work: suspend AddonContext.(T) -> Unit,
): Addon<UnconfiguredBuilder, Unconfigured, Notes> = createAddon(id = "com.davils.kortex.example.errand") {
    val needed = needs()
    start { notes }
    started {
        scope.launch {
            val worked = attempted { work(this@started, needed.get()) }
            worked.onFailure { failure -> notes.refuse("the command failed: ${failure.javaClass.simpleName}") }
            shutdown.initiate()
        }
    }
}
