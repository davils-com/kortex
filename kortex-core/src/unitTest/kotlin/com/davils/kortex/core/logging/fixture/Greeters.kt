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

package com.davils.kortex.core.logging.fixture

import com.davils.kaddon.core.addon.Addon
import com.davils.kaddon.core.addon.Unconfigured
import com.davils.kaddon.core.addon.UnconfiguredBuilder
import com.davils.kaddon.core.addon.createAddon
import com.davils.konfetti.core.publish.Emitter
import com.davils.kore.kheck.info
import com.davils.kortex.core.logging.EventLog
import com.davils.kortex.core.logging.EventLogs

internal const val GREETED: String = "A greeting was sent"

internal val Greeter: Addon<UnconfiguredBuilder, Unconfigured, Unit> = createAddon(id = "com.acme.greeter") {
    extend(EventLogs, EventLog(Greeted.TOPIC) { info { GREETED } })
    start { }
    started { Emitter(events, Greeted.TOPIC).emit { Greeted() } }
}

internal val SecondGreeter: Addon<UnconfiguredBuilder, Unconfigured, Unit> = createAddon(id = "com.acme.second") {
    extend(EventLogs, EventLog(Greeted.TOPIC) { info { GREETED } })
    start { }
}

internal val FailingGreeter: Addon<UnconfiguredBuilder, Unconfigured, Unit> = createAddon(id = "com.acme.failing") {
    extend(EventLogs, EventLog<Greeted>(Greeted.TOPIC) { error("A log that fails") })
    start { }
    started { Emitter(events, Greeted.TOPIC).emit { Greeted() } }
}
