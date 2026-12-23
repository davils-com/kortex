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

/**
 * Ties a service to what it runs in, such as the process of the JVM or the window of a browser; the extension an
 * addon hands [ServiceProcesses].
 *
 * @since 1.0.0
 */
public interface ProcessProvider {
    /**
     * Ties the service to its process, once. The service calls it as soon as its host is described, and while
     * an addon that brings the tie is loaded, before that addon starts.
     *
     * The description may still be refused afterwards; the service then calls [ServiceProcess.release].
     *
     * @param context what the service offers.
     * @return the tie, which the service releases.
     * @throws com.davils.kore.core.validation.report.ValidationException if the tie is described wrongly; its
     *   violations join the report of the service under the addon.
     * @since 1.0.0
     */
    public fun bind(context: ProcessContext): ServiceProcess
}
