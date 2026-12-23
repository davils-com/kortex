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

package com.davils.kortex.controlplane.authority.internal.api

import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.controlplane.authority.AuthorityFailure
import com.davils.kortex.controlplane.authority.IssuingAuthority
import com.davils.kortex.controlplane.authority.internal.state.Paths
import com.davils.kortex.network.api.authority.model.AuthorityBundle
import com.davils.kortex.network.api.authority.model.AuthorityError
import com.davils.kortex.network.api.authority.model.AuthorityErrorCode
import com.davils.kortex.network.api.authority.operation.AuthorityBundleResponse
import com.davils.kortex.network.api.authority.operation.AuthorityRevocationsResponse
import com.davils.kortex.network.api.authority.server.AuthorityTrustService
import com.davils.kvant.core.EtcdClient
import com.davils.kvant.core.failure.attempt

internal class TrustApi(
    private val authority: suspend () -> IssuingAuthority,
    private val etcd: suspend () -> EtcdClient,
) : AuthorityTrustService {
    override suspend fun bundle(): AuthorityBundleResponse {
        val issuing = authority()
        val bundle = AuthorityBundle(authorities = issuing.anchors.map(::textOf), sequence = issuing.bundleSequence)
        return AuthorityBundleResponse.Ok(bundle)
    }

    override suspend fun revocations(): AuthorityRevocationsResponse {
        val client = etcd()
        val found = attempt { client.kv.get(Paths.crl) }
        return when (found) {
            is Outcome.Success -> {
                found.value.kvs.firstOrNull()?.let { list ->
                    AuthorityRevocationsResponse.Ok(
                        list.value,
                    )
                }
                    ?: AuthorityRevocationsResponse.NotFound(AuthorityError(code = AuthorityErrorCode.UNPUBLISHED))
            }

            is Outcome.Failure -> {
                AuthorityRevocationsResponse.ServiceUnavailable(errorOf(AuthorityFailure.Unavailable))
            }
        }
    }
}
