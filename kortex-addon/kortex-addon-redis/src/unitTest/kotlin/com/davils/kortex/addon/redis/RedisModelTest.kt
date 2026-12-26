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

package com.davils.kortex.addon.redis

import com.davils.konfig.core.secret.Secret
import com.davils.kortex.addon.redis.fixture.DistinctModels
import com.davils.kortex.addon.redis.fixture.PHRASE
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

class RedisModelTest : FunSpec({
    context("the section redis") {
        test("keeps its value over a round trip, and so does every part") {
            checkModel(
                serializer = RedisCacheModel.serializer(),
                empty = RedisCacheModel(),
                full = DistinctModels.redisCacheModel,
            )
            checkModel(
                serializer = RedisConnectionModel.serializer(),
                empty = RedisConnectionModel(),
                full = DistinctModels.redisConnectionModel,
            )
            checkModel(
                serializer = RedisCredentialsModel.serializer(),
                empty = RedisCredentialsModel(),
                full = DistinctModels.redisCredentialsModel,
            )
            checkModel(
                serializer = RedisDiscoveryModel.serializer(),
                empty = RedisDiscoveryModel(),
                full = DistinctModels.redisDiscoveryModel,
            )
            checkModel(
                serializer = RedisLimitModel.serializer(),
                empty = RedisLimitModel(),
                full = DistinctModels.redisLimitModel,
            )
            checkModel(serializer = RedisModel.serializer(), empty = RedisModel(), full = DistinctModels.redisModel)
            checkModel(
                serializer = RedisPoolModel.serializer(),
                empty = RedisPoolModel(),
                full = DistinctModels.redisPoolModel,
            )
            checkModel(
                serializer = RedisPubSubModel.serializer(),
                empty = RedisPubSubModel(),
                full = DistinctModels.redisPubSubModel,
            )
            checkModel(
                serializer = RedisResilienceModel.serializer(),
                empty = RedisResilienceModel(),
                full = DistinctModels.redisResilienceModel,
            )
        }

        test("shows its values without a secret") {
            val login = RedisCredentialsModel(user = "orders", password = Secret(PHRASE))
            val shown = RedisModel(credentials = login, addressNames = listOf("redis.internal")).toString()
            shown shouldContain "password=****"
            shown shouldContain "addresses=[\"redis.internal\"]"
            shown shouldNotContain PHRASE
        }
    }
})
