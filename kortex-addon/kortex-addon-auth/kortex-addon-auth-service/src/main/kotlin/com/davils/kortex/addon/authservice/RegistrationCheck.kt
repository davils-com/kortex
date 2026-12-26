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
 * A check of the application for a registration, such as whether a customer number exists.
 *
 * It runs after the checks of the addon and before the account is created, so everything it sees has the kind and the
 * limits the tenant asks for. The address is not verified yet. A check that throws or takes longer than five seconds
 * creates no account: the user is told to try again later.
 *
 * Contribute it through [RegistrationChecks].
 *
 * @since 1.0.0
 */
public interface RegistrationCheck {
    /**
     * The name of the check, unique in the service.
     *
     * @since 1.0.0
     */
    public val name: String

    /**
     * Checks a registration.
     *
     * @param applicant who registers.
     * @return the problems by the name of the field, or of `username`, `email` or `phone`; none lets the user in. The
     * user sees them, so a check that tells known addresses from unknown ones reveals who has an account.
     * @since 1.0.0
     */
    public suspend fun check(applicant: Applicant): Map<String, FieldProblem>
}
