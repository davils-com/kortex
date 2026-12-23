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

package com.davils.kortex.network.server.internal.standard

import com.davils.kaddon.core.HostIdentity
import com.davils.kortex.network.api.system.model.SystemInfo
import com.davils.kortex.network.api.system.operation.SystemInfoResponse
import com.davils.kortex.network.api.system.server.SystemInfoService

internal class IdentityInfo(identity: HostIdentity) : SystemInfoService {
    private val response: SystemInfoResponse = SystemInfoResponse.Ok(
        SystemInfo(
            name = identity.name,
            version = identity.version.toString(),
            instance = identity.instance.toString(),
        ),
    )

    override suspend fun info(): SystemInfoResponse = response
}
