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

package com.davils.kortex.addon.postgres

import com.davils.kortex.addon.postgres.fixture.DistinctModels
import com.davils.kortex.addon.postgres.fixture.FullModels
import com.davils.kortex.fixture.configuration.checkRoundTrips
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlinx.serialization.KSerializer

private fun <T : Any> checkModel(serializer: KSerializer<T>, empty: T, full: T) {
    checkRoundTrips(serializer = serializer, empty = empty, full = full)
    full shouldNotBe empty
    full.hashCode() shouldNotBe empty.hashCode()
    full.toString() shouldNotBe empty.toString()
    (full == Any()) shouldBe false
}

class PostgresModelTest : FunSpec({
    context("the section postgres") {
        test("keeps its value over a round trip, and so does every part") {
            checkRoundTrips(serializer = PostgresModel.serializer(), empty = PostgresModel(), full = FullModels.model)
            checkModel(
                serializer = PostgresConnectionModel.serializer(),
                empty = PostgresConnectionModel(),
                full = DistinctModels.postgresConnectionModel,
            )
            checkModel(
                serializer = PostgresCoordinationModel.serializer(),
                empty = PostgresCoordinationModel(),
                full = DistinctModels.postgresCoordinationModel,
            )
            checkModel(
                serializer = PostgresCredentialsModel.serializer(),
                empty = PostgresCredentialsModel(),
                full = DistinctModels.postgresCredentialsModel,
            )
            checkModel(
                serializer = PostgresEndpointModel.serializer(),
                empty = PostgresEndpointModel(),
                full = DistinctModels.postgresEndpointModel,
            )
            checkModel(
                serializer = PostgresExposedModel.serializer(),
                empty = PostgresExposedModel(),
                full = DistinctModels.postgresExposedModel,
            )
            checkModel(
                serializer = PostgresHandshakeModel.serializer(),
                empty = PostgresHandshakeModel(),
                full = DistinctModels.postgresHandshakeModel,
            )
            checkModel(
                serializer = PostgresMigrationModel.serializer(),
                empty = PostgresMigrationModel(),
                full = DistinctModels.postgresMigrationModel,
            )
            checkModel(
                serializer = PostgresModel.serializer(),
                empty = PostgresModel(),
                full = DistinctModels.postgresModel,
            )
            checkModel(
                serializer = PostgresNotificationModel.serializer(),
                empty = PostgresNotificationModel(),
                full = DistinctModels.postgresNotificationModel,
            )
            checkModel(
                serializer = PostgresOutboxModel.serializer(),
                empty = PostgresOutboxModel(),
                full = DistinctModels.postgresOutboxModel,
            )
            checkModel(
                serializer = PostgresPoolModel.serializer(),
                empty = PostgresPoolModel(),
                full = DistinctModels.postgresPoolModel,
            )
            checkModel(
                serializer = PostgresReplicaModel.serializer(),
                empty = PostgresReplicaModel(),
                full = DistinctModels.postgresReplicaModel,
            )
            checkModel(
                serializer = PostgresTelemetryModel.serializer(),
                empty = PostgresTelemetryModel(),
                full = DistinctModels.postgresTelemetryModel,
            )
            checkModel(
                serializer = PostgresTenancyModel.serializer(),
                empty = PostgresTenancyModel(),
                full = DistinctModels.postgresTenancyModel,
            )
            checkModel(
                serializer = PostgresTransactionModel.serializer(),
                empty = PostgresTransactionModel(),
                full = DistinctModels.postgresTransactionModel,
            )
        }

        test("shows its values without a secret") {
            val shown = PostgresModel(credentials = FullModels.secret, owner = FullModels.credentials).toString()
            shown shouldContain "password=****"
            shown shouldContain "passwordFile=\"service\""
            shown shouldNotContain FullModels.PHRASE
            PostgresModel().toString() shouldContain "owner=none"
            FullModels.model.toString() shouldContain "failover=[\"second.internal\"]"
        }
    }
})
