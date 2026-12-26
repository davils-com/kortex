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

package com.davils.kortex.addon.config.internal

import com.davils.konfig.core.secret.SecretResolution
import com.davils.kortex.fixture.configuration.MemoryMaterials
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class MaterialSecretsTest : FunSpec({
    context("the secrets of the directory of secrets") {
        test("are resolved for references to files and fail when they are missing") {
            val secrets = MaterialSecrets(MemoryMaterials().materials())
            secrets.scheme shouldBe "file"
            secrets.resolve("orders/password") shouldBe SecretResolution.Failed
        }
    }
})
