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

package com.davils.kortex.addon.config

import com.davils.konfig.core.configuration
import com.davils.konfig.store.StoreLimits
import com.davils.kortex.addon.config.fixture.LimitsDefinition
import com.davils.kortex.addon.config.fixture.UnsafeDefinition
import com.davils.kortex.fixture.configuration.LimitCheck
import com.davils.kortex.fixture.configuration.MemoryMaterials
import com.davils.kortex.fixture.configuration.checkRoundTrips
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import kotlin.time.Duration.Companion.minutes

private const val MOUNT: String = "settings"
private const val PROFILES: Int = 17

private fun codesOf(configure: ConfigBuilder.() -> Unit): Set<String> {
    val builder = ConfigBuilder()
    builder.configure()
    val errors = builder.validate().errors
    return errors.map { violation -> violation.code.value }.toSet()
}

class ConfigModelTest : FunSpec({
    context("the section config") {
        test("keeps its value over a round trip and shows it") {
            val full = ConfigModel(interval = 2.minutes, mount = MOUNT)
            checkRoundTrips(serializer = ConfigModel.serializer(), empty = ConfigModel(), full = full)
            full shouldNotBe ConfigModel(interval = 2.minutes)
            full shouldNotBe ConfigModel(mount = MOUNT)
            (full == Any()) shouldBe false
            full.hashCode() shouldBe ConfigModel(interval = 2.minutes, mount = MOUNT).hashCode()
            full.toString() shouldBe """ConfigModel(interval=2m, mount="settings")"""
            ConfigModel().toString() shouldBe """ConfigModel(interval=30s, mount="none")"""
        }

        test("refuses what the start would refuse") {
            val check = LimitCheck(
                section = ConfigSection,
                serializer = ConfigModel.serializer(),
                materials = MemoryMaterials().materials(),
                builder = ::ConfigBuilder,
            )
            check.accepts("interval: 1s")
            check.accepts("interval: 1h")
            check.accepts("mount: settings")
            check.refuses("interval: 999ms")
            check.refuses("interval: 61m")
            check.refuses("mount: Settings")
        }
    }

    context("the description of the addon") {
        test("refuses configurations without a mount, twice, or with secrets in plain text") {
            codesOf { configuration(LimitsDefinition) } shouldBe setOf("kortex.config.invalid-mount")
            codesOf {
                mount = MOUNT
                configuration(LimitsDefinition)
                configuration(LimitsDefinition) { environmentPrefix = "limits" }
                configuration(UnsafeDefinition)
            } shouldBe setOf(
                "kortex.config.invalid-prefix",
                "kortex.config.plaintext-secrets",
            )
            codesOf {
                mount = MOUNT
                configuration(LimitsDefinition)
                configuration(LimitsDefinition)
                profiles(*Array(PROFILES) { index -> "p$index" })
            } shouldBe setOf("kortex.config.duplicate", "kortex.config.too-many")
        }

        test("refuses more configurations than konfig opens and takes one without secrets as it is") {
            codesOf {
                mount = MOUNT
                repeat(StoreLimits.MAX_OPEN + 1) { index -> configuration(configuration<ConfigModel>("c$index")) }
            } shouldBe setOf("kortex.config.too-many")
        }

        test("shows no value") {
            val empty = ConfigBuilder().build()
            empty.toString() shouldContain "mount=none"
            val builder = ConfigBuilder()
            builder.mount = MOUNT
            builder.configuration(LimitsDefinition)
            val built = builder.build()
            built.toString() shouldBe "ConfigConfiguration(interval=30s, mount=settings, profiles=[], " +
                "configurations=[limits], sections=[])"
            built.declarations.single().toString() shouldBe
                "ConfigDeclaration(limits, isProfiled=true, onInvalid=Refuse)"
        }
    }
})
