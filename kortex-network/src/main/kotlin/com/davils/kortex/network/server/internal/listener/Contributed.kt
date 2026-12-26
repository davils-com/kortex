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

package com.davils.kortex.network.server.internal.listener

import com.davils.kortex.network.server.AuthorizerContribution
import com.davils.kortex.network.server.Exposure
import com.davils.kortex.network.server.MeshAuthorizer
import com.davils.kortex.network.server.OperationGuard
import com.davils.kortex.network.server.RouteContribution

internal class Contributed(
    val routes: List<RouteContribution>,
    val authorizers: List<MeshAuthorizer> = emptyList(),
    val guards: List<OperationGuard> = emptyList(),
    private val credentials: List<AuthorizerContribution> = emptyList(),
) {
    fun credentialsOn(exposure: Exposure): List<AuthorizerContribution> =
        credentials.filter { contribution -> exposure in contribution.exposures }
}
