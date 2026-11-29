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

import com.davils.kore.core.identity.UuidV7
import com.davils.kore.core.identity.generator.UuidGenerator
import com.davils.kore.core.identity.generator.UuidV7Generator

/**
 * Describes the identity of a service and draws a new instance for it.
 *
 * Every problem of the description is reported at once.
 *
 * @param instances where the instance comes from; secure, time-ordered random identifiers by default. Tests hand in
 *   a deterministic generator.
 * @param configure the description of the identity.
 * @return the validated identity.
 * @throws com.davils.kore.core.validation.report.ValidationException when the name or the version is invalid.
 * @since 1.0.0
 */
public fun serviceIdentity(
    instances: UuidGenerator<UuidV7> = UuidV7Generator,
    configure: ServiceIdentityBuilder.() -> Unit,
): ServiceIdentity {
    val builder = ServiceIdentityBuilder(instances.next())
    builder.configure()
    return builder.build()
}
