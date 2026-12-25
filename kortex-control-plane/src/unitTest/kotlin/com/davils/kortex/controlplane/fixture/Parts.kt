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

package com.davils.kortex.controlplane.fixture

import com.davils.kortex.controlplane.ControlPlaneBuilder
import com.davils.kortex.controlplane.ControlPlaneEvent
import com.davils.kortex.controlplane.internal.api.Parts
import com.davils.kortex.controlplane.internal.api.Placing
import com.davils.kortex.fixture.etcd.BrokenEtcd
import com.davils.kortex.fixture.etcd.MemoryEtcd
import com.davils.kortex.fixture.etcd.withClient
import com.davils.kortex.fixture.etcd.withMemoryEtcd
import com.davils.krypt.spiffe.TrustDomain
import kotlin.time.Duration.Companion.seconds

internal suspend fun <R> withParts(block: suspend (Parts, BrokenEtcd) -> R): R = withEtcdParts { parts, broken, _ ->
    block(parts, broken)
}

internal suspend fun <R> withEtcdParts(
    report: (ControlPlaneEvent) -> Unit = {},
    maxInstances: Int = ControlPlaneBuilder.DEFAULT_MAX_INSTANCES,
    block: suspend (Parts, BrokenEtcd, MemoryEtcd) -> R,
): R = withMemoryEtcd { etcd ->
    etcd.withClient { broken ->
        val parts = Parts(
            client = broken,
            trustDomain = TrustDomain.of(TRUST_DOMAIN),
            admins = setOf(OPERATOR),
            instanceTtl = 10.seconds,
            locality = Placing(cell = "default", region = "default", zones = setOf("zone-a", "zone-b")),
            report = report,
            maxInstances = maxInstances,
        )
        block(parts, broken, etcd)
    }
}
