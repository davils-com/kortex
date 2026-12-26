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

package com.davils.kortex.addon.postgres

import com.davils.kore.core.validation.violation.ViolationCode

/**
 * The stable codes of the violations the configuration of [Postgres] reports.
 *
 * @since 1.0.0
 */
public object ViolationCodes {
    /**
     * A duration is out of its range.
     *
     * @since 1.0.0
     */
    public val INVALID_DURATION: ViolationCode = ViolationCode("kortex.postgres.invalid-duration")

    /**
     * A number is out of its range.
     *
     * @since 1.0.0
     */
    public val INVALID_SIZE: ViolationCode = ViolationCode("kortex.postgres.invalid-size")

    /**
     * A timeout is longer than the one that contains it.
     *
     * @since 1.0.0
     */
    public val TIMEOUT_ORDER: ViolationCode = ViolationCode("kortex.postgres.timeout-order")

    /**
     * A name breaks the rule of its kind.
     *
     * @since 1.0.0
     */
    public val INVALID_NAME: ViolationCode = ViolationCode("kortex.postgres.invalid-name")

    /**
     * A server is not named by a host name or an address, twice, or there are too many.
     *
     * @since 1.0.0
     */
    public val INVALID_HOST: ViolationCode = ViolationCode("kortex.postgres.invalid-host")

    /**
     * The place of the scripts of the migrations is not the name of a mount and a path below it.
     *
     * @since 1.0.0
     */
    public val INVALID_MOUNT: ViolationCode = ViolationCode("kortex.postgres.invalid-mount")

    /**
     * The database is not described.
     *
     * @since 1.0.0
     */
    public val MISSING_DATABASE: ViolationCode = ViolationCode("kortex.postgres.missing-database")

    /**
     * A role has both a password and a file with one.
     *
     * @since 1.0.0
     */
    public val AMBIGUOUS_PASSWORD: ViolationCode = ViolationCode("kortex.postgres.ambiguous-password")

    /**
     * Migrations are switched on, but nothing says which.
     *
     * @since 1.0.0
     */
    public val MISSING_MIGRATIONS: ViolationCode = ViolationCode("kortex.postgres.missing-migrations")

    /**
     * The migrations come from the code and from a mount.
     *
     * @since 1.0.0
     */
    public val AMBIGUOUS_MIGRATIONS: ViolationCode = ViolationCode("kortex.postgres.ambiguous-migrations")

    /**
     * A pooler in transaction mode cannot do what is asked for.
     *
     * @since 1.0.0
     */
    public val PROFILE_CONFLICT: ViolationCode = ViolationCode("kortex.postgres.profile-conflict")

    /**
     * The options of the handshake do not fit the connections.
     *
     * @since 1.0.0
     */
    public val TLS_MISMATCH: ViolationCode = ViolationCode("kortex.postgres.tls-mismatch")
}
