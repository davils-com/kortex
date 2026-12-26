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

package com.davils.kortex.example.people

import com.davils.konfig.core.configuration
import com.davils.konfig.core.validated
import com.davils.kortex.core.configuration.Section
import com.davils.kortex.core.configuration.section
import com.davils.krypt.tls.TlsRole

private const val HTTP_1_1: String = "http/1.1"

internal val PeopleSection: Section<PeopleModel, Places> =
    section(configuration<PeopleModel>("people") { validated() }) { found ->
        val context = context(role = TlsRole.Client, material = found.tls, at = "/tls") {
            applicationProtocols = listOf(HTTP_1_1)
        }
        configure {
            model = found
            tls = context
        }
    }
