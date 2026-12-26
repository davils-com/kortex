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

package com.davils.kortex.core.process

import com.davils.kaddon.core.StartFailure
import com.davils.knot.failure.FailureHandler
import com.davils.knot.shutdown.report.ShutdownReport

/**
 * The tie of a service to its process, as a [ProcessProvider] made it.
 *
 * @since 1.0.0
 */
public interface ServiceProcess {
    /**
     * Hands every failure of the process that no code handled to [failures] from now on, until [release].
     *
     * @param failures the failure handler of the service.
     * @since 1.0.0
     */
    public fun report(failures: FailureHandler)

    /**
     * Learns that [Service.run][com.davils.kortex.core.Service.run] could not start the service, before the shutdown
     * that follows, such as to end the process once [ended] is called. The exit code of that shutdown is 70, or that of
     * a shutdown that failed. A service that `launch` runs does not call it, because `launch` returns the exit code.
     * Nothing happens by default.
     *
     * @param failure why the service did not start.
     * @since 1.0.0
     */
    public fun unstarted(failure: StartFailure): Unit = Unit

    /**
     * Learns that the shutdown of the service ended, before [release], such as to end the process after a fatal
     * failure; it may never return. A fatal failure runs the shutdown only after its crash report was written.
     * [Service.run][com.davils.kortex.core.Service.run] and [Service.stop][com.davils.kortex.core.Service.stop] return
     * only after it, so it must not call them. Nothing happens by default.
     *
     * @param report how the shutdown ended and why it ran.
     * @since 1.0.0
     */
    public suspend fun ended(report: ShutdownReport): Unit = Unit

    /**
     * Gives the process back. The service calls it once its shutdown ended, when its description is refused and
     * when the addon is unloaded; a second call changes nothing. What it throws is logged and never holds up the end of
     * the service.
     *
     * @since 1.0.0
     */
    public fun release()
}
