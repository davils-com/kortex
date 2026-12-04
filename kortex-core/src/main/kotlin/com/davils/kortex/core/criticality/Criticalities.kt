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

package com.davils.kortex.core.criticality

import kotlinx.coroutines.currentCoroutineContext

/**
 * Returns the criticality of the call the calling coroutine works for, as a listener of Kortex or the code of the
 * service put it into its context.
 *
 * @return the criticality, or null when the call names none.
 * @since 1.0.0
 */
public suspend fun currentCriticality(): CallCriticality? = currentCoroutineContext()[CallCriticality]
