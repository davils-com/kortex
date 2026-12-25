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

import com.davils.kaddon.core.extension.ExtensionPoint
import com.davils.kaddon.core.extension.extensionPoint
import com.davils.knot.failure.sink.FailureSink

/**
 * The extension point through which addons keep the crash reports of a service, next to the sinks the service
 * declares in `failure { }`. It takes any number of sinks.
 *
 * The service declares it, so an addon that extends it is refused in a host that `kortex { }` did not describe. Every
 * sink gets every report from the moment the host is described, also before its addon started and, while the
 * service shuts down, after it stopped, so that the report of the failure that ended the service is kept too. The sinks
 * write at the same time and each may take 5 seconds, so one that fails or hangs never keeps a report from the others;
 * the log of the service names its addon.
 *
 * Only the text of a report follows `failureDetail`: it holds the messages of failures only when the service shows
 * them. The failure of a report, `report.failure.cause`, is the exception itself, whose message and causes may hold
 * secrets or personal data whatever the service chose. A sink that hands a report to another system sends its text and
 * never the cause.
 *
 * @since 1.0.0
 */
public val ServiceFailureSinks: ExtensionPoint<FailureSink> =
    extensionPoint(name = "kortex.service.failure-sinks")
