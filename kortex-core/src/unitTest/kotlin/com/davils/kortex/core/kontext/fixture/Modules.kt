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

package com.davils.kortex.core.kontext.fixture

import com.davils.kontext.core.Module
import com.davils.kontext.core.module
import com.davils.kortex.core.kontext.Profiles

internal val payments: Module = module("test.payments") {
    variant(Profiles.LIVE) {
        singleAsync<Payments> {
            val gateway = await<Gateway>()
            Payments { amount -> "${gateway.host}:$amount" }
        }
    }
    variant(Profiles.MOCK) { single<Payments> { Payments { amount -> "mock:$amount" } } }
}

internal val gateways: Module = module("test.gateways") { single { Gateway("other.example") } }

internal val broken: Module = module("test.broken") {
    single(eager = true, close = { _: Ledger -> error("broken") }) { Ledger("broken") }
}

internal fun closing(closes: Closes): Module = module("test.closing") {
    single(eager = true, close = { counted: Closes -> counted.closed() }) { closes }
}
