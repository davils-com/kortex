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

package com.davils.kortex.addon.postgres.internal

import com.davils.konfig.core.secret.Secret
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.validate
import com.davils.kortex.addon.postgres.PostgresCredentialsModel
import com.davils.kortex.addon.postgres.PostgresEndpointModel
import com.davils.kortex.addon.postgres.PostgresModel
import com.davils.kortex.addon.postgres.PostgresNotificationModel
import com.davils.kortex.addon.postgres.PostgresPoolModel
import com.davils.kortex.addon.postgres.PostgresReplicaModel
import com.davils.kortex.addon.postgres.PostgresTelemetryModel
import com.davils.kortex.addon.postgres.PostgresTenancyModel
import com.davils.kostgres.core.tenancy.TenancyMode
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlin.time.Duration

private const val ORDERS: String = "orders"
private const val LONG: Int = 65
private const val HOSTS: Int = 100

private fun isValid(model: Validatable): Boolean = model.validate("model").isValid

class RulesTest : FunSpec({
    context("the rules of the section") {
        test("refuse what no text of a configuration can say") {
            val endless = Duration.INFINITE
            val models = listOf(
                PostgresPoolModel(maxLifetime = endless),
                PostgresPoolModel(idleTimeout = endless),
                PostgresTelemetryModel(slowTransaction = endless),
                PostgresNotificationModel(pollInterval = endless),
                PostgresReplicaModel(maxDelay = endless),
            )
            models.filter(::isValid) shouldBe emptyList()
        }

        test("take one password at most") {
            val secret = Secret("phrase-for-tests")
            isValid(PostgresCredentialsModel(user = ORDERS, password = secret, passwordFile = "a")) shouldBe false
            isValid(PostgresCredentialsModel(user = ORDERS, password = secret)) shouldBe true
            isValid(PostgresCredentialsModel(user = ORDERS, passwordFile = "a")) shouldBe true
        }

        test("bound names and lists") {
            val long = "a".repeat(LONG)
            val hosts = List(HOSTS) { number -> "replica-$number.internal" }
            val models = listOf(
                PostgresCredentialsModel(user = long),
                PostgresCredentialsModel(user = "a\tb"),
                PostgresModel(applicationName = long),
                PostgresModel(applicationName = "a\nb"),
                PostgresReplicaModel(hostNames = hosts),
                PostgresEndpointModel(database = ORDERS, failoverHosts = hosts),
                PostgresTenancyModel(mode = TenancyMode.Row, setting = "app."),
                PostgresTenancyModel(mode = TenancyMode.Schema, schemaPrefix = "a".repeat(LONG)),
            )
            models.filter(::isValid) shouldBe emptyList()
            isValid(PostgresTenancyModel(mode = TenancyMode.Schema, schemaPrefix = "tenant_")) shouldBe true
        }
    }
})
