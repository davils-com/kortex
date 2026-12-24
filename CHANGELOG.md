# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## Unreleased

### Added

- **Four modules.** `kortex-core`, `kortex-network`, `kortex-control-plane` and `kortex-agent`, with `kortex-testing`
  and `kortex-bom`. A service on the mesh carries neither kvant nor gRPC; only `kortex-control-plane` does. Postgres,
  Redis and scheduled jobs have no addon yet; an application builds their clients in an addon of its own.
- **The platform.** Kotlin 2.5 at language and API version 2.5 on JDK 25, so an application needs Kotlin 2.5 or newer;
  Kaddon 1.1.0, Kore 3.4.1, konfetti 2.1.1, kollect 3.0.0, kontinuity 3.0.0, Konnect 2.1.0, Knot 4.0.0, katalog 2.0.1,
  konfig 2.1.0, kheck 3.0.0, kontext 2.0.0, krypt 2.0.0, kapi 2.0.2, kvant 2.0.0, Ktor 3.6.3 and Netty 4.2.22.
- **`kortex-network`, TLS of krypt in Netty.** A listener terminates TLS 1.3 with a `TlsContext` of krypt in front of
  the HTTP/2 and HTTP/1.1 pipeline of Ktor on Netty, negotiates h2 or http/1.1 by ALPN, refuses plain text, runs the
  delegated work of the handshake on the dispatcher of the caller, and hands the verified session of every call to the
  peer checks of kapi; a rotated identity reaches every new connection without a restart. A request to upgrade to h2c
  inside TLS is answered in HTTP/1.1, so that no proxy in front can be used to smuggle requests past it.
- **The system API.** `kortex-network/src/main/openapi/openapi.yaml`, an OpenAPI 3.2 document of the probes of
  liveness, readiness and startup, the identity and the meters of a service, generated into
  `com.davils.kortex.network.api.system` by kapi.
- **`kortex-core`, a service made of addons.** `kortex { identity { }; telemetry { }; shutdown { }; failure { };
  kaddon { install(Addon) { } } }` describes a service on the host of Kaddon: addons made with `createAddon`, their
  validated configurations, `requires` and `optional` dependencies, extensions at declared points, and one coordinated
  shutdown and failure handler of Knot that can be tuned but not switched off. Every problem is reported at once; a
  failed start stops every started addon again. `Service.run` starts the service and returns once it stopped.
- **`Process`.** The addon ties a service to its process: the signals of the JVM run the shutdown and an exception no
  thread handled reaches the failure handler.
- **Trace context and deadlines.** `TraceContext` reads and writes `traceparent` and `tracestate` of the Trace Context
  of the W3C within its limits and carries the trace in the coroutine context; `CallDeadline` carries the time a call
  has left in `kortex-deadline`, cut to an hour.
- **`kortex-testing`.** `withTestService { }` starts a service for one test on `Dispatchers.IO` and stops it
  afterwards.
- **`kortex-network`, the listeners.** The addon `Server` binds a public listener on Netty, with TLS 1.3 of krypt and
  h2 or http/1.1 by ALPN or, by explicit opt-in, plain text, and an IPC listener of Konnect, once every addon started.
  Each listener serves the routes contributed under `Routes` for its `Exposure` with kapi, `TlsPeers` and `IpcPeers`
  installed. When the shutdown drains, new calls are refused with 503 and `Retry-After` and the calls that arrived
  finish within the drain timeout.
- **The standard addons.** `Health` serves liveness, readiness and startup from the indicators contributed under
  `HealthIndicators` through kollect, with readiness failing until the start completed and once the shutdown began;
  `Info` serves the identity; `Metrics` serves the meters in the format of Prometheus on IPC and the mesh; `server {
  }` installs them together.
- **`Logging`.** The addon and `EventBus.logServiceEvents` in `com.davils.kortex.core.logging` log the events of the
  service through the logging API of Kore; `kheck { console() }` opens kheck for it. `EventLogs` lets an addon
  contribute an `EventLog` of its topic.
- **`kortex-network`, the mesh listener.** `server { mesh { } }` binds a listener on Netty that requires TLS 1.3 with
  the certificate of every peer and an authorizer, such as by SPIFFE ids, and serves the routes of `Exposure.Mesh`.
- **`kortex-network`, trace and deadline of a caller.** Every listener puts the `traceparent` and `tracestate` a
  caller sent into the coroutine context of the call; the mesh, IPC and bootstrap listeners also honour its
  `kortex-deadline`: a call still running when the deadline passes is cancelled and answered with 504, and a call
  whose deadline already passed does no work. A header that breaks its format is ignored.
- **`kortex-network`.** The addon `Clients` and its instance `ServiceClients` call the other services: `http(service)`
  and `api(service)` send each call to one instance, over IPC on the same host when preferred and otherwise on the
  mesh with a client `TlsContext` of krypt, balanced by the power of two choices or round robin with outlier ejection,
  with the default retries and circuit breaker of kapi and the trace and deadline of the caller. Endpoints are static
  targets or come from a `Discovery`; the clients close when the addon stops.
- **An endpoint that never answers.** A host that is gone refuses no connection. `timeouts { connect; answer }` of the
  clients and of the section `clients`, one and ten seconds by default, bound an attempt; a silent endpoint counts as
  failed and one that fails again after its ejection is left out at once. The agent gives a heartbeat a third of its
  interval per attempt, repeats a missed one soon, and opens a watch again that sent no bookmark for thirty seconds.
- **`kortex-network`, the caller of a call.** The mesh and IPC listeners run every call as a principal of Kore: a mesh
  peer by the SPIFFE id of its certificate, an IPC peer as `ipc:<user>`.
- **`kortex-control-plane`.** The addon `Etcd` opens the `EtcdClient` of kvant over mutual TLS with the telemetry of
  the service: it refuses a context that trusts the JDK, verifies no peer or offers no h2, refuses plaintext,
  authenticates by certificate or a `SecretText` password, reads its probe key on start so that a user etcd does not
  know fails the start, contributes its health to readiness and releases the client in the shutdown. etcd keeps the
  state of a mesh; the control plane and the authority require it.
- **`kortex-network`, the bootstrap listener.** `bootstrap { }` serves the APIs that declare `Exposure.Bootstrap` over
  TLS 1.3 without client certificates; a context that asks for them, of the client role or trusting the JDK is
  refused.
- **`kortex-control-plane`.** The addon `Authority` issues X.509-SVIDs with a `CertificateAuthority` of krypt whose
  signer stays with the application, keeps certificates, revocations and join tokens in etcd and publishes the
  revocation lists from the instance that holds a mutex of etcd, each fenced by its revision. `authority.yaml`, an
  OpenAPI 3.2 document generated by kapi, enrolls on the bootstrap listener for a single-use join token, renews on the
  mesh for the SPIFFE id of the caller and serves the bundle and the latest revocation list. `enroll { }` and `renew`
  are the side of the services; an enrollment names several hosts and passes over an instance of the authority that
  cannot be reached. An admin draws a join token with `createJoinToken` on the mesh. `ownCredentials` issues the
  certificate of the service that carries the authority, which has nobody to enroll with and is renewed in place, with
  events, meters and a health indicator.
- **`kortex-control-plane`.** The addon `ControlPlane` keeps the registry of a mesh in etcd: instances under leases of
  etcd with heartbeats, endpoint slices of the ready instances written by an endpoint controller under a mutex of etcd
  and fenced by its revision, roles, role bindings and access policies. Lists are read page by page at one revision; a
  write whose outcome etcd left unknown is answered with `indeterminate` and never repeated. `control-plane.yaml`, an
  OpenAPI 3.2 document generated by kapi, lists, gets, writes with optimistic concurrency on the resource version,
  deletes and watches every kind over server-sent events, on the mesh only, authorized for the SPIFFE id of the caller
  and denying by default. `Registry` lets the service of the control plane write the first roles itself and tells with
  `isLeading` whether its instance runs the endpoint controller.
- **Fleets.** The control plane keeps `fleets`: how many instances of a service are wanted and how many it needs at
  least. The leader counts the registered, ready, draining and stale ones and writes the condition into the status:
  `met`, `degraded`, `unavailable` or `surplus`. Every change is a `ControlPlaneEvent.FleetTransitioned`, and
  `kortex.controlplane.fleet.instances` and `kortex.controlplane.fleet.condition` show it to an autoscaler. The
  control plane starts and stops no process; that is the task of the platform.
- **Drains.** `drainInstance`, for admins and roles with the verb `drain`, orders an instance to stop. The order
  travels with the answer to its next heartbeat; the agent marks the instance as terminating, reports
  `AgentEvent.DrainOrdered` and ends the service in an orderly way. An order that would leave a fleet fewer ready
  instances than it needs is refused with a conflict, even against a second order at the same time.
- **No call lost on a shutdown.** An instance keeps serving for `AgentBuilder.settle`, two seconds by default and at
  most a minute, after it left the endpoints and before its listeners drain. A caller that has not read the change yet
  still reaches it instead of a refusal or a closed connection. The grace period of the shutdown must grant that time.
- **Coordination.** `Coordination` and `Coordinations` in `kortex-core`: leases with fences, claims taken at most once
  and fenced records, scoped to the service of the caller, served by the control plane on etcd through the
  `coordination` API of `control-plane.yaml` and contributed by the agent and, for its own service, by the control
  plane.
- **`kortex-agent`.** The addon `Agent` runs in every service of a mesh: it registers the instance with the control
  plane, sends heartbeats, registers again when the instance was lost, reports its readiness from its watches and
  `Health`, and deregisters it while the service announces its shutdown. `MeshCredentials` hold the TLS contexts of
  the mesh listener and the clients for an enrollment and are renewed through the authority at half of their remaining
  life without a restart. `MeshDiscovery` is filled from a list and watch of the endpoint slices and prefers IPC on
  the same host. The access policies are enforced on the mesh listener: a caller of another service needs a policy
  that names it.
- **`MeshAuthorizers` in `kortex-network`.** An addon may contribute a `MeshAuthorizer`; the mesh listener then
  answers every call with 403 that not every authorizer allows, and an authorizer that fails denies.
- **Hardening of the mesh.** A failover test runs services with their agents on a control plane of three instances and
  etcd of three members under mutual TLS and roles through the loss of the leading instance and a paused member of
  etcd. The authority records the certificates issued before it ran in the background, until etcd takes writes. A
  heartbeat for an instance whose lease ran out is answered with 404 to its service, so that its agent registers
  again.
- **`kortex-benchmark`.** Throughput benchmarks with JMH of the registry of the control plane on the etcd in memory
  and of calls between two services over mutual TLS and over IPC.
- **`kortex-fixture`, etcd.** etcd in memory through kvant-testing, `BrokenEtcd` for failures and conflicts, and etcd
  of three members under mutual TLS and roles in Testcontainers, pinned by digest.
- **`kortex-core`, configuration.** A `Section` in `com.davils.kortex.core.configuration` turns a model of konfig,
  read and validated by konfig, into the configuration of its addon without I/O of its own: `install(addon,
  configured) { }` applies it before the code of the caller, which overrides it. `Materials` loads identities, anchors
  and certificates through the `MaterialSource` of the application, `TlsMaterial` describes the key material of a TLS
  context without the trust store of the JDK, `DurationText` reads durations such as `5s`, and every problem of a
  section is reported at once under its JSON pointer.
- **Sections of every addon.** `LoggingSection` (`logging`), `ServerSection` (`server`), `ClientsSection` (`clients`),
  `EnrollmentSection` (`enrollment`), `EtcdSection` (`etcd`), `ControlPlaneSection` (`control-plane`),
  `AuthoritySection` (`authority`), `AgentSection` (`agent`) and `FlagsSection` (`flags`); a section that turns TLS
  off says so for the guardrails of production. A target or an enrollment lists its `hosts`, each with a port of its
  own if it needs one, and a mesh or bootstrap listener without key material takes the context the code hands to the
  server.
- **`kortex-core`, dependency injection.** The addon `Kontext` in `com.davils.kortex.core.kontext` holds a container
  of kontext on the dispatcher and with the telemetry of the service, binds the instances of addons with
  `bind(addon)`, picks the live or mock variants of its modules by `profile`, contributes its health to readiness and
  closes the container when it stops.
- **`launch`, the entry point of a process.** `launch(arguments) { sections(...); kortex { settings -> } }` in
  `com.davils.kortex.core.launch` reads every section from `application.yaml` of the directories of `--config`, the
  files of the profiles of `--profile`, the environment (`KORTEX_<SECTION>_…`) and `--set` before anything is built,
  resolves secrets from `${env:…}`, `${file:…}` below `--secrets` and resolvers of the application, loads key material
  there, refuses a secret file or private key others may read, and in the profile `production` refuses the profile
  `mock`, plaintext sections and plaintext secrets. `--check`, `--print-config` with masked secrets and a SHA-256
  fingerprint, `--explain`, `--schema`, `--version` and `--help` end without starting. The configuration directories
  are mounted read-only through katalog and no link is followed out of them. The block of `kortex { }` may suspend, so
  that a service can enroll before its addons are described.
- **Telemetry of the listeners.** Every listener records `kapi.server.requests` and `kapi.server.request.duration` in
  the meters of the service.
- **Criticality and early rejection.** `CallCriticality` carries the `Criticality` of Kore, how important a call is,
  in `kortex-criticality`; a client sends it and the deadline along, caps the timeout of a call at its deadline and
  sends no call whose deadline passed. A listener that honours deadlines answers a call with less than
  `minimumDeadline` (5 ms) left with 504 before any work, and every refusal before work names its reason in
  `kortex-rejection` (`deadline`, `overload`, `drain`); `Rejection` reads it.
- **Admission of the listeners.** Every listener admits calls before their body is read through the admission hook of
  kapi: an adaptive limit of kontinuity (Gradient2 by default; AIMD, Vegas or fixed) per listener, shares by
  criticality so that `sheddable` calls are refused first, permits held back for `critical-plus` calls such as the
  probes and heartbeats, permits of their own for streams, and a refusal with 504 of a call whose deadline is shorter
  than its operation usually takes. A refusal answers 503 with `kortex-rejection: overload` and a `Retry-After` of one
  to three seconds. `admission { }` on the public, mesh and IPC listeners and in the section `server` sets the mode
  (`Enforce`, `Observe`, `Off`), the algorithm and the bounds. A caller on the mesh or over IPC may lower the
  criticality of a call and raise it up to `critical`; the level reaches the calls a handler makes. `ServerEvent`
  reports when shedding starts and stops, `kortex.server.admission.rejected` counts refusals and the readiness
  indicator `server_admission` degrades after thirty seconds of refused `critical` calls. Every operation of
  `openapi.yaml`, `control-plane.yaml` and `authority.yaml` declares its `x-kapi-criticality`.
- **Retry budgets and adaptive throttling of the clients.** The API clients of one service share one retry budget of
  kontinuity (a tenth of the calls, at least one retry a second, over ten seconds) and one adaptive throttle in the
  manner of Google SRE, which replaces the circuit breaker and counts 429, 503 and every `kortex-rejection` as a
  refusal. No retry outlives the deadline of a call, and a call refused for its deadline is never retried; a call
  refused for overload or drain reached no handler and is retried even when it is not idempotent (`unserved` of kapi
  1.4.0). `resilience { }` of the clients and of each target, and in the section `clients`, sets the attempts, the
  budget and the throttle. An instance that answers `kortex-rejection: overload` is left out for the `Retry-After` it
  asked for, at least a second and at most a minute, without counting as a failure of its ejection. A retry goes to an
  instance the call did not try yet, over the mesh when the instance on the same host was tried, and returns to a tried
  one only when no other may take it.
- **Watch cache of the control plane.** Every kind of the registry is mirrored into a cache of the control plane
  through an isolated mirror of kvant: lists are answered from the cache once it saw the revision etcd answers for the
  kind (waiting at most three seconds, else read from etcd), watches resume from a bounded history and are fanned out
  through bounded buffers that evict a watcher which falls behind instead of holding up the others, a watch that sees
  no change for ten seconds gets a `bookmark` event with the revision the cache has seen, a cache that lost its
  history syncs again and sends the difference to its watchers, and the authorization of every call reads the roles
  and bindings from the cache without a read of etcd. The readiness indicator `control_plane_cache` is down until
  every cache synced. The informers of the agent resume a broken watch after the last change they saw and list again
  only when the control plane cancels the watch. The endpoint controller reads the instances and slices from the
  caches too, the slices only once the cache saw the revision etcd answers.
- **Verification under load.** `OverloadIntegrationTest` of `kortex-network` drives a listener with a fixed limit at
  three and five times the load it serves: it keeps at least nine tenths of the calls it serves alone, refuses the
  rest at once with `kortex-rejection: overload`, serves critical calls at least as well as sheddable ones and answers
  its probes throughout. `kortex-benchmark` measures the evaluation of a flag (`FlagEvaluationBenchmark`), the
  admission of a listener (`AdmissionBenchmark`), a check of the rights of a caller (`AuthorizerBenchmark`) and the
  pick of an endpoint (`BalancerBenchmark`), through `@DavilsInternal` seams of the modules: `EndpointPicker`,
  `AccessIndex` and `listenerAdmissionOf`. The balancer keeps the tiers of a list of endpoints until it changes and
  picks by weight without building lists.
- **Verification of static stability.** `StaticStabilityIntegrationTest` of `kortex-agent` stops the control plane and
  the authority of a mesh for longer than three times the time to live of an instance and sees no failed call; takes
  the leader from etcd and sees the certificates renewed through the journal of the authority while calls go on;
  starts the control plane again on the same etcd, after which the endpoints stay and no call fails; lets the
  certificates expire while the authority is down and sees the services enroll again through their `recovery`; and
  rotates the authority to a new root along the runbook (both anchors, then the new signer, then the new anchor alone)
  without a failed call.
- **Acceptance of rollouts and staged configs.** In fifty seeded runs of a traffic model, a canary that answers two in
  a hundred calls more with a server error at one percent of the calls is rolled back within two intervals, and a
  canary as healthy as the stable version is promoted without a single false rollback. A staged config that every
  instance refuses reaches the canary alone before it falls back, and a section keeps its last good value once its
  source, such as the control plane, breaks. Thirty-two staged configs that every instance refuses at once, with a
  full set of sixty-four refusals on every heartbeat, all fall back without reaching more than their canary, and a
  rollout whose judge fails over to another leader keeps its step and its failures, restarts its window and still
  falls back at its limit.
- **Chaos of etcd.** `ChaosIntegrationTest` of `kortex-agent` breaks every watch and keepalive stream of etcd, splits
  its watch responses and replays a revision too early, compacts the history the watches resume from, delays every
  watch message, takes the leader away, fails the connections, refuses every write as out of space and lets reads hang
  until their deadline, each under live calls: no call fails, and within fifteen seconds after the fault ends a new
  instance is seen and seen to leave again, exactly once. The matrix found that an election of etcd kept the control
  plane and the authority away from etcd for a minute after it ended, because kvant counted every refusal without a
  leader against the circuit breaker of its member; Kortex now builds on kvant 1.2.1, which no longer counts those
  refusals and keeps a breaker open for five seconds instead of a minute.
- **Pages and limits of the control plane.** Every list takes `limit` (1 to 10 000) and `continue`: the first page
  holds a snapshot of the list for a minute (at most 16 per kind), the next pages read it at the same revision, and a
  token the control plane no longer holds answers 410 with `expired`, so that the caller lists again. An instance of
  a service, told by its certificate, holds at most 16 watches on one instance of the control plane and its whole
  service at most 512, so that a service grows without losing watches; the next one answers 429 with `exhausted` and
  `Retry-After: 5`. A watch whose caller left before it began frees its place after thirty seconds. The authorizer answers from an index of the rights of every subject, rebuilt only when the roles or bindings
  change, and the endpoint controller groups the instances and slices by service once per pass.
- **Handshakes under load.** A listener with TLS runs at most 256 handshakes at once and closes every further
  connection before its handshake starts, so that a storm of reconnects cannot exhaust it.
- **Meters of the watch cache.** `kortex.controlplane.cache.items`, `.revision` and `.resyncs` and
  `kortex.controlplane.watch.subscribers` and `.evictions`, each by kind.
- **Registration that survives the control plane.** The agent spreads its heartbeats by a fifth of their interval,
  publishes `AgentEvent.RegistrationLost` when the control plane has not confirmed the instance for three heartbeats
  and `RegistrationRestored` when it does again, and contributes the readiness indicator `mesh_control_plane`,
  degraded meanwhile and never down.
- **Access to single operations.** `OperationGuard`, contributed under `OperationGuards`, decides on the mesh listener
  whether a caller may call one operation, before the body of the call is read; a refusal or a failure of a guard
  answers 403, whatever the mode of the admission. The agent guards with the access policies of the control plane: a
  policy that names operations lets its sources call exactly those.
- **Calls stay in their zone.** `Endpoint.Mesh` carries the zone of its instance and `Discovery.zone` the zone of the
  caller; the agent fills both. A call prefers the instances of its own zone while that zone has at least two and
  enough of them are healthy, spilling over to other zones in proportion to the failed ones (with an overprovisioning
  of 1.4), and once fewer than half of all instances are healthy it uses every one, ejected ones too.
- **Calls stay in their cell and region.** `Endpoint.Mesh` carries the cell and region of the slice of its instance
  and a weight from 1 to 128, and `Discovery.cell` and `region` the place the control plane stamped on the caller. The
  calls fall into tiers of the own zone, the own cell, the own region and other regions, each taking the share its
  healthy instances carry, stretched by the overprovisioning, before the next tier; other regions take calls only with
  `isCrossRegion`. `clients { locality { mode; overprovisioning; panicThreshold; minZoneEndpoints; isCrossRegion } }`
  and the section `clients/locality` set it. Round robin and the power of two choices pick by weight.
- **Certificates through outages.** `AgentBuilder.recovery` lets a service enroll again once its certificate expired
  or the authority refused to renew it for good, such as with a fresh join token of the application. The authority
  keeps up to 10 000 issued certificates in a journal while etcd does not take writes, so that renewals go on, and
  writes them once it does; a full journal refuses further issuance with 503.
- **Rollouts.** The control plane keeps `rollouts`: a version of a service that takes a share of its calls by steps in
  basis points, each held for its pause, while its share of server errors rises by no more than the analysis allows
  (by default 0.5 % over 60 s and at least 100 calls); after two failed intervals the rollout falls back to the old
  version, after the last step it is promoted. The status is written by the control plane only. The agent sends the
  calls and server errors of its server with every heartbeat, kept under the lease of the instance only while a
  rollout of its service progresses; the leader judges them per version and writes the share into the `split` of the
  endpoint slices, which `MeshDiscovery` follows for every call.
- **Judgement of rollouts.** An interval fails when the canary burns its error budget more than 14.4 times as fast as
  `objective` allows, when its share of errors is higher by more than `maxErrorIncrease` and a one-sided
  two-proportion z-test is sure of it at `confidence`, or when it is slower at `latencyPercentile` by more than
  `maxLatencyIncrease`; too few calls for `inconclusiveLimit` intervals in a row fall back as well. The status keeps
  the latest 32 analyses. The agent sends the buckets of the times its listeners of the mesh and IPC took, fixed to 14
  bounds with the attribute `exposure`, and leaves out the calls its admission refused for overload, which
  `kortex.server.admission.refused` counts while it enforces. `pause`, `resume`, `abort` and `promote` act on a
  rollout, each with a verb of its own; a rollout that has not ended cannot be deleted. A step may name `zones`, so
  that only callers in those zones send its share to the canary.
- **Configuration that changes while a service runs.** The control plane keeps `configs`: a JSON merge patch of one
  section for every instance of a service, which every service may read. `tunable` of the core resolves a section from
  the configuration the service started with and the latest patch of its `TuningSource`s through konfig, refuses a
  patch whose result the section does not allow or that reaches a secret and keeps the last good value; the agent
  contributes the configs of its service under `TuningSources`, and `Clients` follow the section `clients` for the
  ejection of failed instances.
- **Staged configuration.** A config with `staged` reaches one canary instance first and then the shares of its steps,
  each held for its interval and passed only when every instance it covers applied the patch; a refusal by any
  instance falls back to the patch the service had before. The control plane writes the `status` (phase, generation,
  step, share, canary, stable patch) alone. `TuningSource.acknowledge` tells a source whether a section applied a
  patch; the agent sends what its sections acknowledged with its heartbeats, kept only while a config of its service
  is staged.
- **Feature flags.** `Flags` in `kortex-core` evaluates `Flag`s (bool, int, text or up to eight variants) without
  suspending or locking against the `FlagDefinition`s of its `FlagSource`s: the first `FlagRule` whose versions,
  cells, regions and zones name the evaluation and whose share in basis points draws its instance or subject chooses
  the value, then the fallback, then the default; a value the flag cannot read counts in `kortex.flags.errors`. The
  control plane keeps `flags`, readable by every service, and the agent contributes those of its service.
- **The certificate of a service.** The agent renews at half of the lifetime, give or take a tenth, tries again after
  pauses that grow to five minutes and an eighth of the remaining life, publishes `AgentEvent`s, counts renewals in
  `kortex.agent.certificate.renewals`, shows the remaining life in `kortex.agent.certificate.remaining` and reports
  `mesh_certificate`, degraded in the last quarter and down once expired. SVIDs live twelve hours by default.
- **Rotation of the anchors of a mesh.** The authority numbers its anchors with `bundleSequence` and hands them out
  with every certificate and on `/authority/bundle`; the agent reads them every `bundleRefresh` (five minutes) through
  `trustBundle` and takes them, and those of a renewal, into both TLS contexts and the bundle of its authorizer when
  their version is at least the highest it saw and, without a new certificate, they keep an anchor in use.
- **Cells, zones and endpoint slices.** The control plane governs a `cell` of a `region` with optional `zones`,
  refuses an instance of another zone and stamps the locality on every instance. A service has up to 64 slices of up
  to 256 endpoints, packed so that an endpoint stays in its slice; every endpoint names its version, zone, weight and
  conditions, and every slice its service and origin. Instances that stop are written `terminating` and leave the
  slices at once.
- **Dampening of the endpoint controller.** An instance whose lease expired stays in its slice as stale for two
  minutes and only half of the stale endpoints leave at once; when more than half of the ready instances vanish at
  once, nothing is removed for five minutes. The agent uses stale endpoints only when no other is left, so a lost
  control plane or etcd no longer empties the endpoints of a mesh.
- **Federation of cells.** A cell is one control plane with its own etcd, authority and trust domain; an offline root
  signs one intermediate per cell with a path length of zero and name constraints of exactly its trust domain.
  `AuthorityBuilder.federationRoot` refuses any other certificate and an authority whose certificate does not validate
  against the root. The control plane keeps `trustbundles` and `peerings`: with `federationRoots` and `crypto` it
  takes the bundle of another cell only when it chains to a root, is constrained to its trust domain and its sequence
  grows. Its leader fetches the bundle of every peer from its authority and the slices of its `imports` from its
  control plane through `Clients`, writes them fenced under their own names, marks them stale after half of
  `importTtlSeconds` without an answer and removes them after it; a failing peer never stops the leader. A peer's
  control plane lists only the slices of this cell of the services its peering `exports`, and nothing without one.
  Once a peering is deleted, the leader removes the slices it imported from that cell and its trust bundle, so that
  de-peering a cell ends its trust; it does so only after the cache of the peerings synced. The agent trusts the
  anchors of every federated trust domain, maps them to their cells, and lets an instance of another cell call only
  when an access policy names that cell in `cells`.
- **Federation in depth.** A policy may name `regions` as well as `cells`: every peered cell whose trust bundle
  carries one of them may call, a cell that joins the region later as soon as its bundle arrives. The leader stamps
  the cell and region of the peering on every bundle it takes, imports at most 100 000 endpoints from all peers
  together, contains the exchange of bundles and the import of slices of a peer apart, and reports a readiness
  indicator `federation` that is degraded while it leads and a peer does not answer, never down. The section
  `control-plane` reads `federationRoots` as certificates of the materials.
- **Restarts without a relist herd.** A watch cache that starts fills its history from the last 50 000 revisions of
  etcd before it serves, and keeps it only when etcd still holds its start, so that a watcher that resumes on a
  replica that just restarted gets the changes it missed instead of a cancel; 200 watchers that resume on a fresh
  cache are served without a single relist.
- **Reads at a revision.** Every list and get of the control plane takes `minResourceVersion` and is answered from the
  watch cache once it reached that revision, without a read of etcd; a list that the cache cannot answer reads etcd
  behind a bulkhead of four per replica and answers 503 beyond it. A heartbeat takes the instance and its lease from
  the cache, so that it costs one keepalive of etcd and nothing else.
- **A controller of dirty services.** A change of an instance makes the endpoint controller plan the slices of its
  service only; a full pass still runs every beat and after a change it cannot place. Planning one service of a cell
  of 10 000 instances takes 28 microseconds at the median (`EndpointControllerBenchmark`), and one change reaches 10
  000 watchers of a cache in 34 milliseconds at the median and 53 at the 99th percentile (`WatchCacheBenchmark`).
- **Events of the control plane.** `ControlPlaneEvent` on `kortex.controlplane` tells when a cache synced or synced
  again, a watcher was evicted, the endpoint controller entered or left a panic, a rollout or a staged config moved to
  another phase and a peered cell connected or went silent; `Logging` writes them. The meter
  `kortex.controlplane.rollout.weight` shows the share of every progressing rollout.
- **Rollouts by callers.** A rollout with `splitBy: callers` sends every call of a caller instance to the canary when
  the bucket drawn from the name of the rollout and of the instance lies below the weight, so that a caller keeps its
  version for the whole rollout. While a rollout progresses, only about 32 instances of each version report their
  signals; a staged config still hears every instance.
- **Settings that change while a service runs.** The section `logging` sets the lowest level `Logging` writes and
  follows the control plane. `FlagsSection` reads the cell, region and zone of the flags from the configuration.
- **Routing by target.** A target of `Clients` may carry a `locality` of its own, and the meter `kortex.client.picks`
  counts the picks of every service by the tier they took, in a panic or without routing.
- **Verification at scale.** `ClusterIntegrationTest` keeps every call of a mesh on three control planes while etcd
  lost its quorum to a killed and a paused member and while every control plane is down, and recovers with the quorum.
  The two-cell test keeps the imports of a silent peer until their time to live passed and drops those of a deleted
  peering at once. `SoakIntegrationTest` registers 4 000 instances of 20 services on etcd of three members and hands a
  new one to 320 watches within two seconds and a heap of less than 2 GiB. Property tests cover the continue tokens,
  merge patches of configs, trust bundles and the signals of instances, and found that the judge could overflow on
  signals near the largest count; the totals now saturate.
- **Frozen interfaces.** `openapi.yaml`, `authority.yaml` and `control-plane.yaml` are the compatibility baselines of
  `kapiCompatibility` from 1.0.0 on.
- **`kortex-example`.** A mesh to run and to copy from, never published: three control planes on etcd of three
  members, three agents that assess payments and three that book them once per idempotency key, an operator, a
  `compose.yaml` whose containers run without root on a read-only file system, and end-to-end tests that kill and
  drain its processes.
