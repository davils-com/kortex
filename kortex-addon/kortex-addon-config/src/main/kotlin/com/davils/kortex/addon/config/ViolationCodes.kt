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

package com.davils.kortex.addon.config

import com.davils.kore.core.validation.violation.ViolationCode

/**
 * The stable codes of the violations the configuration of [Config] reports.
 *
 * @since 1.0.0
 */
public object ViolationCodes {
    /**
     * The files are read again too often or too rarely.
     *
     * @since 1.0.0
     */
    public val INVALID_INTERVAL: ViolationCode = ViolationCode("kortex.config.invalid-interval")

    /**
     * The mount of the configurations of the application is missing or cannot be the name of one.
     *
     * @since 1.0.0
     */
    public val INVALID_MOUNT: ViolationCode = ViolationCode("kortex.config.invalid-mount")

    /**
     * The prefix of the environment variables of a configuration is not upper snake case.
     *
     * @since 1.0.0
     */
    public val INVALID_PREFIX: ViolationCode = ViolationCode("kortex.config.invalid-prefix")

    /**
     * A configuration with secrets does not refuse secrets in plain text.
     *
     * @since 1.0.0
     */
    public val PLAINTEXT_SECRETS: ViolationCode = ViolationCode("kortex.config.plaintext-secrets")

    /**
     * Two configurations have the same id.
     *
     * @since 1.0.0
     */
    public val DUPLICATE: ViolationCode = ViolationCode("kortex.config.duplicate")

    /**
     * There are more configurations or profiles than konfig allows.
     *
     * @since 1.0.0
     */
    public val TOO_MANY: ViolationCode = ViolationCode("kortex.config.too-many")
}
