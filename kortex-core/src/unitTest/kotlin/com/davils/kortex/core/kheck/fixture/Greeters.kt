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

package com.davils.kortex.core.kheck.fixture

import com.davils.konfetti.core.publish.Emitter
import com.davils.kore.kheck.error
import com.davils.kore.kheck.info
import com.davils.kortex.core.ServiceEvent
import com.davils.kortex.core.kheck.EventLog
import com.davils.kortex.core.kheck.EventLogs
import com.davils.kortex.core.plugin.Plugin
import com.davils.kortex.core.plugin.Unconfigured
import com.davils.kortex.core.plugin.UnconfiguredBuilder
import com.davils.kortex.core.plugin.createPlugin

const val GREETED: String = "A greeting was sent"

val Greeter: Plugin<UnconfiguredBuilder, Unconfigured, Unit> =
    createPlugin(name = "greeter") {
        contribute(EventLogs, EventLog(Greeted.TOPIC) { info { GREETED } })
        contribute(EventLogs, EventLog(Greeted.TOPIC) { error { "A second log of the same topic" } })
        contribute(EventLogs, EventLog(ServiceEvent.TOPIC) { error { "A log of the topic of services" } })
        start { }
        started { Emitter(events, Greeted.TOPIC).emit { Greeted() } }
    }

val FailingGreeter: Plugin<UnconfiguredBuilder, Unconfigured, Unit> =
    createPlugin(name = "failing-greeter") {
        contribute(EventLogs, EventLog<Greeted>(Greeted.TOPIC) { error("A log that fails") })
        start { }
        started { Emitter(events, Greeted.TOPIC).emit { Greeted() } }
    }
