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

package com.davils.kortex.addon.authguard.shared

import com.davils.kapi.runtime.server.request.Request
import com.davils.konnect.internetprotocol.address.IpAddress
import com.davils.konnect.internetprotocol.address.Ipv6Address
import com.davils.konnect.internetprotocol.network.IpNetwork
import com.davils.kore.core.annotation.DavilsInternal

private const val FORWARDED: String = "X-Forwarded-For"

/**
 * Finds the address a call came from behind the load balancers of a service.
 *
 * @param proxies the networks of the load balancers.
 * @since 1.0.0
 */
@DavilsInternal
public class ClientAddresses(private val proxies: List<IpNetwork>) {
    /**
     * Finds the address of a request.
     *
     * @param request the request.
     * @return the address, or `null` if the connection has none.
     * @since 1.0.0
     */
    public fun of(request: Request): IpAddress? = of(request.peer.address?.toKonnect(), request.headers.all(FORWARDED))

    /**
     * Finds the address by the header the load balancers write, from the nearest one on, as long as each belongs to
     * them.
     *
     * @param peer the other side of the connection.
     * @param forwarded the values of `X-Forwarded-For`.
     * @return the address, or `null` if the connection has none.
     * @since 1.0.0
     */
    public fun of(peer: IpAddress?, forwarded: List<String>): IpAddress? {
        if (peer == null) return null
        val told = forwarded.flatMap { header -> header.split(',') }
        val nearest = told.asReversed().asSequence()
        val hops = nearest.map { hop -> IpAddress.parseOrNull(hop.trim()) }
        val known = hops.takeWhile { hop -> hop != null }.filterNotNull()
        val chain = (sequenceOf(peer) + known).map(::plainOf)
        return chain.firstOrNull { address -> proxies.none { network -> address in network } } ?: chain.last()
    }

    private fun plainOf(address: IpAddress): IpAddress = (address as? Ipv6Address)?.toIpv4OrNull() ?: address
}
