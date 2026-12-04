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

package com.davils.kortex.core.configuration

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlin.time.Duration

private const val MAXIMUM_TEXT: Int = 64

/**
 * Writes a [Duration] of a configuration as the text Kotlin reads, such as `5s`, `1m 30s`, `250ms` or the ISO form
 * `PT5S`, instead of a number of an unnamed unit.
 *
 * ```kotlin
 * @Serializable
 * class Timeouts(@Serializable(with = DurationText::class) val call: Duration = 15.seconds)
 * ```
 *
 * A text longer than 64 characters or one Kotlin cannot read is refused with a [SerializationException], which knot
 * reports at the place of the value. A negative or infinite duration is read as written; the model checks its range.
 *
 * @since 1.0.0
 */
public object DurationText : KSerializer<Duration> {
    /**
     * Describes the duration as a text.
     *
     * @since 1.0.0
     */
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor(
            serialName = "com.davils.kortex.core.configuration.Duration",
            kind = PrimitiveKind.STRING,
        )

    /**
     * Writes [value] as its shortest text, such as `1m 30s`.
     *
     * @param encoder the encoder.
     * @param value the duration.
     * @since 1.0.0
     */
    override fun serialize(encoder: Encoder, value: Duration) {
        encoder.encodeString(value.toString())
    }

    /**
     * Reads a duration from its text.
     *
     * @param decoder the decoder.
     * @return the duration.
     * @throws SerializationException if the text is too long or no duration.
     * @since 1.0.0
     */
    override fun deserialize(decoder: Decoder): Duration {
        val text = decoder.decodeString()
        if (text.length > MAXIMUM_TEXT) throw refused()
        return Duration.parseOrNull(text) ?: throw refused()
    }

    private fun refused(): SerializationException =
        SerializationException("The text is no duration such as 5s or 1m 30s")
}
