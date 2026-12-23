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
package com.davils.kortex.core.logging

import com.davils.konfig.core.configuration
import com.davils.kortex.core.configuration.Section
import com.davils.kortex.core.configuration.section

private const val SECTION: String = "logging"

/**
 * The section `logging` of the configuration of a service, which sets the lowest level [Logging] logs at from a
 * [LoggingModel]. The logger itself stays with the application. What the caller of `install` sets afterwards
 * overrides the section.
 *
 * @since 1.0.0
 */
public val LoggingSection: Section<LoggingModel, LoggingBuilder> =
    section(configuration<LoggingModel>(SECTION)) { model ->
        configure { level = model.level }
    }
