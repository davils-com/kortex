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

package com.davils.kortex.addon.authservice.internal.configuration

import com.davils.katalog.core.path.Path
import com.davils.konnect.internetprotocol.network.IpNetwork
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kortex.addon.authservice.AuthAgent
import com.davils.kortex.addon.authservice.MailLinks
import com.davils.kortex.addon.authservice.OAuthClient
import com.davils.kortex.addon.authservice.ViolationCodes
import com.davils.kortex.addon.authservice.internal.account.Identifier
import com.davils.kortex.addon.authservice.internal.account.IdentifierKind
import kotlin.reflect.KProperty
import kotlin.time.Duration

private const val LONGEST_TITLE: Int = 200
private const val LONGEST_DOMAIN: Int = 253
private const val LONGEST_FILE: Int = 4_096
private const val SECURE: String = "https://"
private const val LOCAL: String = "localhost"
private const val PORT: String = "(?::[1-9][0-9]{0,4})?"
private val domains: Regex = Regex("(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)*[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?")
private val slugs: Regex = Regex("[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?")
private val origins: Regex = Regex("$SECURE[a-z0-9.-]+$PORT")
private val localOrigins: Regex = Regex("http://$LOCAL$PORT")

internal fun isSlug(name: String): Boolean = slugs.matches(name)

internal fun isTitle(name: String): Boolean =
    name.isNotBlank() && name.length <= LONGEST_TITLE && name.none(Char::isISOControl)

internal fun ValidationScope.bounded(property: KProperty<*>, value: Int, range: IntRange) {
    if (value in range) return
    fail(property, "must be from ${range.first} to ${range.last}", ViolationCodes.INVALID_SIZE)
}

internal fun ValidationScope.between(property: KProperty<*>, duration: Duration, range: ClosedRange<Duration>) {
    if (duration in range) return
    fail(property, "must be from ${range.start} to ${range.endInclusive}", ViolationCodes.INVALID_DURATION)
}

internal fun ValidationScope.title(property: KProperty<*>, name: String) {
    if (!isTitle(name)) fail(property, "must be a name of one line a user can read", ViolationCodes.INVALID_NAME)
}

internal fun ValidationScope.domain(property: KProperty<*>, name: String) {
    val isDomain = name.length <= LONGEST_DOMAIN && domains.matches(name)
    if (!isDomain) fail(property, "must be a domain in lower case", ViolationCodes.INVALID_DOMAIN)
}

internal fun ValidationScope.host(property: KProperty<*>, name: String) {
    val isNamed = name.length in 1..LONGEST_DOMAIN && name.none { found -> found.isWhitespace() || found == '/' }
    if (!isNamed) fail(property, "must be a host name or an address", ViolationCodes.INVALID_DOMAIN)
}

internal fun ValidationScope.origins(property: KProperty<*>, origins: List<String>, domain: String) {
    val isFitting = origins.isNotEmpty() && origins.all { origin -> isOriginOf(origin, domain) }
    if (isFitting) return
    fail(property, "must be https addresses without a path, of the domain or below it", ViolationCodes.INVALID_ORIGIN)
}

internal fun ValidationScope.root(property: KProperty<*>, address: String?) {
    val isRoot = address == null || origins.matches(address) || localOrigins.matches(address)
    if (!isRoot) fail(property, "must be an https address without a path", ViolationCodes.INVALID_ORIGIN)
}

internal fun ValidationScope.page(property: KProperty<*>, page: String?) {
    val secured = page?.replaceFirst(oldValue = "http://$LOCAL", newValue = SECURE + LOCAL)
    val isPage = secured == null || MailLinks.isLink(secured)
    if (!isPage) fail(property, "must be an https address with ${MailLinks.TOKEN}", ViolationCodes.INVALID_LINK)
}

internal fun ValidationScope.clients(
    property: KProperty<*>,
    clients: Map<String, List<OAuthClient>>,
    tenants: Set<String>,
) {
    val isPlaced = tenants.containsAll(clients.keys)
    val isUnique = clients.values.all { listed -> listed.distinctBy(OAuthClient::id).size == listed.size }
    if (!isPlaced) fail(property, "must belong to one of the tenants", ViolationCodes.INVALID_CLIENT)
    if (!isUnique) fail(property, "must have an id of their own in the tenant", ViolationCodes.INVALID_CLIENT)
    each(property, clients) { listed ->
        listed.forEach { client -> clientRules(client) }
    }
}

internal fun ValidationScope.agents(property: KProperty<*>, agents: List<AuthAgent>) {
    val isUnique = agents.distinctBy(AuthAgent::peer).size == agents.size
    if (!isUnique) fail(property, "must have a SPIFFE ID of their own", ViolationCodes.INVALID_CLIENT)
    each(property, agents) { agent -> agentRules(agent) }
}

internal fun ValidationScope.address(property: KProperty<*>, address: String) {
    val isAddress = Identifier.of(IdentifierKind.Email, address) != null
    if (!isAddress) fail(property, "must be a mail address", ViolationCodes.INVALID_ADDRESS)
}

internal fun ValidationScope.file(property: KProperty<*>, name: String) {
    val isNamed = name.isNotBlank() && name.length <= LONGEST_FILE
    if (!isNamed) fail(property, "must name a file", ViolationCodes.INVALID_NAME)
}

internal fun ValidationScope.path(property: KProperty<*>, path: String?) {
    val isPath = path == null || Path.parseOrNull(path) != null
    if (!isPath) fail(property, "must be a mount and a path, as in lists://known.txt", ViolationCodes.INVALID_PATH)
}

internal fun ValidationScope.tenants(property: KProperty<*>, tenants: Map<String, String>) {
    val isFitting = tenants.all { (slug, name) -> isSlug(slug) && isTitle(name) }
    if (isFitting) return
    fail(property, "must be named by lower-case letters, digits and hyphens", ViolationCodes.INVALID_NAME)
}

internal fun ValidationScope.owners(property: KProperty<*>, owners: Map<String, String>) {
    val isFitting = owners.all { (slug, name) -> isSlug(slug) && name.isNotBlank() && name.length <= LONGEST_FILE }
    if (!isFitting) fail(property, "must name a tenant and a file with its code", ViolationCodes.INVALID_NAME)
}

internal fun ValidationScope.networks(property: KProperty<*>, networks: List<String>) {
    val isFitting = networks.all { network -> IpNetwork.parseOrNull(network) != null }
    if (!isFitting) fail(property, "must be networks such as 10.0.0.0/8", ViolationCodes.INVALID_NETWORK)
}

internal fun ValidationScope.checked(property: KProperty<*>, part: Validatable) {
    within(property) {
        with(part) { validate() }
    }
}

private fun isOriginOf(origin: String, domain: String): Boolean {
    val isOrigin = origins.matches(origin)
    val host = origin.removePrefix(SECURE).substringBefore(':')
    val isLocal = domain == LOCAL && localOrigins.matches(origin)
    val isOfDomain = host == domain || host.endsWith(".$domain")
    return listOf(isLocal, isOrigin && isOfDomain).any { found -> found }
}
