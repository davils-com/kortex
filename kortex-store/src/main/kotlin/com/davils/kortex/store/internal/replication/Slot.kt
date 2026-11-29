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

package com.davils.kortex.store.internal.replication

import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.store.StoreFailure
import com.davils.kortex.store.internal.Engine
import kotlinx.coroutines.CompletableDeferred

internal class Slot<T>(private val command: Command<T>) {
    val done: CompletableDeferred<Outcome<T, StoreFailure>> = CompletableDeferred()

    fun run(engine: Engine) {
        done.complete(command.executed(engine))
    }
}
