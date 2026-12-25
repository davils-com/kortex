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

package com.davils.kortex.controlplane.internal.cache.fixture

import com.davils.kortex.controlplane.fixture.OPERATOR
import com.davils.kortex.controlplane.fixture.TRUST_DOMAIN
import com.davils.kortex.controlplane.internal.access.Authorizer
import com.davils.kortex.controlplane.internal.api.Desk
import com.davils.kortex.controlplane.internal.cache.Cache
import com.davils.kortex.controlplane.internal.registry.Kinds
import com.davils.kortex.controlplane.internal.registry.Resources
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRole
import com.davils.krypt.spiffe.TrustDomain

internal fun deskOf(given: Cached, cache: Cache<ControlPlaneRole>): Desk<ControlPlaneRole> {
    val authorizer = Authorizer(
        trustDomain = TrustDomain.of(TRUST_DOMAIN),
        admins = setOf(OPERATOR),
        roles = given.roles,
        bindings = Resources(given.etcd, Kinds.roleBindings),
        roleCache = cache,
        bindingCache = Cache(given.etcd, Kinds.roleBindings),
    )
    return Desk(resources = given.roles, kind = Kinds.roles, authorizer = authorizer, cache = cache)
}
