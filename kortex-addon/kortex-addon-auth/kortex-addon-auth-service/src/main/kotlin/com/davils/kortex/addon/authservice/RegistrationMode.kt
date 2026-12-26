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
 * Who may create an account of a tenant.
 *
 * @since 1.0.0
 */
public enum class RegistrationMode {
    /**
     * Everyone, once the mail address is verified.
     *
     * @since 1.0.0
     */
    Open,

    /**
     * Everyone, but an administrator admits the account after the mail address is verified.
     *
     * @since 1.0.0
     */
    Approval,

    /**
     * Only the holder of an invitation, which names the mail address.
     *
     * @since 1.0.0
     */
    Invitation,

    /**
     * Nobody; administrators create the accounts.
     *
     * @since 1.0.0
     */
    Closed,
}
