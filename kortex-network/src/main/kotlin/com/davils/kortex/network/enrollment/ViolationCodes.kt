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

package com.davils.kortex.network.enrollment

import com.davils.kore.core.validation.violation.ViolationCode

/**
 * The codes with which the description of an enrollment reports its problems. They are stable: a code never changes
 * its meaning.
 *
 * @since 1.0.0
 */
public object ViolationCodes {
    /**
     * The code of a part an enrollment needs and does not name, such as its token or the authorities it trusts.
     *
     * @since 1.0.0
     */
    public val MISSING: ViolationCode = ViolationCode("kortex.enrollment.missing")
}
