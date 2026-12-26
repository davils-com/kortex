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

/**
 * Why the addon [Auth] writes to a user.
 *
 * @since 1.0.0
 */
public enum class MessageKind(internal val stored: String, internal val hasToken: Boolean = false) {
    /**
     * Somebody registered with the address; the token of the message proves that it is theirs.
     *
     * @since 1.0.0
     */
    VerifyAddress(stored = "verify-address", hasToken = true),

    /**
     * Somebody registered with the address of an account that exists. The answer to the registration does not say so,
     * only the owner of the address learns it.
     *
     * @since 1.0.0
     */
    AlreadyRegistered("already-registered"),

    /**
     * Somebody asked for a new password; the token of the message allows to set one.
     *
     * @since 1.0.0
     */
    ResetPassword(stored = "reset-password", hasToken = true),

    /**
     * The password changed.
     *
     * @since 1.0.0
     */
    PasswordChanged("password-changed"),

    /**
     * Somebody signed in from a device the account never used.
     *
     * @since 1.0.0
     */
    NewDevice("new-device"),

    /**
     * A second factor was added.
     *
     * @since 1.0.0
     */
    FactorAdded("factor-added"),

    /**
     * A second factor was removed.
     *
     * @since 1.0.0
     */
    FactorRemoved("factor-removed"),

    /**
     * An administrator invited the user; the token of the message allows to register.
     *
     * @since 1.0.0
     */
    Invitation(stored = "invitation", hasToken = true),
}
