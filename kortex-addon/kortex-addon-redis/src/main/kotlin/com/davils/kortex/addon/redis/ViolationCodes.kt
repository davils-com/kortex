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

package com.davils.kortex.addon.redis

import com.davils.kore.core.validation.violation.ViolationCode

/**
 * The stable codes of the violations the configuration of [Redis] reports.
 *
 * @since 1.0.0
 */
public object ViolationCodes {
    /**
     * No `client { }` describes the connections.
     *
     * @since 1.0.0
     */
    public val MISSING_CLIENT: ViolationCode = ViolationCode("kortex.redis.missing-client")

    /**
     * A cluster and Sentinel are described at once.
     *
     * @since 1.0.0
     */
    public val AMBIGUOUS_TOPOLOGY: ViolationCode = ViolationCode("kortex.redis.ambiguous-topology")

    /**
     * Subscriptions or caches are described for a cluster or Sentinel.
     *
     * @since 1.0.0
     */
    public val SINGLE_REQUIRED: ViolationCode = ViolationCode("kortex.redis.single-required")

    /**
     * A value does not fit the topology.
     *
     * @since 1.0.0
     */
    public val TOPOLOGY_MISMATCH: ViolationCode = ViolationCode("kortex.redis.topology-mismatch")

    /**
     * Credentials name no password, or two.
     *
     * @since 1.0.0
     */
    public val AMBIGUOUS_PASSWORD: ViolationCode = ViolationCode("kortex.redis.ambiguous-password")

    /**
     * The TLS material does not fit the connections.
     *
     * @since 1.0.0
     */
    public val TLS_MISMATCH: ViolationCode = ViolationCode("kortex.redis.tls-mismatch")

    /**
     * A name breaks its rule.
     *
     * @since 1.0.0
     */
    public val INVALID_NAME: ViolationCode = ViolationCode("kortex.redis.invalid-name")

    /**
     * A server is not named as `host` or `host:port`, or is named twice.
     *
     * @since 1.0.0
     */
    public val INVALID_HOST: ViolationCode = ViolationCode("kortex.redis.invalid-host")

    /**
     * A size or a number is outside its range.
     *
     * @since 1.0.0
     */
    public val INVALID_SIZE: ViolationCode = ViolationCode("kortex.redis.invalid-size")

    /**
     * A duration is outside its range.
     *
     * @since 1.0.0
     */
    public val INVALID_DURATION: ViolationCode = ViolationCode("kortex.redis.invalid-duration")
}
