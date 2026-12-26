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

import com.davils.kaddon.core.addon.AddonContext
import com.davils.kredis.core.Client
import com.davils.kredis.core.codec.Codec
import com.davils.kredis.core.command.Commands
import com.davils.kredis.patterns.idempotency.IdempotencyBuilder
import com.davils.kredis.patterns.idempotency.IdempotencyStore
import com.davils.kredis.patterns.idempotency.idempotencyStore
import com.davils.kredis.patterns.lock.Locks
import com.davils.kredis.patterns.lock.LocksBuilder
import com.davils.kredis.patterns.queue.Queue
import com.davils.kredis.patterns.queue.QueueBuilder
import com.davils.kredis.patterns.ratelimit.RateLimit
import com.davils.kredis.patterns.ratelimit.RateLimiter
import com.davils.kredis.patterns.ratelimit.RateLimiterBuilder
import com.davils.kredis.pubsub.PubSub
import com.davils.kredis.patterns.lock.locks as locksOf
import com.davils.kredis.patterns.queue.queue as queueOf
import com.davils.kredis.patterns.ratelimit.rateLimiter as rateLimiterOf

internal class Patterns(private val context: AddonContext) {
    fun locks(commands: Commands, pubSub: PubSub?, block: LocksBuilder.() -> Unit): Locks = locksOf(commands) {
        this.pubSub = pubSub
        timeSource = context.timeSource
        meters = context.meters
        events = context.events
        logger = context.logger
        block()
    }

    fun rateLimiter(commands: Commands, limit: RateLimit, block: RateLimiterBuilder.() -> Unit): RateLimiter =
        rateLimiterOf(commands, limit) {
            meters = context.meters
            events = context.events
            block()
        }

    fun idempotency(commands: Commands, block: IdempotencyBuilder.() -> Unit): IdempotencyStore =
        idempotencyStore(commands) {
            meters = context.meters
            events = context.events
            logger = context.logger
            block()
        }

    fun <V> queue(client: Client, codec: Codec<V>, block: QueueBuilder.() -> Unit): Queue<V> = queueOf(client, codec) {
        timeSource = context.timeSource
        meters = context.meters
        events = context.events
        logger = context.logger
        failures = context.failures
        block()
    }
}
