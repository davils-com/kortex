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

package com.davils.kortex.plugin.postgres

import com.davils.kore.core.validation.violation.ViolationCode

/**
 * The stable codes of the violations the configuration of [Postgres] reports.
 *
 * @since 1.0.0
 */
public object ViolationCodes {
    /**
     * No database is described.
     *
     * @since 1.0.0
     */
    public val MISSING_DATABASE: ViolationCode = ViolationCode("kortex.plugin.postgres.missing-database")

    /**
     * A duration is not positive or out of its range.
     *
     * @since 1.0.0
     */
    public val INVALID_DURATION: ViolationCode = ViolationCode("kortex.plugin.postgres.invalid-duration")

    /**
     * The name of the health indicator is not a name kollect accepts.
     *
     * @since 1.0.0
     */
    public val INVALID_NAME: ViolationCode = ViolationCode("kortex.plugin.postgres.invalid-name")

    /**
     * The section `postgres` names no database.
     *
     * @since 1.0.0
     */
    public val MISSING_DATABASE_NAME: ViolationCode = ViolationCode("kortex.plugin.postgres.missing-database-name")

    /**
     * The section `postgres` names no user.
     *
     * @since 1.0.0
     */
    public val MISSING_USER: ViolationCode = ViolationCode("kortex.plugin.postgres.missing-user")

    /**
     * The port of the section `postgres` is outside 1 to 65535.
     *
     * @since 1.0.0
     */
    public val INVALID_PORT: ViolationCode = ViolationCode("kortex.plugin.postgres.invalid-port")

    /**
     * A failover host of the section `postgres` is blank.
     *
     * @since 1.0.0
     */
    public val INVALID_FAILOVER: ViolationCode = ViolationCode("kortex.plugin.postgres.invalid-failover")

    /**
     * The section `postgres` names no application.
     *
     * @since 1.0.0
     */
    public val MISSING_APPLICATION_NAME: ViolationCode =
        ViolationCode("kortex.plugin.postgres.missing-application-name")
}
