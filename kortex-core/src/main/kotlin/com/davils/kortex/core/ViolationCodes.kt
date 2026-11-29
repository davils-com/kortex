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

package com.davils.kortex.core

import com.davils.kore.core.validation.violation.ViolationCode

/**
 * The stable codes of the violations the configuration of a service reports.
 *
 * @since 1.0.0
 */
public object ViolationCodes {
    /**
     * The name of a service is missing, too long or not a label of the domain name system.
     *
     * @since 1.0.0
     */
    public val INVALID_NAME: ViolationCode = ViolationCode("kortex.invalid-name")

    /**
     * The version of a service is missing, too long or not a semantic version.
     *
     * @since 1.0.0
     */
    public val INVALID_VERSION: ViolationCode = ViolationCode("kortex.invalid-version")

    /**
     * A service has no identity.
     *
     * @since 1.0.0
     */
    public val MISSING_IDENTITY: ViolationCode = ViolationCode("kortex.missing-identity")

    /**
     * A plugin, or another plugin of the same name, is installed more than once.
     *
     * @since 1.0.0
     */
    public val DUPLICATE_PLUGIN: ViolationCode = ViolationCode("kortex.duplicate-plugin")

    /**
     * A plugin requires another plugin that is not installed.
     *
     * @since 1.0.0
     */
    public val MISSING_PLUGIN: ViolationCode = ViolationCode("kortex.missing-plugin")

    /**
     * Plugins require each other in a cycle, so none of them could start first.
     *
     * @since 1.0.0
     */
    public val PLUGIN_CYCLE: ViolationCode = ViolationCode("kortex.plugin-cycle")

    /**
     * The setup of a plugin failed, or declared no start or more than one.
     *
     * @since 1.0.0
     */
    public val INVALID_SETUP: ViolationCode = ViolationCode("kortex.invalid-setup")
}
