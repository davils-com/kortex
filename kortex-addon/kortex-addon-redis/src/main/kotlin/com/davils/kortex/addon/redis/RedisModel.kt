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

@file:OptIn(DavilsInternal::class)

package com.davils.kortex.addon.redis

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kore.core.collection.immutableMap
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kortex.addon.redis.internal.addresses
import com.davils.kortex.addon.redis.internal.between
import com.davils.kortex.addon.redis.internal.bounded
import com.davils.kortex.addon.redis.internal.cache
import com.davils.kortex.addon.redis.internal.checked
import com.davils.kortex.addon.redis.internal.client
import com.davils.kortex.addon.redis.internal.fitting
import com.davils.kortex.addon.redis.internal.master
import com.davils.kortex.addon.redis.internal.shown
import com.davils.kortex.core.configuration.DurationText
import com.davils.kortex.core.configuration.TlsMaterial
import com.davils.kortex.core.configuration.TlsRotation
import com.davils.kredis.core.Limits
import com.davils.kredis.core.replica.ReadFrom
import com.davils.kredis.sentinel.SentinelBuilder
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlin.time.Duration

/**
 * The section `redis` of the configuration of a service, turned into the configuration of [Redis] by [RedisSection].
 *
 * ```yaml
 * redis:
 *   addresses: [redis.internal]
 *   credentials: { user: orders, passwordFile: redis/password }
 *   tls: { anchors: [redis/ca.crt] }
 *   caches: { products: { near: true } }
 * ```
 *
 * Immutable and thread-safe.
 *
 * @property topology whether the service reaches a single server, a cluster or a primary behind Sentinel.
 * @param addressNames the server, the seeds of the cluster or the sentinels, each as `host` or `host:port`.
 * @param replicaNames the replicas of a single server that serve reads, each as `host` or `host:port`.
 * @property master the name of the primary behind Sentinel.
 * @property database the number of the database; a cluster only has 0.
 * @property readFrom whether replicas serve reads, which can be behind the primary.
 * @property clientName the name the server shows for the connections of the service.
 * @property credentials the login of the service, or `null` for none or for the certificate of the TLS identity.
 * @property sentinelCredentials the login at the sentinels, or `null` for none.
 * @property tls the material of the connections: the anchors that vouch for the server and, for a mutual login, the
 * identity.
 * @property isClassicAllowed whether the classical key exchange is offered after the hybrid post-quantum one; a server
 * without a hybrid group needs it, and a recorded session can then be decrypted by a quantum computer later.
 * @property isPlaintext whether the connections go without TLS, which the profile `production` refuses.
 * @property pool the pool of connections.
 * @property connection the connections.
 * @property resilience how failed commands are repeated.
 * @property limits how much of a reply is accepted.
 * @property discovery how the nodes are found.
 * @property pubSub the Pub/Sub.
 * @param describedCaches the caches by their names.
 * @property isDiagnosed whether a failure keeps the message of the server, which can quote data.
 * @property rotationInterval how often the certificates and the password are read again, from 1 second to 24 hours.
 * @property isConnectedOnStart whether the service only starts once it reached Redis.
 * @property drainTimeout how long the calls in flight get to finish when the service stops, up to 5 minutes.
 * @since 1.0.0
 */
@Serializable
public class RedisModel(
    public val topology: RedisTopology = RedisTopology.Single,
    @SerialName("addresses")
    private val addressNames: List<String> = emptyList(),
    @SerialName("replicas")
    private val replicaNames: List<String> = emptyList(),
    public val master: String = SentinelBuilder.DEFAULT_MASTER,
    public val database: Int = 0,
    public val readFrom: ReadFrom = ReadFrom.Primary,
    public val clientName: String? = null,
    public val credentials: RedisCredentialsModel? = null,
    public val sentinelCredentials: RedisCredentialsModel? = null,
    public val tls: TlsMaterial = TlsMaterial(),
    @SerialName("classicKeyExchange")
    public val isClassicAllowed: Boolean = false,
    @SerialName("plaintext")
    public val isPlaintext: Boolean = false,
    public val pool: RedisPoolModel = RedisPoolModel(),
    public val connection: RedisConnectionModel = RedisConnectionModel(),
    public val resilience: RedisResilienceModel = RedisResilienceModel(),
    public val limits: RedisLimitModel = RedisLimitModel(),
    public val discovery: RedisDiscoveryModel = RedisDiscoveryModel(),
    public val pubSub: RedisPubSubModel = RedisPubSubModel(),
    @SerialName("caches")
    private val describedCaches: Map<String, RedisCacheModel> = emptyMap(),
    @SerialName("diagnostics")
    public val isDiagnosed: Boolean = false,
    @Serializable(with = DurationText::class)
    public val rotationInterval: Duration = TlsRotation.DEFAULT_INTERVAL,
    @SerialName("connectOnStart")
    public val isConnectedOnStart: Boolean = true,
    @Serializable(with = DurationText::class)
    public val drainTimeout: Duration = RedisBuilder.DEFAULT_DRAIN_TIMEOUT,
) : Validatable {
    /**
     * The server, the seeds of the cluster or the sentinels, each as `host` or `host:port`.
     *
     * @since 1.0.0
     */
    @Transient
    public val addresses: List<String> = addressNames.immutableList()

    /**
     * The replicas of a single server that serve reads, each as `host` or `host:port`.
     *
     * @since 1.0.0
     */
    @Transient
    public val replicas: List<String> = replicaNames.immutableList()

    /**
     * The caches by their names.
     *
     * @since 1.0.0
     */
    @Transient
    public val caches: Map<String, RedisCacheModel> = describedCaches.immutableMap()

    private val facts: List<Any?>
        get() = listOf(
            topology,
            addressNames,
            replicaNames,
            master,
            database,
            readFrom,
            clientName,
            credentials,
            sentinelCredentials,
            tls,
            isClassicAllowed,
            isPlaintext,
            pool,
            connection,
            resilience,
            limits,
            discovery,
            pubSub,
            describedCaches,
            isDiagnosed,
            rotationInterval,
            isConnectedOnStart,
            drainTimeout,
        )

    /**
     * Requires every value of the section to be one the start accepts.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        addresses(property = ::replicas, texts = replicas, range = 0..Limits.MAX_REPLICAS)
        master(::master, master)
        bounded(::database, database, 0..Limits.MAX_DATABASE)
        client(::clientName, clientName)
        credentials?.let { part -> checked(::credentials, part) }
        sentinelCredentials?.let { part -> checked(::sentinelCredentials, part) }
        checked(::pool, pool)
        checked(::connection, connection)
        checked(::resilience, resilience)
        checked(::limits, limits)
        checked(::discovery, discovery)
        checked(::pubSub, pubSub)
        caches.forEach { (name, part) -> cache(property = ::caches, name = name, part = part) }
        between(
            property = ::rotationInterval,
            duration = rotationInterval,
            range = TlsRotation.MINIMUM_INTERVAL..TlsRotation.MAXIMUM_INTERVAL,
        )
        between(
            property = ::drainTimeout,
            duration = drainTimeout,
            range = Duration.ZERO..RedisBuilder.MAX_DRAIN_TIMEOUT,
        )
        fitting(this@RedisModel)
    }

    /**
     * Compares the section.
     *
     * @param other the other object.
     * @return `true` if [other] is the same section.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is RedisModel && facts == other.facts

    /**
     * Hashes the section.
     *
     * @return the hash code.
     * @since 1.0.0
     */
    override fun hashCode(): Int = facts.hashCode()

    /**
     * Shows the section, never a secret.
     *
     * @return the section as text.
     * @since 1.0.0
     */
    override fun toString(): String =
        "RedisModel(topology=$topology, addresses=${shown(addresses)}, replicas=${shown(replicas)}, " +
            "master=${shown(master)}, database=$database, readFrom=$readFrom, clientName=${shown(clientName)}, " +
            "credentials=${credentials ?: "none"}, sentinelCredentials=${sentinelCredentials ?: "none"}, " +
            "tls=$tls, isClassicAllowed=$isClassicAllowed, isPlaintext=$isPlaintext, pool=$pool, " +
            "connection=$connection, resilience=$resilience, limits=$limits, discovery=$discovery, " +
            "pubSub=$pubSub, caches=${shown(caches)}, isDiagnosed=$isDiagnosed, " +
            "rotationInterval=$rotationInterval, isConnectedOnStart=$isConnectedOnStart, " +
            "drainTimeout=$drainTimeout)"
}
