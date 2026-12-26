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

package com.davils.kortex.addon.authguard

import com.davils.kollect.core.health.Impact
import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import com.davils.kortex.addon.authguard.permission.PermissionCatalog
import com.davils.kortex.addon.authguard.permission.PermissionCatalogBuilder
import kotlin.time.Duration

/**
 * Describes [AuthGuard]. [AuthGuardSection] sets the same values from the configuration.
 *
 * Not thread-safe: a builder is filled by one caller and sealed by its evaluation, after which every setter throws.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class AuthGuardBuilder internal constructor() : ValidatingBuilder<AuthGuardConfiguration>() {
    override val subject: String get() = "auth-guard"

    private var catalog: PermissionCatalog? = null

    /**
     * The name of the service with the addon `Auth`, as the clients of the agent know it.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var service: String = AuthGuardModel().service
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The name a token has to be meant for; null for the name of the agent.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var audience: String? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How often the agent asks what ended or changed.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var updateTime: Duration = AuthGuardModel().updateTime
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long the agent goes on with what it knows while the auth service does not answer.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var outageTime: Duration = AuthGuardModel().outageTime
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long the auth service may be away before permissions that are critical are refused.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var criticalOutageTime: Duration = AuthGuardModel().criticalOutageTime
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The networks of the load balancers in front of the agent, whose `X-Forwarded-For` counts.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var proxies: List<String> = emptyList()
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * What an auth service that does not answer for [outageTime] does to the agent: by default it is not ready, so
     * that no load balancer sends it calls it would refuse. Lower it for an agent most of whose operations need no
     * token.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var impact: Impact = Impact.Critical
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Declares the permissions and the scopes the operations of the agent ask a caller for.
     *
     * @param configure declares them.
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public fun permissions(configure: PermissionCatalogBuilder.() -> Unit) {
        catalog = nested(PermissionCatalogBuilder(), ::catalog, configure)
    }

    internal fun take(model: AuthGuardModel) {
        service = model.service
        audience = model.audience
        updateTime = model.updateTime
        outageTime = model.outageTime
        criticalOutageTime = model.criticalOutageTime
        proxies = model.proxies
    }

    override fun assemble(): AuthGuardConfiguration = AuthGuardConfiguration(
        model = AuthGuardModel(
            service = service,
            audience = audience,
            updateTime = updateTime,
            outageTime = outageTime,
            criticalOutageTime = criticalOutageTime,
            trustedProxies = proxies,
        ),
        impact = impact,
        catalog = catalog ?: PermissionCatalog(described = emptyList(), known = emptySet()),
    )
}
