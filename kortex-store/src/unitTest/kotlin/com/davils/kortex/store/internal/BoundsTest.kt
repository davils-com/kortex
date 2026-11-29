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

package com.davils.kortex.store.internal

import com.davils.kortex.store.Key
import com.davils.kortex.store.KeyRange
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.byte
import io.kotest.property.arbitrary.byteArray
import io.kotest.property.arbitrary.int
import io.kotest.property.checkAll
import kotlinx.io.bytestring.ByteString

private const val HIGH: Byte = -1
private const val LOW: Byte = 1
private const val MAX_BYTES: Int = 6

private fun keyOf(vararg bytes: Byte): Key = Key(ByteString(bytes))

class BoundsTest : FunSpec({
    context("the order of keys") {
        test("compares bytes as unsigned numbers and a prefix first") {
            (keyOf(HIGH) > keyOf(LOW)) shouldBe true
            (keyOf(LOW) < keyOf(LOW, LOW)) shouldBe true
            keyOf(LOW).compareTo(keyOf(LOW)) shouldBe 0
        }

        test("is a total order") {
            val bytes = Arb.byteArray(Arb.int(1..MAX_BYTES), Arb.byte())
            checkAll(bytes, bytes) { left, right ->
                val forward = compareBytes(left = ByteString(left), right = ByteString(right))
                val backward = compareBytes(left = ByteString(right), right = ByteString(left))
                (forward == 0) shouldBe left.contentEquals(right)
                Integer.signum(forward) shouldBe -Integer.signum(backward)
            }
        }
    }

    context("the bounds of a range") {
        test("hold exactly the keys of the range") {
            val prefix = KeyRange.Prefix(Key.of("ab")).bounds()
            prefix.contains(Key.of("ab").bytes) shouldBe true
            prefix.contains(Key.of("abz").bytes) shouldBe true
            prefix.contains(Key.of("ac").bytes) shouldBe false
            prefix.contains(Key.of("aa").bytes) shouldBe false
            val single = KeyRange.Single(Key.of("ab")).bounds()
            single.contains(Key.of("ab").bytes) shouldBe true
            single.contains(Key.of("ab0").bytes) shouldBe false
            val between = KeyRange.Between(start = Key.of("b"), end = Key.of("d")).bounds()
            between.contains(Key.of("c").bytes) shouldBe true
            between.contains(Key.of("d").bytes) shouldBe false
            val from = KeyRange.From(Key.of("b")).bounds()
            from.contains(Key.of("zz").bytes) shouldBe true
            KeyRange.All.bounds().contains(keyOf(LOW).bytes) shouldBe true
        }

        test("end a prefix of the highest bytes nowhere and skip trailing ones") {
            KeyRange.Prefix(keyOf(HIGH, HIGH)).bounds().end shouldBe null
            KeyRange.Prefix(keyOf(LOW, HIGH)).bounds().end shouldBe ByteString(byteArrayOf(2))
        }

        test("cover only ranges within them") {
            val prefix = KeyRange.Prefix(Key.of("a")).bounds()
            prefix.covers(KeyRange.Prefix(Key.of("ab")).bounds()) shouldBe true
            prefix.covers(KeyRange.Single(Key.of("a")).bounds()) shouldBe true
            prefix.covers(KeyRange.From(Key.of("ab")).bounds()) shouldBe false
            prefix.covers(KeyRange.All.bounds()) shouldBe false
            KeyRange.All.bounds().covers(KeyRange.From(Key.of("q")).bounds()) shouldBe true
            val single = KeyRange.Single(Key.of("b")).bounds()
            single.covers(prefix) shouldBe false
            val between = KeyRange.Between(start = Key.of("a"), end = Key.of("c")).bounds()
            between.covers(KeyRange.Between(start = Key.of("b"), end = Key.of("d")).bounds()) shouldBe false
        }
    }
})
