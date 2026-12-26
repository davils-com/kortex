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

package com.davils.kortex.addon.redis.internal

import com.davils.konfig.core.secret.Secret
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.validate
import com.davils.kortex.addon.redis.RedisCacheModel
import com.davils.kortex.addon.redis.RedisConnectionModel
import com.davils.kortex.addon.redis.RedisCredentialsModel
import com.davils.kortex.addon.redis.RedisModel
import com.davils.kortex.addon.redis.RedisTopology
import com.davils.kortex.addon.redis.fixture.ANCHOR
import com.davils.kortex.core.configuration.TlsMaterial
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlin.time.Duration

private const val LONG: Int = 300
private const val MANY: Int = 65
private const val USER: String = "orders"
private const val FIRST: String = "a.internal"
private val tls: TlsMaterial = TlsMaterial(anchorNames = listOf(ANCHOR))

private fun isValid(model: Validatable): Boolean = model.validate("model").isValid

class RulesTest : FunSpec({
    context("the rules of the section") {
        test("refuse what the start would ignore") {
            val cluster = RedisTopology.Cluster
            val login = RedisCredentialsModel(user = USER, passwordFile = "a")
            val models = listOf(
                RedisModel(addressNames = listOf(FIRST, "b.internal"), tls = tls),
                RedisModel(topology = cluster, addressNames = listOf(FIRST), tls = tls, database = 1),
                RedisModel(topology = cluster, addressNames = listOf(FIRST), tls = tls, replicaNames = listOf(FIRST)),
                RedisModel(topology = cluster, addressNames = listOf(FIRST), tls = tls, sentinelCredentials = login),
            )
            models.filter(::isValid) shouldBe emptyList()
            isValid(RedisModel(addressNames = listOf(FIRST), tls = tls, credentials = login)) shouldBe true
        }

        test("need one password and a user the server can have") {
            val secret = Secret("phrase-for-tests")
            val models = listOf(
                RedisCredentialsModel(user = USER),
                RedisCredentialsModel(user = USER, password = secret, passwordFile = "a"),
                RedisCredentialsModel(user = "", password = secret),
                RedisCredentialsModel(user = "a b", password = secret),
                RedisCredentialsModel(user = "a".repeat(LONG), password = secret),
            )
            models.filter(::isValid) shouldBe emptyList()
            isValid(RedisCredentialsModel(user = USER, password = secret)) shouldBe true
        }

        test("bound durations, names and the number of caches") {
            val caches = List(MANY) { number -> "cache-$number" to RedisCacheModel() }.toMap()
            val long = "a".repeat(LONG)
            val models = listOf(
                RedisConnectionModel(commandTimeout = Duration.INFINITE),
                RedisModel(addressNames = listOf(FIRST), tls = tls, describedCaches = caches),
                RedisModel(addressNames = listOf(FIRST), tls = tls, clientName = long),
                RedisModel(addressNames = listOf(FIRST), tls = tls, master = long),
                RedisModel(addressNames = listOf(FIRST), tls = tls, master = "a b"),
            )
            models.filter(::isValid) shouldBe emptyList()
        }
    }
})
