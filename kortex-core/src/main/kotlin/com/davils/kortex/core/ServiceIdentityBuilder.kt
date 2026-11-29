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

import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import com.davils.kore.core.identity.UuidV7

/**
 * Describes who a service is: its name and its version. The instance is drawn for the service and never set here.
 *
 * Not thread-safe: a builder is filled by one caller and sealed by its evaluation, after which every setter throws.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class ServiceIdentityBuilder internal constructor(private val instance: UuidV7) :
    ValidatingBuilder<ServiceIdentity>() {
    override val subject: String get() = "identity"

    /**
     * The name of the service, shared by all its instances: a label of the domain name system of at most
     * [Limits.MAX_SERVICE_NAME_LENGTH] characters of lower-case letters, digits and single dashes that starts with a
     * letter and ends with a letter or a digit, such as `orders` or `payment-gateway`. Required.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var name: String = ""
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The version of the service as a semantic version of at most [Limits.MAX_VERSION_LENGTH] characters, such as
     * `1.4.0` or `2.0.0-rc.1`. Required.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var version: String = ""
        set(value) {
            checkOpen()
            field = value
        }

    override fun assemble(): ServiceIdentity = ServiceIdentity(
        name = name,
        versionText = version,
        instance = instance,
    )
}
