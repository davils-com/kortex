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

package com.davils.kortex.core.trace

import kotlinx.coroutines.currentCoroutineContext

/**
 * Returns the trace the calling coroutine belongs to, as a listener or a client of Kortex put it into its context.
 *
 * @return the trace context, or null when the coroutine belongs to no trace.
 * @since 1.0.0
 */
public suspend fun currentTrace(): TraceContext? = currentCoroutineContext()[TraceContext]
