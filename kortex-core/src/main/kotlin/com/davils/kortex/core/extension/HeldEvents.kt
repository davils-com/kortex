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

package com.davils.kortex.core.extension

import com.davils.kaddon.core.addon.AddonContext
import com.davils.konfetti.core.Event
import com.davils.konfetti.core.TopicKey
import com.davils.konfetti.core.publish.Emitter
import com.davils.kore.core.annotation.DavilsInternal
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

/**
 * Holds the events of an addon until every addon of the service started. An addon that requires no other one starts
 * before `Logging`, so what it publishes from its `start` would reach no log.
 *
 * ```kotlin
 * val held = HeldEvents(LedgerEvent.TOPIC)
 * started { held.follow(this) }
 * start { explained { Ledger.connect(settings, held) } }
 * ```
 *
 * Thread-safe.
 *
 * @param E the type of the events.
 * @param topic the topic the events are published on.
 * @since 1.0.0
 */
@DavilsInternal
public class HeldEvents<E : Event>(private val topic: TopicKey<E>) {
    private val held: Channel<E> = Channel(Channel.UNLIMITED)

    /**
     * Publishes [event] once [follow] runs, in the order the events were sent.
     *
     * @param event the event.
     * @since 1.0.0
     */
    public fun send(event: E) {
        val _ = held.trySend(event)
    }

    /**
     * Publishes what was sent so far and everything that follows until the addon stops. An addon calls it once, from
     * its `started` block.
     *
     * @param context the context of the addon.
     * @since 1.0.0
     */
    public fun follow(context: AddonContext) {
        val emitter = Emitter(context.events, topic)
        val _ = context.scope.launch {
            for (event in held) emitter.send(event)
        }
    }

    /**
     * Shows the topic.
     *
     * @return the held events as text.
     * @since 1.0.0
     */
    override fun toString(): String = "HeldEvents(${topic.name})"
}
