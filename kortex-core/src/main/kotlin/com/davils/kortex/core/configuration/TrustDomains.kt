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

import com.davils.kore.core.outcome.Outcome
import com.davils.krypt.spiffe.TrustDomain

/**
 * Tells whether [name] is a SPIFFE trust domain, such as `prod.example`, so that a model can refuse a trust domain
 * of a configuration before [Preparing.meshContext] leaves it out.
 *
 * @param name the name, which may come from a configuration text.
 * @return `true` if [name] is a trust domain.
 * @since 1.0.0
 */
public fun isTrustDomain(name: String): Boolean = TrustDomain.parse(name) is Outcome.Success
