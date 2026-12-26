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

package com.davils.kortex.network.client.internal

import io.ktor.client.plugins.api.ClientPlugin
import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.util.AttributeKey

private const val NAME: String = "KortexMeshOnly"

internal val meshOnlyKey: AttributeKey<Unit> = AttributeKey(NAME)

internal val meshOnlyPlugin: ClientPlugin<Unit> = createClientPlugin(NAME) {
    onRequest { request, _ -> request.attributes.put(meshOnlyKey, Unit) }
}
