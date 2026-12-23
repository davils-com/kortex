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

package com.davils.kortex.network.enrollment

import com.davils.konfig.core.configuration
import com.davils.konfig.core.validated
import com.davils.konnect.core.port.Port
import com.davils.kortex.core.configuration.Section
import com.davils.kortex.core.configuration.section

private const val SECTION: String = "enrollment"
private const val ANCHORS: String = "/anchors"

/**
 * The section `enrollment` of the configuration of a service, which describes its [enroll] from an [EnrollmentModel].
 *
 * ```kotlin
 * launch(arguments) {
 *     sections(EnrollmentSection)
 *     kortex { settings ->
 *         val enrolled = enroll(settings.materials.crypto) { settings[EnrollmentSection].applyTo(this) }
 *     }
 * }
 * ```
 *
 * The preparation loads the anchors through the materials of the application and turns the token into a
 * `SecretText`; every missing or broken certificate is reported at once. It enrolls nothing: the token is consumed by
 * [enroll] alone.
 *
 * @since 1.0.0
 */
public val EnrollmentSection: Section<EnrollmentModel, EnrollmentBuilder> =
    section(configuration<EnrollmentModel>(SECTION) { validated() }) { model ->
        val trusted = certificates(model.anchors, at = ANCHORS)
        val joining = model.token?.let(::secretText)
        configure {
            hosts = model.hosts
            port = Port(model.port)
            service = model.service
            trustDomain = model.trustDomain
            anchors = trusted
            token = joining
        }
    }
