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

package com.davils.kortex.example

import com.davils.kaddon.core.HostBuilder
import com.davils.kheck.core.format.json.json
import com.davils.kheck.core.sink.console.console
import com.davils.kortex.core.configuration.install
import com.davils.kortex.core.launch.Settings
import com.davils.kortex.core.logging.Logging
import com.davils.kortex.core.logging.LoggingSection
import com.davils.kortex.core.process.Process
import com.davils.kortex.network.server.standard.Health
import com.davils.kortex.network.server.standard.Info
import com.davils.kortex.network.server.standard.Metrics

internal fun HostBuilder.standards(settings: Settings) {
    install(Logging, settings[LoggingSection]) { kheck { console { format = json() } } }
    install(Process)
    install(Health)
    install(Info)
    install(Metrics)
}
