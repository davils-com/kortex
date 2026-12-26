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

import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * The defaults of [Auth] and the bounds of its configuration.
 *
 * @since 1.0.0
 */
public object Limits {
    /**
     * How many passwords an instance checks at once by default.
     *
     * @since 1.0.0
     */
    public const val DEFAULT_PARALLELISM: Int = 4

    /**
     * The most passwords an instance checks at once.
     *
     * @since 1.0.0
     */
    public const val MAX_PARALLELISM: Int = 1_024

    /**
     * How many checks wait by default.
     *
     * @since 1.0.0
     */
    public const val DEFAULT_QUEUE: Int = 64

    /**
     * The most checks that wait.
     *
     * @since 1.0.0
     */
    public const val MAX_QUEUE: Int = 100_000

    /**
     * The most fields of a registration next to the identifiers.
     *
     * @since 1.0.0
     */
    public const val MAX_FIELDS: Int = 100

    /**
     * The most passwords of the list nobody may use; each takes eight bytes of memory.
     *
     * @since 1.0.0
     */
    public const val MAX_KNOWN_PASSWORDS: Int = 5_000_000

    /**
     * The port a mail server takes mails at by default.
     *
     * @since 1.0.0
     */
    public const val SUBMISSION_PORT: Int = 587

    /**
     * The highest port.
     *
     * @since 1.0.0
     */
    public const val MAX_PORT: Int = 65_535

    /**
     * The most scopes, and the most audiences, a client has.
     *
     * @since 1.0.0
     */
    public const val MAX_SCOPES: Int = 200

    /**
     * The most addresses a user may return to.
     *
     * @since 1.0.0
     */
    public const val MAX_REDIRECTS: Int = 50

    /**
     * How many wrong attempts for an account are free.
     *
     * @since 1.0.0
     */
    public const val DEFAULT_ATTEMPTS: Int = 5

    /**
     * The most wrong attempts for an account, and the most mails, that can be free.
     *
     * @since 1.0.0
     */
    public const val MAX_ATTEMPTS: Int = 100

    /**
     * How many wrong attempts from an address are free.
     *
     * @since 1.0.0
     */
    public const val DEFAULT_NETWORK_ATTEMPTS: Int = 100

    /**
     * The most wrong attempts from an address that can be free.
     *
     * @since 1.0.0
     */
    public const val MAX_NETWORK_ATTEMPTS: Int = 100_000

    /**
     * How many mails a person can be sent in a row.
     *
     * @since 1.0.0
     */
    public const val DEFAULT_MESSAGES: Int = 3

    /**
     * After which time a wrong attempt is forgotten.
     *
     * @since 1.0.0
     */
    public val recoveries: ClosedRange<Duration> = 1.seconds..24.hours

    /**
     * How long somebody waits after too many attempts.
     *
     * @since 1.0.0
     */
    public val pauses: ClosedRange<Duration> = 1.seconds..24.hours

    /**
     * How long the link of a mail can be used.
     *
     * @since 1.0.0
     */
    public val confirmations: ClosedRange<Duration> = 10.minutes..30.days

    /**
     * How long a user has for the second factor.
     *
     * @since 1.0.0
     */
    public val attempts: ClosedRange<Duration> = 1.minutes..30.minutes

    /**
     * How long a login counts as fresh.
     *
     * @since 1.0.0
     */
    public val proofs: ClosedRange<Duration> = 1.minutes..1.days

    /**
     * How long a session lasts.
     *
     * @since 1.0.0
     */
    public val sessions: ClosedRange<Duration> = 5.minutes..400.days

    /**
     * How often the keys are read again.
     *
     * @since 1.0.0
     */
    public val rotations: ClosedRange<Duration> = 1.seconds..24.hours

    /**
     * How long an access token is valid. An agent that cannot reach the service accepts it this long after a logout.
     *
     * @since 1.0.0
     */
    public val accesses: ClosedRange<Duration> = 1.minutes..1.hours

    /**
     * How long a client may go on without its user.
     *
     * @since 1.0.0
     */
    public val offline: ClosedRange<Duration> = 1.hours..400.days

    /**
     * How old a key that signs tokens gets.
     *
     * @since 1.0.0
     */
    public val keyAges: ClosedRange<Duration> = 1.days..400.days

    /**
     * How long the audit trail can be kept.
     *
     * @since 1.0.0
     */
    public val audits: ClosedRange<Duration> = 90.days..3_650.days
}
