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

@file:OptIn(DavilsInternal::class)

package com.davils.kortex.fixture.server

import com.davils.kaddon.core.addon.Addon
import com.davils.kaddon.core.addon.Unconfigured
import com.davils.kaddon.core.addon.UnconfiguredBuilder
import com.davils.kaddon.core.addon.createAddon
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.network.server.Listeners
import com.davils.kortex.network.server.MeshAuthorizers
import com.davils.kortex.network.server.OperationGuards
import com.davils.kortex.network.server.Routes

/**
 * Stands in for the addon `Server` in the unit tests of the addons that require it: it takes their routes, authorizers
 * and guards under the id of `Server` and binds no socket.
 *
 * @since 1.0.0
 */
public val UnboundServer: Addon<UnconfiguredBuilder, Unconfigured, Listeners> =
    createAddon(id = "com.davils.kortex.server") {
        declare(Routes)
        declare(MeshAuthorizers)
        declare(OperationGuards)
        start { Listeners() }
    }
