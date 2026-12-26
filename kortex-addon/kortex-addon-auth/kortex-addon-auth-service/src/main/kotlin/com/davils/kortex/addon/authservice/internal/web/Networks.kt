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

package com.davils.kortex.addon.authservice.internal.web

import com.davils.kapi.runtime.server.request.Request
import com.davils.konnect.internetprotocol.address.IpAddress
import com.davils.konnect.internetprotocol.address.Ipv6Address
import com.davils.konnect.internetprotocol.network.IpNetwork

internal class Networks(private val proxies: List<IpNetwork>) {
    fun of(request: Request): String = of(request.peer.address?.toKonnect(), request.headers.all(FORWARDED))

    fun of(peer: IpAddress?, forwarded: List<String>): String {
        if (peer == null) return UNKNOWN
        val told = forwarded.flatMap { header -> header.split(',') }
        val nearest = told.asReversed().asSequence()
        val hops = nearest.map { hop -> IpAddress.parseOrNull(hop.trim()) }
        val known = hops.takeWhile { hop -> hop != null }.filterNotNull()
        val chain = sequenceOf(peer) + known
        val client = chain.firstOrNull { address -> !isProxy(address) } ?: chain.last()
        return networkOf(client)
    }

    private fun isProxy(address: IpAddress): Boolean {
        val plain = plainOf(address)
        return proxies.any { network -> plain in network }
    }

    private fun networkOf(address: IpAddress): String {
        val plain = plainOf(address)
        val bytes = (plain as? Ipv6Address)?.toByteArray() ?: return "$plain"
        bytes.fill(element = 0, fromIndex = SITE_BYTES)
        return "${Ipv6Address.fromByteArray(bytes)}/$SITE_BITS"
    }

    private fun plainOf(address: IpAddress): IpAddress = (address as? Ipv6Address)?.toIpv4OrNull() ?: address

    private companion object {
        private const val FORWARDED: String = "X-Forwarded-For"
        private const val UNKNOWN: String = "unknown"
        private const val SITE_BYTES: Int = 8
        private const val SITE_BITS: Int = 64
    }
}
