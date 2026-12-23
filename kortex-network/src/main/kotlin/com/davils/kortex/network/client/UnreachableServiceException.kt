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

package com.davils.kortex.network.client

import java.io.IOException

/**
 * A call found no endpoint of its service that could take it: no instance is ready, or the call needs a protocol, such
 * as server-sent events or a WebSocket, that only the mesh carries and the service has no endpoint on the mesh. A
 * client of kapi reports it as an unreachable destination, and nothing of the call left the process.
 *
 * @param service the name of the service, which the message names.
 * @since 1.0.0
 */
public class UnreachableServiceException(service: String) : IOException("No endpoint of $service can take the call")
