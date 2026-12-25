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

package com.davils.kortex.core.launch.fixture

import com.davils.kaddon.core.addon.Addon
import com.davils.kaddon.core.addon.Unconfigured
import com.davils.kaddon.core.addon.UnconfiguredBuilder
import com.davils.kaddon.core.addon.createAddon
import com.davils.knot.shutdown.Shutdown
import com.davils.konfig.core.configuration
import com.davils.kortex.core.configuration.Section
import com.davils.kortex.core.configuration.section
import com.davils.krypt.tls.TlsRole
import kotlinx.coroutines.CompletableDeferred

internal val EchoSection: Section<EchoModel, UnconfiguredBuilder> =
    section(configuration<EchoModel>("echo")) { model ->
        val token = model.token?.let(::secretText)
        token?.destroy()
        val material = model.tls.takeIf { tls -> tls.identity != null }
        val _ = material?.let { tls -> context(TlsRole.Client, tls, at = "/tls") }
    }

internal fun stopping(running: CompletableDeferred<Shutdown>): Addon<UnconfiguredBuilder, Unconfigured, Unit> =
    createAddon(id = "com.acme.stopping") {
        start { running.complete(shutdown) }
    }
