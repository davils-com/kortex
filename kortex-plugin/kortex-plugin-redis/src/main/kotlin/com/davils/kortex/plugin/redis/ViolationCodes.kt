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

package com.davils.kortex.plugin.redis

import com.davils.kore.core.validation.violation.ViolationCode

/**
 * The stable codes of the violations the configuration of [Redis] reports.
 *
 * @since 1.0.0
 */
public object ViolationCodes {
    /**
     * No client is described.
     *
     * @since 1.0.0
     */
    public val MISSING_CLIENT: ViolationCode = ViolationCode("kortex.plugin.redis.missing-client")

    /**
     * A duration is not positive or out of its range.
     *
     * @since 1.0.0
     */
    public val INVALID_DURATION: ViolationCode = ViolationCode("kortex.plugin.redis.invalid-duration")

    /**
     * The name of the health indicator is not a name kollect accepts.
     *
     * @since 1.0.0
     */
    public val INVALID_NAME: ViolationCode = ViolationCode("kortex.plugin.redis.invalid-name")

    /**
     * The section `redis` names no host.
     *
     * @since 1.0.0
     */
    public val MISSING_HOST: ViolationCode = ViolationCode("kortex.plugin.redis.missing-host")

    /**
     * The port of the section `redis` is outside 1 to 65535.
     *
     * @since 1.0.0
     */
    public val INVALID_PORT: ViolationCode = ViolationCode("kortex.plugin.redis.invalid-port")

    /**
     * The database of the section `redis` is negative.
     *
     * @since 1.0.0
     */
    public val INVALID_DATABASE: ViolationCode = ViolationCode("kortex.plugin.redis.invalid-database")

    /**
     * The section `redis` names a user without a password.
     *
     * @since 1.0.0
     */
    public val MISSING_PASSWORD: ViolationCode = ViolationCode("kortex.plugin.redis.missing-password")
}
