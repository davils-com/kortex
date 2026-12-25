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

package com.davils.kortex.controlplane.authority.internal

import com.davils.kore.core.validation.ValidationScope
import com.davils.kortex.controlplane.authority.AuthorityBuilder
import com.davils.kortex.controlplane.authority.ViolationCodes
import kotlin.reflect.KProperty0
import kotlin.time.Duration

private const val LIST_MESSAGE: String = "must be longer than the interval and within its range"

internal fun ValidationScope.checkList(validity: KProperty0<Duration>, interval: Duration) {
    val duration = validity.get()
    val isFitting = duration > interval && duration <= AuthorityBuilder.MAX_CRL_VALIDITY
    if (!isFitting) fail(validity, LIST_MESSAGE, ViolationCodes.OUT_OF_RANGE)
}

internal fun ValidationScope.checkAnchors(anchors: KProperty0<Collection<*>>) {
    val isBounded = anchors.get().size <= AuthorityBuilder.MAX_ANCHORS
    if (!isBounded) fail(anchors, "must be at most ${AuthorityBuilder.MAX_ANCHORS}", ViolationCodes.OUT_OF_RANGE)
}
