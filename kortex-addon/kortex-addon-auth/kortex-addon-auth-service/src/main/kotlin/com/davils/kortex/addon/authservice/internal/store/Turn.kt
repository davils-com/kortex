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

package com.davils.kortex.addon.authservice.internal.store

import com.davils.kostgres.core.statement.statement
import com.davils.kostgres.core.transaction.Transaction

internal suspend fun Transaction.takeTurn(name: String) {
    val taken = statement("select pg_advisory_xact_lock(hashtextextended(:name, 0))") {
        text(name = "name", value = "kortex_auth.$name")
    }
    single(taken) { }.bind()
}
