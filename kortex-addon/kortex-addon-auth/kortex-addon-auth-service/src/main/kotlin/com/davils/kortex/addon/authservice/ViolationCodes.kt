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

package com.davils.kortex.addon.authservice

import com.davils.kore.core.validation.violation.ViolationCode

/**
 * The stable codes of the violations the configuration of [Auth] reports.
 *
 * @since 1.0.0
 */
public object ViolationCodes {
    /**
     * A duration is out of its range.
     *
     * @since 1.0.0
     */
    public val INVALID_DURATION: ViolationCode = ViolationCode("kortex.auth.invalid-duration")

    /**
     * A number is out of its range.
     *
     * @since 1.0.0
     */
    public val INVALID_SIZE: ViolationCode = ViolationCode("kortex.auth.invalid-size")

    /**
     * A name breaks the rule of its kind.
     *
     * @since 1.0.0
     */
    public val INVALID_NAME: ViolationCode = ViolationCode("kortex.auth.invalid-name")

    /**
     * A domain is not a lower-case host name.
     *
     * @since 1.0.0
     */
    public val INVALID_DOMAIN: ViolationCode = ViolationCode("kortex.auth.invalid-domain")

    /**
     * An origin is not `https`, or not of the domain of the party.
     *
     * @since 1.0.0
     */
    public val INVALID_ORIGIN: ViolationCode = ViolationCode("kortex.auth.invalid-origin")

    /**
     * The fields of the registration contradict each other.
     *
     * @since 1.0.0
     */
    public val INVALID_FIELD: ViolationCode = ViolationCode("kortex.auth.invalid-field")

    /**
     * The rules for a password contradict each other.
     *
     * @since 1.0.0
     */
    public val INVALID_PASSWORD_RULES: ViolationCode = ViolationCode("kortex.auth.invalid-rules")

    /**
     * A link of the mails is not `https` or has no place for the token.
     *
     * @since 1.0.0
     */
    public val INVALID_LINK: ViolationCode = ViolationCode("kortex.auth.invalid-link")

    /**
     * A sender is not a mail address.
     *
     * @since 1.0.0
     */
    public val INVALID_ADDRESS: ViolationCode = ViolationCode("kortex.auth.invalid-address")

    /**
     * A proxy is not a network such as `10.0.0.0/8`.
     *
     * @since 1.0.0
     */
    public val INVALID_NETWORK: ViolationCode = ViolationCode("kortex.auth.invalid-network")

    /**
     * A file is not named by a mount and a path.
     *
     * @since 1.0.0
     */
    public val INVALID_PATH: ViolationCode = ViolationCode("kortex.auth.invalid-path")

    /**
     * A client of OAuth cannot work the way it is described.
     *
     * @since 1.0.0
     */
    public val INVALID_CLIENT: ViolationCode = ViolationCode("kortex.auth.invalid-client")

    /**
     * Neither a user name nor a mail address is asked for.
     *
     * @since 1.0.0
     */
    public val MISSING_NAME: ViolationCode = ViolationCode("kortex.auth.missing-name")

    /**
     * A mail server has a user without a password, or a password without a user.
     *
     * @since 1.0.0
     */
    public val MISSING_PASSWORD: ViolationCode = ViolationCode("kortex.auth.missing-password")

    /**
     * There are no keys that protect the passwords and the personal data.
     *
     * @since 1.0.0
     */
    public val MISSING_KEYS: ViolationCode = ViolationCode("kortex.auth.missing-keys")

    /**
     * Nothing sends the messages to the users, or two things do.
     *
     * @since 1.0.0
     */
    public val MISSING_SENDER: ViolationCode = ViolationCode("kortex.auth.missing-sender")
}
