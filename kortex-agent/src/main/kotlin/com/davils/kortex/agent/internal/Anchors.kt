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

package com.davils.kortex.agent.internal

import com.davils.kortex.agent.AgentBuilder
import com.davils.krypt.spiffe.TrustDomain
import com.davils.krypt.x509.Certificate

internal const val MAX_ANCHORS: Int = 8

internal fun isBounded(offered: List<Certificate>): Boolean = offered.isNotEmpty() && offered.size <= MAX_ANCHORS

internal fun isFollowing(current: Long, sequence: Long): Boolean =
    sequence >= current && sequence - current <= AgentBuilder.MAX_SEQUENCE_STEP

internal fun isAccepted(
    current: Anchored,
    offered: List<Certificate>,
    sequence: Long,
    isOverlapRequired: Boolean,
): Boolean {
    val isOverlapping = !isOverlapRequired || offered.any { anchor -> anchor in current.anchors }
    return isBounded(offered) && isFollowing(current.sequence, sequence) && isOverlapping
}

internal fun anchoredAfter(
    current: Anchored,
    trustDomain: TrustDomain,
    offered: List<Certificate>,
    sequence: Long,
    isOverlapRequired: Boolean,
): Anchored {
    val isTaken = isAccepted(
        current = current,
        offered = offered,
        sequence = sequence,
        isOverlapRequired = isOverlapRequired,
    )
    val next = Anchored(trustDomain = trustDomain, anchors = offered, sequence = sequence, peers = current.peers)
    return next.takeIf { isTaken } ?: current
}

internal fun anchoredAfter(current: Anchored, fresh: Fresh): Anchored {
    val enrolled = fresh.enrolled
    val isReset = fresh.isRecovered && isBounded(enrolled.anchors)
    return anchoredAfter(
        current = current.takeUnless { isReset } ?: current.at(enrolled.sequence),
        trustDomain = current.trustDomain,
        offered = enrolled.anchors,
        sequence = enrolled.sequence,
        isOverlapRequired = false,
    )
}
