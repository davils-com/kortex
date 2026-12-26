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

package com.davils.kortex.addon.authguard.permission

/**
 * Why a call may go on or not.
 *
 * @since 1.0.0
 */
public enum class DecisionReason {
    /**
     * A role allows it, and none forbids it.
     *
     * @since 1.0.0
     */
    Granted,

    /**
     * A role forbids it, or what a rule that forbids it asks for is not known.
     *
     * @since 1.0.0
     */
    Denied,

    /**
     * No role of the caller allows it.
     *
     * @since 1.0.0
     */
    NotGranted,

    /**
     * A role would allow it, but not for this resource or under these conditions.
     *
     * @since 1.0.0
     */
    Unmet,

    /**
     * A role allows it to a user who signed in more strongly or more recently. The user has to sign in again; before
     * the operation runs, the agent answers 401 with `insufficient_user_authentication` of RFC 9470, and an app then
     * asks the auth service for a login with `acr_values` or `max_age`.
     *
     * @since 1.0.0
     */
    Unproven,

    /**
     * The application the user signed in to may not do this for them.
     *
     * @since 1.0.0
     */
    OutOfScope,

    /**
     * The agent did not declare the permission, or its resource is missing or of another type.
     *
     * @since 1.0.0
     */
    Undeclared,

    /**
     * There is no call with a token.
     *
     * @since 1.0.0
     */
    Anonymous,

    /**
     * The rights are not known at the moment, or not fresh enough for a critical permission.
     *
     * @since 1.0.0
     */
    Unavailable,
}
