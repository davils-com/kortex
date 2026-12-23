#
# Copyright 2026 Davils
#
# Licensed under the Apache License, Version 2.0 (the "License");
# you may not use this file except in compliance with the License.
# You may obtain a copy of the License at
#
#     http://www.apache.org/licenses/LICENSE-2.0
#
# Unless required by applicable law or agreed to in writing, software
# distributed under the License is distributed on an "AS IS" BASIS,
# WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
# See the License for the specific language governing permissions and
# limitations under the License.
#
FROM eclipse-temurin:25-jre@sha256:daac5882d913911e9e6a8636545b89fa774963a97a2f18f57825d288246ff15a

RUN groupadd --gid 10001 kortex \
    && useradd --uid 10001 --gid 10001 --no-create-home --shell /usr/sbin/nologin kortex \
    && install -d -o 10001 -g 10001 -m 0700 /var/lib/kortex/material /var/lib/kortex/data

COPY build/install/kortex-example /opt/kortex

USER 10001:10001
HEALTHCHECK --interval=10s --timeout=3s --start-period=60s --start-interval=1s \
    CMD ["/bin/bash", "-c", "exec 3<>/dev/tcp/127.0.0.1/9443"]
ENTRYPOINT ["/opt/kortex/bin/kortex-example"]
