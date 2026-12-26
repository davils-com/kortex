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

package com.davils.kortex.core.configuration

import com.davils.konfig.core.secret.Secret
import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.outcome.getOrNull
import com.davils.kore.core.validation.report.ValidationException
import com.davils.krypt.core.SecretText
import com.davils.krypt.keystore.Identity
import com.davils.krypt.keystore.material.MaterialFailure
import com.davils.krypt.spiffe.TrustDomain
import com.davils.krypt.spiffe.bundle.BundleSet
import com.davils.krypt.spiffe.bundle.TrustBundle
import com.davils.krypt.tls.ClientAuthentication
import com.davils.krypt.tls.TlsConfigurationBuilder
import com.davils.krypt.tls.TlsContext
import com.davils.krypt.tls.TlsRole
import com.davils.krypt.tls.peer.SpiffeAuthorizer
import com.davils.krypt.tls.tls
import com.davils.krypt.x509.Certificate
import com.davils.krypt.x509.path.TrustAnchor

private const val IDENTITY: String = "/identity"
private const val ANCHORS: String = "/anchors"
private const val DOMAIN_ANCHORS: String = "/domainAnchors"

private val MESH_PROTOCOLS: List<String> = listOf("h2", "http/1.1")

/**
 * The scope in which a [Section] turns its model into the configuration of its addon: it loads the key material the
 * model names, collects every problem of the section instead of stopping at the first one, and records the steps that
 * set the builder of the addon.
 *
 * Not thread-safe: a preparation runs in one coroutine.
 *
 * @param B the builder of the configuration of the addon.
 * @property materials loads the key material of the application.
 * @since 1.0.0
 */
@DavilsDsl
public class Preparing<B> internal constructor(public val materials: Materials) {
    private val found: MutableList<SectionProblem> = mutableListOf()

    private val steps: MutableList<B.() -> Unit> = mutableListOf()

    internal val problems: List<SectionProblem> get() = found.toList()

    internal val configured: List<B.() -> Unit> get() = steps.toList()

    /**
     * Builds a TLS context of [role] from [material]: its identity, the anchors it trusts and its check of the peer
     * name, refined by [configure], such as the application protocols the addon needs. The trust store of the JDK is
     * never included.
     *
     * A missing or broken piece of material and a configuration that breaks a rule of krypt are recorded as problems
     * at [at] and give `null`, so that the remaining material of the section is still checked. A
     * [TlsMaterial.domainAnchors] is recorded as unbound, because only [meshContext] knows trust domains.
     *
     * @param role whether the context connects or accepts.
     * @param material the key material.
     * @param at the place of [material] in the section, such as `/tls`.
     * @param configure refines the configuration of the context.
     * @return the context, or `null` if a problem was recorded.
     * @since 1.0.0
     */
    public suspend fun context(
        role: TlsRole,
        material: TlsMaterial,
        at: String,
        configure: TlsConfigurationBuilder.() -> Unit = {},
    ): TlsContext? {
        val identity = identityOf(material, at)
        val trusted = anchorsOf(names = material.anchors, at = at + ANCHORS)
        val isBound = material.domainAnchors.isEmpty()
        if (!isBound) unbound(at + DOMAIN_ANCHORS)
        val isLoaded = isBound && identity is Outcome.Success && trusted != null
        if (!isLoaded) return null
        return built(role = role, identity = identity.getOrNull(), material = material, at = at) {
            trust { anchors = trusted }
            configure()
        }
    }

    /**
     * Builds a TLS context of [role] for the mesh from [material]: h2 and http/1.1 by ALPN, every peer authorized by
     * its SPIFFE id in one of [trustDomains] and anchored in the anchors of that very trust domain, no check of host
     * names, and for a server the certificate of every peer required.
     *
     * The authorities of a trust domain are those [TlsMaterial.domainAnchors] names for it, or else the
     * [TlsMaterial.anchors]. Several trust domains may share one certificate this way, such as the root above the
     * authorities of a federation, which then vouches for all of them; when they would share several, a
     * [SectionProblem.SharedAnchors] is recorded, because each of these authorities could issue the identity of a
     * service of every one of these trust domains.
     *
     * A name of [trustDomains] that is no trust domain is left out; a model checks its names with [isTrustDomain]
     * first. A name of [TlsMaterial.domainAnchors] that is missing in [trustDomains] is recorded as unbound, and
     * problems of the material are recorded like those of [context].
     *
     * @param role whether the context connects or accepts.
     * @param material the key material, whose anchors are the authorities of the trust domains.
     * @param trustDomains the trust domains whose peers are allowed, such as `prod.example`.
     * @param at the place of [material] in the section, such as `/mesh/tls`.
     * @return the context, or `null` if a problem was recorded.
     * @since 1.0.0
     */
    public suspend fun meshContext(
        role: TlsRole,
        material: TlsMaterial,
        trustDomains: List<String>,
        at: String,
    ): TlsContext? {
        val identity = identityOf(material, at)
        val vouching = anchorsByDomain(material = material, trustDomains = trustDomains, at = at)
        val isLoaded = identity is Outcome.Success && vouching != null
        if (!isLoaded) return null
        val allowed = vouching.keys
        val trusted = vouching.map { (domain, anchors) ->
            TrustBundle(trustDomain = domain, x509Authorities = anchors.mapNotNull(TrustAnchor::certificate))
        }
        val bundles = BundleSet(trusted)
        val isServer = role == TlsRole.Server
        return built(role = role, identity = identity.getOrNull(), material = material, at = at) {
            trust { anchors = vouching.values.flatten().distinct() }
            applicationProtocols = MESH_PROTOCOLS
            isHostnameVerified = false
            if (isServer) clientAuthentication = ClientAuthentication.Required
            authorizer = SpiffeAuthorizer.matching(bundles) { id -> id.trustDomain in allowed }
        }
    }

    /**
     * Loads the certificates [names] name, in their order; a missing or broken one is recorded as a problem at [at]
     * and gives no certificate, so that the remaining material of the section is still checked.
     *
     * @param names the names of the certificates.
     * @param at the place of [names] in the section, such as `/anchors`.
     * @return the certificates, or none if a problem was recorded.
     * @since 1.0.0
     */
    public suspend fun certificates(names: List<String>, at: String): List<Certificate> {
        val loaded = materials.certificates(names)
        loaded.failureOrNull()?.let { failure -> problem(at = at, failure = failure) }
        return loaded.getOrNull().orEmpty()
    }

    /**
     * Records that the section names something at [at] the code did not bind, such as a job without an action.
     *
     * @param at the place in the section.
     * @since 1.0.0
     */
    public fun unbound(at: String) {
        found += SectionProblem.Unbound(at)
    }

    /**
     * Turns [secret] into a [SecretText] of krypt, the one form in which an addon takes a secret. The caller destroys
     * it when it is no longer needed, or hands it to an addon that does.
     *
     * @param secret the secret of the model.
     * @return the secret as krypt holds it.
     * @since 1.0.0
     */
    public fun secretText(secret: Secret): SecretText = SecretText.of(secret.reveal())

    /**
     * Records the problem [failure] of the material at [at].
     *
     * @param at the place of the material in the section.
     * @param failure why it could not be loaded.
     * @since 1.0.0
     */
    public fun problem(at: String, failure: MaterialFailure) {
        found += SectionProblem.Material(at = at, failure = failure)
    }

    /**
     * Adds a step that sets the builder of the addon. Steps run in the order they were added, before what the caller
     * of [com.davils.kortex.core.ServiceBuilder.install] sets.
     *
     * @param step sets the builder.
     * @since 1.0.0
     */
    public fun configure(step: B.() -> Unit) {
        steps += step
    }

    /**
     * Shows the number of problems and steps.
     *
     * @return the preparation as text.
     * @since 1.0.0
     */
    override fun toString(): String = "Preparing(problems=${found.size}, steps=${steps.size})"

    private suspend fun identityOf(material: TlsMaterial, at: String): Outcome<Identity?, MaterialFailure> {
        val described = material.identity ?: return Outcome.Success(null)
        val loaded = materials.identity(described)
        loaded.failureOrNull()?.let { failure -> problem(at = at + IDENTITY, failure = failure) }
        return loaded
    }

    private suspend fun anchorsOf(names: List<String>, at: String): List<TrustAnchor>? {
        val loaded = materials.anchors(names)
        loaded.failureOrNull()?.let { failure -> problem(at = at, failure = failure) }
        return loaded.getOrNull()
    }

    private suspend fun anchorsByDomain(
        material: TlsMaterial,
        trustDomains: List<String>,
        at: String,
    ): Map<TrustDomain, List<TrustAnchor>>? {
        val problemsBefore = found.size
        val shared = anchorsOf(names = material.anchors, at = at + ANCHORS).orEmpty()
        val own = material.domainAnchors.mapValues { (domain, names) ->
            anchorsOf(names = names, at = "$at$DOMAIN_ANCHORS/$domain").orEmpty()
        }
        val unknown = own.keys - trustDomains.toSet()
        unknown.forEach { domain -> unbound("$at$DOMAIN_ANCHORS/$domain") }
        val names = trustDomains.distinct()
        val sharing = names.filter { name -> name !in own }
        val isAmbiguous = sharing.size > 1 && shared.distinct().size > 1
        if (isAmbiguous) found += SectionProblem.SharedAnchors(at + ANCHORS)
        val allowed = names.mapNotNull { name -> TrustDomain.parse(name).getOrNull() }
        val vouching = allowed.associateWith { domain -> own[domain.name] ?: shared }
        return vouching.takeIf { found.size == problemsBefore }
    }

    private fun built(
        role: TlsRole,
        identity: Identity?,
        material: TlsMaterial,
        at: String,
        configure: TlsConfigurationBuilder.() -> Unit,
    ): TlsContext? = try {
        val configuration = tls(role, materials.crypto) {
            identities = listOfNotNull(identity)
            serverName = material.serverName
            isHostnameVerified = material.isHostnameVerified
            configure()
        }
        TlsContext(configuration)
    } catch (refused: ValidationException) {
        found += SectionProblem.Refused(at = at, violations = refused.report.violations)
        null
    }
}
