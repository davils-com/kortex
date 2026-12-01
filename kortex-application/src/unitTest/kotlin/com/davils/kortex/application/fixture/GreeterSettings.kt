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

package com.davils.kortex.application.fixture

import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kore.core.validation.violation.ViolationCode
import com.davils.krypt.core.SecretText
import com.davils.krypt.tls.TlsContext

internal class GreeterSettings(
    val greeting: String,
    val port: Int,
    val token: SecretText?,
    val tls: TlsContext?,
) : Validatable {
    override fun ValidationScope.validate() {
        if (greeting.isNotBlank()) return
        fail(::greeting, "must not be blank", BLANK)
    }

    companion object {
        val BLANK: ViolationCode = ViolationCode("test.blank")
    }
}
