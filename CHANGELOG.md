# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## 1.0.0 - 2026-12-25

### Added

- **Eleven modules.** `kortex-core`, `kortex-network`, `kortex-control-plane` and `kortex-agent`, the addons
  `kortex-addon-filesystem`, `kortex-addon-config`, `kortex-addon-postgres`, `kortex-addon-redis`, `kortex-addon-job`,
  `kortex-addon-auth-service` and `kortex-addon-auth-guard`, with `kortex-testing` and `kortex-bom`. A service on the
  mesh carries neither kvant nor gRPC; only `kortex-control-plane` does. A database driver comes only with its addon.
- **`kortex-addon-filesystem`.** The addon `FileSystem` opens directories as mounts of katalog: confined, bounded,
  read-only by default, with health, meters and events. The start is refused for a directory that is missing, writable
  by too many accounts, left by a link or shared with `--secrets`.
- **`kortex-addon-config`.** The addon `Config` hands changed files of `launch` to the sections that take changes while
  they run, keeps the last good values when a file is invalid, reports what waits for a restart, and opens typed
  configurations of the application live from a mount.
- **`kortex-addon-postgres`.** The addon `Postgres` on kostgres 2.0.0 with the whole DSL and a section: failover,
  replicas, pools, tenancy and PgBouncer, migrations from a mount, the classpath or the code as the owner of the schema,
  notifications, the outbox with publishers of other addons, Exposed, and passwords and certificates that rotate while
  the service runs. `coordination { }` elects leaders and keeps claims and records in the database, with a fence checked
  in the transaction of every write. `postgres(name)` describes further databases.
- **`kortex-addon-redis`.** The addon `Redis` on kredis 2.0.0 for a server, a cluster or Sentinel, with caches, near
  caches, subscriptions, queues, locks, rate limits, idempotency, scripts, JSON, search, time series and probabilistic
  types. `redis(name)` describes further ones.
- **`kortex-addon-job`.** The addon `Jobs` on kron 2.1.0: cron, interval and single jobs with overlap, misfire, jitter,
  retries and a timeout for every run. An exclusive job runs on one instance, elected through the coordination of the
  agent, of `Postgres` or a lock on a file, and claims each run before it begins. `JobBoard` operates the jobs, and the
  section changes them while the service runs.
- **`kortex-addon-auth-service`.** The addon `Auth` makes a service the place where people sign in: tenants with
  registration forms of their own, passwords, TOTP, passkeys and recovery codes, sessions, mails over SMTP or a
  `MessageSender`, OAuth 2.1 and OpenID Connect with signing keys that rotate while the service runs, and
  `auth-admin.yaml` for users, roles, groups, units, settings and the audit trail. `throttle` sets how many wrong
  attempts are free and how long the pauses after them are, and `AuthSession.suspendTenant` closes a tenant everywhere
  within seconds. Accounts and state live in Postgres, so any number of instances serves the same users.
- **`kortex-addon-auth-guard`.** The addon `AuthGuard` checks tokens in every agent without a call to the auth service,
  follows what ended or changed, and decides with `Permissions` by the roles of the tenant: with inheritance, rules that
  forbid, conditions, units, resources, terms, approvals and emergencies. `AuthGuardSession.api` calls another agent for
  the same user. Where a role wants a stronger or more recent login, the agent answers 401 with
  `insufficient_user_authentication` of RFC 9470 instead of 403.
- **`kortex-network`, users next to peers.** An addon brings the authorizer of a security scheme with
  `CallAuthorizers`. An operation with `security` runs as the user of its credentials, and `currentPeer()` returns the
  peer of the mesh or IPC, whom the access policies keep checking.
- **`kortex-core`, keys that rotate.** `KeyRing` and `KeyRingRotation` read symmetric keys with ids from the directory
  of the secrets and hand over new ones while the service runs.
- **`kortex-addon-postgres`, tables of other addons.** `PostgresSession.migrate` brings the `SchemaPart` of an addon to
  its version as the owner of the schema and grants the role of the service only the rights the part names.
- **The platform.** Kotlin 2.5 at language and API version 2.5 on JDK 25, so an application needs Kotlin 2.5 or newer;
  Kaddon 1.1.0, Kore 3.4.1, konfetti 2.1.1, kollect 3.0.0, kontinuity 3.0.0, Konnect 2.1.0, Knot 4.0.0, katalog 2.0.1,
  konfig 2.1.0, kheck 3.0.0, kontext 2.0.0, krypt 2.0.0, kapi 2.1.0, kvant 2.0.0, Ktor 3.6.3 and Netty 4.2.22.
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
  afterwards. `withTestIssuer(tls) { }` starts an auth service in memory next to it: it signs tokens of users nobody had
  to register, gives and takes their roles, ends their sessions and can fail, so that an agent is tested with the addon
  `AuthGuard` as it runs in production.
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
- **Pages and limits of the control plane.** Every list takes `limit` (1 to 10 000) and `continue`: the first page holds
  a snapshot of the list for a minute (at most 16 per kind), the next pages read it at the same revision, and a token
  the control plane no longer holds answers 410 with `expired`, so that the caller lists again. An instance of a
  service, told by its certificate, holds at most 16 watches on one instance of the control plane and its whole service
  at most 512, so that a service grows without losing watches; the next one answers 429 with `exhausted` and
  `Retry-After: 5`. A watch whose caller left before it began frees its place after thirty seconds. The authorizer
  answers from an index of the rights of every subject, rebuilt only when the roles or bindings change, and the endpoint
  controller groups the instances and slices by service once per pass.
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
  members, three agents that assess payments and three that book them once per idempotency key, two auth services whose
  users pay through a public checkout as long as a role allows it, an operator, a `compose.yaml` whose containers run
  without root on a read-only file system, and end-to-end tests that kill and drain its processes.
- **`kortex-control-plane`, a failing leader is visible.** `ControlPlaneEvent.LeaderWorkFailed` names the work and the
  resource that failed, and `ControlPlaneEvent.LeadershipFailed` the reason why etcd lets an instance neither lead nor
  wait for the leadership; both are published once until it works again. The readiness indicator
  `control_plane_leader` is degraded once a piece of the work of the leader did not succeed, or the instance could not
  take part in the leadership, for three times the `leadership`.
- **`kortex-network` and `kortex-agent`, versions that were rolled back stay out of the traffic.** The new optional
  field `excluded` of the split of an endpoint slice names the versions whose latest rollout was rolled back or aborted
  while the split follows a rollout to another version. The agent sends them no call as long as an instance of another
  version is left. A version is free again once a later rollout to it was promoted or its rollout is deleted.
- **`kortex-control-plane`, `ControlPlaneEvent.TrustBundleRefused`.** It names the cell and, as a `TrustBundleRefusal`,
  the reason why the trust bundle of a peer is not taken: missing roots or clients, an unreachable authority, another
  trust domain, a chain that does not end at a federation root, an unreadable or an outdated bundle. It is reported and
  logged once per change.
- **`kortex-network`, a client for writes that must not be handled twice.** `ServiceClients.apiOnce` returns a client
  that repeats a call only when it provably reached no handler: no connection came about, or the listener refused it
  with `kortex-rejection: overload` or `drain`.
- **`kortex-control-plane`, a service that outgrows its endpoint slices is told.** `ControlPlaneEvent.EndpointsOmitted`
  and the meter `kortex.controlplane.endpoints.omitted` name a service with more ready instances than its slices take.
- **`kortex-network`, `identity` of a peering.** It names the service in the SPIFFE ID of the control plane of the peer
  when `controlPlane` names a target of the clients with another name, so that a cell peers in both directions with two
  cells whose control planes carry the same service name.
- **`kortex-core`, a refused patch of a tunable section is reported.** The section publishes `TuningEvent.PatchRefused`
  with the places it refused and without values, `Logging` writes it to the log, and the meter `kortex.tuning.refusals`
  counts it by section. An addon calls `tunable` on its context, without a scope.
- **`kortex-control-plane`, a config its service refuses is told.** `ControlPlaneEvent.ConfigRefused` names the config,
  the service and the first instance that refused it, once for every version of the config, also for one without a
  staging. Before, only the instance itself knew.
- **`kortex-core`, `explained` and `StartRefusedException`.** An addon of your own that starts within `explained { }`
  reports a failed start in the same way.
- **`kortex-control-plane`, limits in the configuration.** The section `control-plane` takes `maxInstances` and
  `maxWatches`, the section of the authority `maxCertificates`.

### Changed

- **`kortex-control-plane`, a watch that cannot be served is refused before it starts.** Behaviour change: a kind that
  has all the watches it takes answers 429 instead of an immediate cancel, and an instance that lost etcd ends its
  watches without a cancel, so that agents resume elsewhere without a list.
- **`kortex-control-plane`, one resource for one target.** A second config for the same section of a service, a second
  flag resource for the same flag of a service and a second peering with the same cell are refused with 409; before,
  only the first by name had an effect, and two peerings deleted each other's slices. A peering with the own cell is
  refused with 400.

### Fixed

- **A refusal of the server itself keeps its meaning for a client.** The documents of the control plane and the
  authority name `application/problem+json` for the refusals the server sends before it asks the service, such as 503
  while it sheds load, so that a generated client reads them as the answer they are and not as a malformed one. Their
  streams describe the content of an event with `schema`; nothing changes on the wire.
- **`kortex-control-plane`, a service starts while etcd has an alarm.** `Etcd` admits an etcd that answers reads with an
  alarm raised, such as `NOSPACE`, instead of failing the start, and reports the alarm once a minute as
  `EtcdEvent.AlarmRaised`, which is logged with its reason.
- **`kortex-control-plane`, a used up quota of etcd is no mistake of the caller.** A write etcd refuses with `NOSPACE`
  fails as `Unavailable` and no longer as `Invalid`, in the control plane and in the coordination.
- **`kortex-control-plane`, a busy service no longer holds up the endpoints of the others.** The endpoint controller
  plans every service anew once per third of the `leadership`, however much changes meanwhile; before, that full pass
  only ran once no instance in the mesh had changed for as long. A change of a rollout, such as an `abort`, an
  automatic rollback or a promotion, now marks its service at once. Instances and rollouts are watched through the
  cache the controller plans from, so a new instance can no longer be marked before the cache knows it, and a watch
  that ended is opened again. A write that failed, an endpoint whose retention ended and the end of a panic are caught
  up with by the next full pass, that is within a third of the `leadership`. While the rollouts are not known, as right
  after a start, the endpoint slices keep the split they have.
- **`kortex-control-plane`, one rollout no longer holds up the leader.** The latency bounds an instance reports are only
  used when they ascend between zero and a day, both when they are stored and when they are read, so a bound at the end
  of the number range can no longer turn the measured latency infinite and make its rollout impossible to store. The
  requests and errors of such an instance still count. A step counter beyond the last step, as after a rollout got
  fewer steps while it ran, counts as the last step, and writing a running rollout fits its step and its weight to the
  new plan. A resource that cannot be written as JSON is refused as invalid instead of throwing.
- **`kortex-control-plane`, the leader contains its work.** The endpoints, the rollouts, the staged configs, the fleets
  and the federation each run in a loop of their own, and a single service, rollout, config or fleet that fails is
  skipped until the next beat. Before, an exception in one of them ended the term of the leader, and the next leader
  met the same one.
- **`kortex-control-plane`, latencies survive one instance with other bounds.** The latencies of a version are summed
  over the largest group of instances with the same bounds. Before, a single instance with other bounds switched the
  latency comparison of its rollout off. Behaviour change: a rollout now compares latencies in this case.
- **`kortex-control-plane`, a status that cannot be stored is told.** A rollout, a config or a fleet whose status etcd
  can never take, such as one at the size limit of an entry, is a `LeaderWorkFailed`. Signals that cannot be read are
  one as well.
- **`kortex-agent`, a rollout stays in its cell.** The discovery evaluates the split of a rollout and the state of the
  endpoints per cell of origin, so the choice of the cell comes before the choice of the version. A rollout in a peered
  cell now only divides the calls that go to that cell; before, it took calls away from the healthy instances of the
  own cell, up to all of them once the peer had promoted another version.
- **`kortex-agent` and `kortex-network`, lost instances of the own cell stay in use.** An endpoint whose instance
  stopped reporting is marked by the new `Endpoint.isStale`, and the clients only call it when no other endpoint they
  may reach is left. Before, one healthy endpoint in a peered cell of another region was enough to leave a caller
  without any target.
- **`kortex-control-plane`, the endpoints follow the current rollout.** With several rollouts of a service, the
  endpoint slices now follow the running one, and otherwise the one that was written last. Before, they followed
  whichever came first in an unordered map, usually an ended one, so that the steps, an `abort` and the automatic
  rollback of the next rollout did not reach the callers. The choice of the instances whose signals are kept uses the
  same rule.
- **`kortex-control-plane`, a service has at most one running rollout.** Starting a second one is refused with a
  conflict until the first is promoted or aborted, also when two are started at the same moment. Behaviour change:
  the API accepted a second running rollout before.
- **`kortex-example`, another order under a booked key always conflicts.** An entry of the ledger names the order it
  booked. When the record of a payment is missing, it is restored with the order of the ledger, and a call with another
  order under the same key gets 409 instead of a booking that never existed. A `Ledger` of your own returns the booked
  order with its entry.
- **`kortex-example`, a booking outlives the call that asked for it.** The booking and the campaign for its lease run in
  the scope of the addon, so a caller whose deadline ends only stops waiting, and `GET` finds the payment afterwards.
  Every call campaigns under a holder of its own, so two calls to one instance no longer share a tenure and end it for
  each other.
- **`kortex-example`, a ledger that does not answer lets go of the payment.** A call to the ledger ends after 30
  seconds. The payment is unresolved then, its lease is free, and a later call under the same key asks the ledger again.
- **`kortex-example`, no second booking after 30 days.** A permanent record states the intention to book before the
  ledger is asked. It replaces the claim, which the coordination forgets after 30 days at most.
- **`kortex-example`, 503 no longer says that nothing was booked when nobody knows.** The new code `undecided` asks to
  repeat the call under the same key, also for `GET` while an attempt has not ended. `unavailable` remains for a payment
  that could not be assessed. The operator prints the reason and says when a payment may be booked.
- **`kortex-example`, `operator ask` refuses an answer that broke off.** A broken connection or an unreadable piece ends
  with the exit code 1 and names the text as incomplete.
- **`kortex-core`, the contract of `Coordination.campaign` names the holder.** Two campaigns with the same holder share
  one tenure, and the first one that ends releases the lease for both.
- **`kortex-example`, the operator does not call an unresolved payment free.** A 409 of a payment that may have been
  booked tells not to repeat it under another key.
- **`kortex-control-plane`, the indicator `federation` no longer passes without trust.** It is degraded in every replica
  while a peering has no valid trust bundle, also without `federationRoots` or `Clients`, and on the leader while a
  bundle is refused. Before, a typo in the trust domain of a peering only showed when calls had to move to the other
  cell and failed.
- **`kortex-control-plane`, `kortex-agent`, a new cell or region no longer cuts off running services.** An agent learned
  its place only when it registered, so that after a rename every target was in another region for it. The answer to a
  heartbeat now carries the locality under which the endpoint slices list the instance, and the agent follows it. The
  leader rewrites a slice whose origin changed, drops an instance that is gone or no longer ready from the slices of a
  former cell at once and the slices themselves after two minutes, also without a federation.
- **`kortex-agent`, no failed calls while a cell is renamed.** The agent learns the new name before the endpoint slices
  carry it, and for that moment counted every instance of its own cell as one of a foreign region. It counts them as its
  own until the slices of the new cell have arrived.
- **`kortex-core`, `--check` refuses what the start refuses.** The models of the sections `server`, `clients`, `agent`,
  `control-plane`, `authority` and `etcd` now check the limits of their builders, through the same code where a builder
  has them: the drain timeout, the smallest deadline, the time limits of handshakes, the connections over IPC and the
  order of the limits of an admission, the ejection of an endpoint, the host, zone, services and times of an agent,
  operators outside of the trust domain and a revocation list that ends before the next one. `--check` ends with 78 and
  names the section and the field.
- **`kortex-network`, a patch cannot switch the ejection to values the start refuses.** A patch of the section `clients`
  with an ejection that is endless or not positive, or with no failures at all, is refused, and the last valid value
  stays.
- **`kortex-control-plane`, the section `etcd` checks its members, its key material and its timeouts.** Members without
  `https`, a missing identity without a password, unverified host names and timeouts that are not positive and finite
  are refused before the start and name their field. Until now the start failed with 70 and named only the addon.
- **`kortex-network`, a section `server` without a listener warns.** The listeners may come from the code, so the check
  does not refuse the section, but it says that no listener is declared.
- **`kortex-network`, the section `server` checks what the arrival of a request may take.** `maxHandshakes`,
  `headersTimeout` and `bodyTimeout` outside of the bounds of the builder are refused by `--check`.
- **`kortex-agent`, a claim is never answered by its own repetition.** The writes of the `Coordination`, which are
  `claim`, `save`, `remove` and the renewal of a lease, are no longer repeated when the connection breaks before the
  answer. Their outcome is reported as `CoordinationFailure.Indeterminate`, as documented; before, a claim that was
  stored before the connection broke came back as `TAKEN`.
- **`kortex-network`, clients leave a connection that went silent.** When no call over an open connection to an instance
  was answered for the length of `timeouts.answer`, ten seconds by default, the next call opens a new connection.
  Before, the calls stayed on the dead connection until the kernel gave it up, about 15 minutes on Linux. The agent
  and the control plane call through the same clients and recover the same way. Running calls are not interrupted.
- **`kortex-network`, a deadline never extends the timeout of a client.** A request of `ServiceClients.api` ends at the
  deadline of the calling coroutine or after its timeout, whichever comes first, also when the timeout is that of the
  client. Before, a caller with a long `kortex-deadline` could make a service wait up to an hour for an answer.
- **`kortex-network`, ejections last through a rollout.** The clients keep the failures, the ejection and the calls in
  flight of an instance when the calls switch between the old and the new version. Before, every switch forgot them, so
  a dead instance kept its full share of the calls. An instance that is gone is forgotten after ten minutes without a
  call.
- **`kortex-network`, a slow call no longer locks out callers with a deadline.** What an operation usually takes is
  now the median of its last 31 calls instead of a moving average, and the wait for the body of a call is left out of
  it and of the adaptive limit. A listener lets one call per operation through every 500 ms although its deadline is
  shorter than that, so it learns that the operation is fast again even when no other calls arrive.
- **`kortex-core`, the exit code of a failed service.** `Service.run` and `Service.stop` return only after the tie to
  the process learned that the shutdown ended. Before, a service without an HTTP listener mostly ended with 0 after a
  fatal failure, because `main` returned before the process was ended with 70.
- **`kortex-core`, a failed start ends the process.** Behaviour change: with the addon `Process`, `Service.run` no
  longer returns after a start that failed but ends the process with 70 once the shutdown ended. Without `Process` it
  returns the failure as before, and `launch` keeps answering with its own exit code. A `ServiceProcess` learns of it
  through the new `unstarted`.
- **`kortex-control-plane`, a new canary starts at its first step.** A rollout keeps its status only as long as its
  service and its canary stay the same. An ended rollout that is replaced with another canary starts at its first
  weight and is analysed; before, it took over `promoted` and sent all calls to the new version at once. Changing the
  canary or the service of a running rollout is refused with `Conflict`.
- **`kortex-control-plane`, a write is authorized before anything is read for it.** Writing a rollout, a config or a
  trust bundle reads the stored one only for a caller that may write, and fails with `Unavailable` when etcd cannot be
  read, instead of treating the stored one as missing.
- **`kortex-network`, failed calls appear in the log.** `Server` logs an exception of a handler with the operation and
  the type, once per ten seconds for each pair with the number of lines left out, and never with the text of the
  exception. The span of a call answered with a 5xx ends with an error. `Server` and `Clients` contribute the logs of
  the topics `kapi.server` and `kapi.client`, so an application must not contribute its own for them.
- **`kortex-network`, warnings of the engine are no longer dropped.** They become the event
  `ServerEvent.EngineTroubled` and a line with their type.
- **`kortex-network`, a failed instance on the same host no longer holds the calls.** Once every preferred IPC endpoint
  is ejected or pauses because of overload, the first attempt goes to a healthy instance on the mesh, and returns to
  the host after the ejection. `panicThreshold` now counts all allowed endpoints, as documented, not only those on the
  host.
- **`kortex-network` and `kortex-agent`, IPv6 addresses work.** Calls to an instance and `enroll` reach an IPv6 address
  with or without brackets, in its short and in its full form, from the section `clients`, from code and from the
  registration of an agent. Before, every such call failed and `enroll` threw a `ValidationException`.
- **`kortex-agent`, `kortex-network` and `kortex-control-plane`, only types of keys TLS works with.** `keyType` of the
  agent and of an enrollment, `renew` and `ownIdentity` accept P-256, P-384, P-521, Ed25519, Ed448 and RSA with 3072 or
  4096 bits. Every other type, such as ML-DSA, is refused at the start and by `--check` with a message that names the
  allowed ones; before, the service lost every new connection with its first renewal.
- **`kortex-agent`, certificates that are not valid yet.** When the clock of the authority is ahead, the agent holds a
  renewed certificate until it is valid and keeps the one in use meanwhile.
- **`kortex-core`, a leader gives up in time.** A campaign for a lease reports `Following` once two thirds of the time
  to live passed since the start of the last attempt that proved the tenure, even while an attempt to renew it hangs;
  before, the old holder kept leading until the attempt returned, long after another one had taken over. The attempt
  is given up at that moment. After the machine was suspended for longer than that, the holder follows until the lease
  is confirmed again.
- **`kortex-core`, the release of a lease is limited.** The release at the end of a campaign takes at most a third of
  the time to live and at most five seconds, so that it no longer uses up the time of the shutdown.
- **`kortex-control-plane`, the panic protection sees a loss that takes a few seconds.** The leader compares the ready
  instances with the most it saw within the longest time to live of an instance, at least a minute, instead of with the
  pass before. When a network failure takes more than half of them away heartbeat by heartbeat, their endpoints now
  stay for five minutes. A new leader measures from the endpoints it finds, so a change of the leader during the loss
  does not end the protection. Behaviour change: scaling a cell down to less than half within a minute also holds the
  endpoints, as stale ones, for five minutes.
- **`kortex-control-plane`, the last lost endpoint of a service leaves its slice.** It is removed two minutes after the
  loss like every other; before, it stayed there for good.
- **`kortex-core`, the file of a profile wins against every `application.yaml`.** `launch` reads `application.yaml` of
  every `--config` directory first and then the files of the profiles, each profile over all directories, as
  documented. Before, `application.yaml` of a later directory overrode the values a profile set in an earlier one,
  such as those for production. The directories and profiles name at most 16 files together. `--explain` names the
  scope of such a file `profile-<profile>-<directory>`, counted from zero.
- **`kortex-core`, a wrong profile ends with 64.** A profile that is no lower-case kebab name or is named twice, more
  than 16 files and more than 256 `--set` options are refused as a wrong command line; before, they ended the process
  with a stack trace.
- **`kortex-agent`, a refused instance is reported and stops a rollout.** When the control plane answers a registration
  or a heartbeat with a refusal, such as 400 for a zone it does not know, the agent publishes
  `AgentEvent.RegistrationRefused` with the status and the code, at most every five minutes for the same refusal, and
  the addon `Logging` writes it. Behaviour change: an instance that was never confirmed is not ready while the control
  plane refuses it with 400 or 403, told by the new readiness indicator `mesh_registration`. An instance that was
  confirmed once, and every instance while the control plane does not answer, stays ready as before.
- **`kortex-agent`, no silent failures of the registration and the anchors.** `RegistrationLost` also appears for an
  instance that was never confirmed; `DeregistrationFailed` and `AnchorsNotRead` report a deregistration and a read of
  the anchors that failed.
- **`kortex-agent`, time to live of at least two seconds.** The builder and the section refuse an `instanceTtl` below
  two seconds, which the control plane never accepted.
- **`kortex-control-plane`, full storage of etcd.** A write that etcd refuses because its storage is full is answered
  as unavailable, no longer as invalid.
- **`kortex-agent`, anchors that change at the same time.** A renewal, a read of the anchors and a change of the
  federation no longer overwrite each other.
- **`kortex-control-plane`, a restore of etcd is noticed.** A running control plane kept serving the state from before a
  restore and reported itself as ready. Every cache now compares the revision and the cluster of etcd with what it saw,
  every three seconds and whenever it reads etcd again. When etcd went back it reports
  `ControlPlaneEvent.CacheRewound` with both revisions, cancels its watches, forgets what it held and is not ready until
  it read etcd again. A watch from a revision etcd does not have yet is cancelled. The README describes how to restore
  etcd and what it means for fences, revocations, join tokens and agents.
- **`kortex-agent`, a broken watch resumes instead of listing everything again.** The end of a stream and a refusal
  counted as a cancellation, so that every disconnect and every 429 cost five full lists. Only a cancellation by the
  control plane, or an event the agent cannot read, now drops the revision. After a refusal with `Retry-After`, 429 or
  503, the agent waits at least that long, at most five minutes, and its pauses are spread between half and one and a
  half of a heartbeat.
- **`kortex-network`, a silent instance is left out under short deadlines too.** When the deadline or the timeout of a
  call passes before the instance began its answer, the call counts as failed for the instance, provided it had at
  least 250 ms. Before, only the time limit of the clients counted, ten seconds by default, so a hanging instance kept
  its share of all calls with a shorter deadline. A call cancelled for another reason still does not count.
- **`kortex-control-plane`, a staged config stops at a canary that fails.** A stage only moves on when the canary and
  every other instance it covers is ready and applied the patch. When an instance the patch reached is no longer ready
  or vanishes without having said that it stops, the stage holds and the config falls back after the interval of its
  steps, at least twice the time to live of an instance. Before, an instance that failed no longer counted, so a patch
  that takes instances down went through all steps to `promoted`. Behaviour change: a canary that is stopped on purpose
  ends the staging as well.
- **`kortex-control-plane`, a restart moves no staged config on.** The leader waits for its caches, and a new leader
  counts the interval of the current step anew.
- **`kortex-agent`, a staged config leaves its canary.** The agent now reports to the control plane whether a section
  applied or refused a patch; before, the report was dropped, and every staged config stayed at its canary for good.
- **`kortex-control-plane`, an old answer does not count for a new patch.** Every staging of a config gets a generation
  above every earlier one, also after the config was deleted or written without `staged`. The agent does not report on
  the stable patch any more, so a refusal of it no longer takes back its correction.
- **`kortex-core` and `kortex-network`, a patch without effect is refused.** `tunable` refuses a patch with a key the
  section does not have, and the new parameter `isApplicable` lets an addon refuse values it cannot take over while it
  runs. `Clients` takes over `ejectionFailures` and `ejection` within the bounds of its builder and refuses a patch of
  any other field. Before, a typo counted as applied, and `ejectionFailures: -1` was applied by every instance.
- **`kortex-core`, volumes of Kubernetes.** `launch` reads `application.yaml`, `${file:…}` and key material through
  links that stay in their directory, as a ConfigMap and a Secret mount them; before, the start ended with 78. The
  permissions of the file a link leads to decide whether a secret or a private key is refused, and a link that leads
  out of the directory is still refused.
- **`kortex-core`, the reason of a refused file.** The problems of `launch` name a link that leads out of its
  directory, a link without a target and a secret or a private key that others may read.
- **`kortex-agent`, a campaign with an invalid name fails instead of waiting forever.** `Coordination.campaign` checks
  the lease, the holder and the time to live at once, with the same rules as the control plane, and throws an
  `IllegalArgumentException`. When only the control plane refuses the lease for good, the flow fails; a disruption still
  never ends it. `load` and `remove` report an invalid name as `Invalid` and not as a disruption.
- **`kortex-agent`, the heartbeat always fits twice into the registration.** The pause between two heartbeats is up to a
  fifth longer than `heartbeat`. An agent whose longest pause does not fit twice into `instanceTtl` is refused, because
  the registration of a healthy instance would end again and again. A heartbeat close to `instanceTtl` that started
  before has to be shortened.
- **`kortex-core`, the contract of `Coordination` names the pattern of a lease and of a key.** Both start and end with a
  letter or a digit, and only a key may hold an underscore.
- **`kortex-control-plane`, certificates are issued while etcd does not answer.** The authority waits three seconds for
  the record of a certificate and two for the count of `maxCertificates` before it goes on with its journal, so that a
  renewal succeeds within the ten seconds a service waits. Behaviour change: in the section `etcd`, `call` defaults to
  5 seconds instead of 15 and `attempt` to 2 instead of 5; the DSL keeps the defaults of kvant.
- **`kortex-control-plane`, a signer that fails costs no join token.** A signer that throws or does not answer within
  six seconds is answered as `Unavailable`, so that a service asks the next instance. The join token is taken only after
  the certificate was issued, and the certificate is handed out only when the token was taken.
- **`kortex-control-plane`, an authority near its end.** Behaviour change: no certificate outlives the one of the
  authority, so one issued near its end is valid for less instead of being refused as an invalid request; an authority
  that expired answers `Unavailable`. The meter `kortex.authority.issuer.remaining` tells the time that is left, and the
  health indicator `authority_issuer` is degraded once less than `validity` is left and while the signer fails.
- **`kortex-control-plane`, intermediates of `ownIdentity`.** `ownIdentity` takes the authorities between the
  certificate and the anchors as `chain` and hands them out with it.
- **`kortex-control-plane`, an authority without a matching anchor does not start.** Behaviour change: the start fails
  when the certificate of the authority is none of its `anchors` and leads to none through its `intermediates`, and more
  than `AuthorityBuilder.MAX_ANCHORS`, eight, anchors are refused, which the agents never took.
- **`kortex-network`, renewal after a suspension.** `Renewal` waits in steps of at most a minute and compares them with
  the clock, so that a certificate whose moment passed while the machine was suspended is renewed soon after it goes on.
- **`kortex-network`, the pause an overloaded instance asks for lasts.** The client leaves the instance out for the
  whole `Retry-After`. Before, the next ordinary answer of that instance, such as to a call it took earlier, ended the
  pause.
- **`kortex-network`, an instance that drains is left out like an overloaded one.** A refusal with `drain` pauses the
  instance for its `Retry-After`. Before, it counted as a success, and the choice by two even preferred the instance.
- **`kortex-network`, a changed weight or zone takes effect.** An endpoint that is offered with another weight or zone
  gets its new share of the calls with the next call and keeps its failures and running calls.
- **`kortex-network`, the choice of an instance no longer fails while another one is ejected.** A call could end with
  `Unreachable` when an instance was ejected between two steps of the choice.
- **`kortex-control-plane`, a rollout is judged by its own interval.** A new term of a leader begins the interval of
  every rollout anew, so a leader that returns no longer skips the pause of a step. An instance counts from the first
  signals it stores after the rollout was written, so calls and errors from before the interval take no part. The
  interval no longer depends on the wall clock, and a lost instance does not stay `stale` longer when the clock is set
  back.
- **`kortex-control-plane`, an open watch does not hold up the stop.** When the drain begins, the control plane ends
  every watch with an event of the type `cancelled`; before, every stop with a connected agent took the whole
  `drainTimeout`.
- **`kortex-control-plane`, a cancelled call leaves no lease behind.** A `claim`, a lease of the coordination and a join
  token whose call ends before etcd answers revoke their lease of etcd, which stayed for up to 30 days before.
- **`kortex-control-plane`, an outage of etcd is a 503.** A service that reads or deletes its own instance, and a caller
  whose roles cannot be read, get `Unavailable` instead of 403 while etcd cannot be reached.
- **`kortex-control-plane`, an unreadable entry is the same everywhere.** An entry of etcd that is no resource of its
  kind counts as missing in a running control plane as in one that starts, and a watch sees it as deleted.
  `ControlPlaneEvent.EntryUnreadable` and the meter `kortex.controlplane.cache.unreadable` tell about it, and `get`
  answers it with 503 instead of 404. Deleting the entry frees its name.
- **`kortex-network`, a flag rule takes every version of an instance.** The `versions` of a rule may have 128
  characters, as the version of an instance does.
- **`kortex-core`, a hanging stop no longer uses up the whole shutdown.** The stop of one addon may take two fifths of
  the grace period, at most 30 seconds, instead of 30 seconds always; a block `timeouts { }` in `kaddon { }` replaces
  that limit. The service closes its logging even when the grace period is used up, so buffered records are not lost.
- **`kortex-core`, a slow failure sink no longer keeps crash reports from other addons.** The sinks of
  `ServiceFailureSinks` write at the same time, each with its own limit of 5 seconds, and the log names the addon whose
  sink did not write.
- **`kortex-core` and `kortex-network`, `tracestate` is kept.** The server joins every header line, and a value may have
  up to 256 characters. A state with an empty value is dropped, as OpenTelemetry does.
- **`kortex-core`, the documentation of `Service.start` warns against cancelling.** A cancelled start stops none of the
  addons that had started. The cause lies in kaddon 1.1.0.
- **`kortex-core`, `launch` refuses a directory that is missing.** A directory of `--config` or `--secrets` that does
  not exist ends with 78, and the message names the option and its position. An empty value of `--config`, `--secrets`
  or `--schema` ends with 64 instead of meaning the working directory.
- **`kortex-core`, `launch` warns about settings that have no effect.** An unknown section in a file and a variable with
  the prefix of a section that sets nothing are warnings that name the likely spelling. Variables that Kubernetes makes
  for its services are exempt.
- **`kortex-core`, messages name the place in the file.** Line and column are those of the file instead of those of the
  section, and a file that is no YAML is named once instead of once per section without its name.
- **`kortex-core`, messages name the variable of a refused value.** If the value looks like one that Kubernetes made for
  a service, the message says so. The README explains the conflict with a service named `kortex-enrollment`.
- **`kortex-core`, the fingerprint of the configuration is a SHA-256.** It carried the prefix `sha256:` but was a
  SHA-384. Fingerprints therefore differ from those of earlier builds.
- **`kortex-core`, `--schema` works without a configuration.** It writes the schemas before it reads any section and
  fails only when writing fails.
- **`kortex-core`, `--check` names every source of a section.** `--set` and the variables in use stand beside the files,
  without values.
- **`kortex-core`, a directory with `..` in its path is accepted.** Links are resolved first, as the system does. A path
  that is none is refused with the option and its position.
- **`kortex-control-plane` and `kortex-agent`, a failed start says why.** `Etcd`, `Authority` and `Agent` write the
  reason to the log, hand the failure to the failure handler of the service, and `launch` shows the reason in its exit
  text.
- **`kortex-control-plane`, `Etcd` hands the etcd client the log and the failure handler of the service.** Failed calls,
  writes with an unknown outcome and lost leases now appear in the log. A `client { }` block can still replace both.

### Security

- **A request with a property its document does not know is refused.** An access policy that said `operation` instead of
  `operations` was stored without the limit and allowed every operation. The control plane, the authority and the
  examples answer such a request with 400 and name the property, such as `body.operation`, because kapi 2.1.0 enforces
  the closed objects of a document. Upgrade the control planes before the services, so that a newer service never meets
  an older control plane.
- **`kortex-control-plane`, the authority no longer fills etcd.** What the authority keeps of a certificate, its entry
  and its revocation, is stored under a lease of etcd and goes once the certificate expired and every revocation list
  that names it is out of date; until then the certificate can be revoked. A SPIFFE id holds at most `maxCertificates`
  valid certificates, 10,000 by default; one more is refused with 503 and reported as
  `AuthorityEvent.CertificateLimitReached`.
- **`kortex-control-plane`, the keys a certificate may hold.** Behaviour change: the authority certifies only keys of
  elliptic curves, Ed25519, Ed448 and RSA of at most 4,096 bits.
- **`kortex-control-plane`, the records of a coordination are limited.** Behaviour change: a service keeps at most
  1,000 records over all its leases; a new one past that is refused as `Invalid`, one it has can still be written.
- **`kortex-control-plane`, the claims of a coordination are limited.** A service keeps at most 100,000 claims over all
  its leases. A new one past that is refused as `Unavailable`; a key that is claimed is still told as taken.
- **`kortex-network`, a call reaches only the service it names.** The host of an endpoint is a host name or an IP
  address and nothing else: the contract of the control plane refuses an instance whose host carries a port, a path, a
  query, a fragment, a user or a space with 400, and `Endpoint.Mesh` refuses it again, so that the clients discard such
  an endpoint whatever its source. `Clients` narrows the TLS context of every service to the SPIFFE id
  `spiffe://<trust domain>/service/<service>`, so an instance that registers the address of another service of the same
  trust domain gets no call there. Over IPC a call names the service it is meant for in `kortex-service`, and a
  listener of another service refuses it with 421 before any handler runs.
- **`kortex-network`, the identity of a target.** Behaviour change: a target whose instances carry the certificate of a
  service with another name, such as `authority` served by the control plane, must set `identity` in `target { }` or in
  the section `clients`; without it every call to it fails.
- **`kortex-network`, a call that breaks off gives its place back.** A call is cancelled when its connection or its
  HTTP/2 stream ends. Before, a body that broke off over HTTP/2 kept its place in the admission until the restart.
  Work that must outlive its caller belongs into a scope of the addon.
- **`kortex-network`, timeouts for headers and bodies.** `headersTimeout`, 10 seconds by default, closes a connection
  that does not send the headers of its first call. `bodyTimeout`, 30 seconds by default, cancels a call that waits
  longer for more of its body and answers it with 408. Both hold for every listener and can be set on `server` in the
  code and in the configuration. A listener whose callers stream a body with longer pauses needs a longer
  `bodyTimeout`.
- **`kortex-control-plane` and `kortex-agent`, a peered cell no longer decides how near it is.** The region of imported
  endpoints is the one the peering names, whatever the peer claims, and the host names and IPC addresses of instances
  are neither exported nor imported, so an imported endpoint can never be reached over an IPC address of the own host.
  Behaviour change: a peering without a `region` counts as a region of its own, so its endpoints are only called by
  clients that may cross regions.
- **`kortex-control-plane`, one service no longer makes the registry unreadable.** Behaviour change: the key of a label
  has at most 128 characters and an instance at most 64 KiB, both refused with 400, and a service registers at most
  `maxInstances` instances, 5,000 by default; one more is refused with 503 and reported as
  `ControlPlaneEvent.InstanceLimitReached`. The registry as a whole takes no new instance past 90,000, below the
  100,000 entries it can read.
- **`kortex-control-plane`, lists and history are bounded in bytes.** The control plane reads etcd in pages that fit an
  answer of 16 MiB even when every entry has its largest size, a page of the API ends early when its items are large,
  and the history of a cache holds at most 16 MiB besides its 4,096 changes.
- **`kortex-agent`, lists are read in pages.** The agent, and the control plane that reads the slices of a peer cell,
  ask for pages instead of one answer that grows with the mesh. A list that cannot be read is reported as
  `AgentEvent.ListFailed` with the kind of the failure.
- **`kortex-control-plane`, the pages of a list do not depend on the instance that answers.** Any instance of the
  control plane serves the next page of a list at the revision of its first one, read from etcd when it does not hold
  it. The token ends with 410 only once etcd compacted that revision. The slices a peer cell reads are paged the same
  way.
- **`kortex-control-plane`, the authority keeps publishing its revocation list.** A list takes up to 1.5 MB instead of
  64 KiB, which is more than 20,000 certificates, and drops a revoked certificate after the first list that named it
  past its expiry. A revocation that cannot be read no longer stops the list: its certificate is listed by the serial
  number in the key.
- **`kortex-control-plane`, a revocation list that is not published is visible.** Every list and every failure is an
  `AuthorityEvent` (`RevocationListPublished`, `RevocationListFailed`) and counted in
  `kortex.authority.revocation.lists`, `kortex.authority.revocation.remaining` tells how long the published list is
  still valid, and the health indicator `authority_revocations` is degraded once it expired. An instance whose signer
  fails or does not answer gives up the leadership, so that another one publishes.
- **`kortex-control-plane`, `crlValidity` has an upper bound.** Behaviour change: more than 30 days is refused when the
  configuration is validated; a longer one started an authority that never published a list.
- **`kortex-control-plane`, `--check` refuses the limits of the authority.** The section `authority` refuses a
  `crlValidity` above 30 days and more than eight anchors through the code the builder uses, so the start is not the
  first to tell.
- **`kortex-control-plane`, a list etcd refuses to store is told.** When the authority may not write to etcd at all,
  every attempt is a `RevocationListFailed`; before, only the leadership was refused, silently.
- **`kortex-control-plane`, an instance that lost etcd no longer passes for a current one.** It went on sending
  bookmarks and taking watches, so its agents stayed on an old state and a withdrawn access policy stayed in force for
  them. Every cache now asks etcd every three seconds whether it is current. Without a confirmation twice in a row, at
  most fifteen seconds after the connection was lost, it ends its watches, reports `ControlPlaneEvent.CacheOutdated` and
  turns the health indicator `control_plane_cache` down until etcd confirms it again. Behaviour change: such an instance
  answers a new watch with 503, which `control-plane.yaml` now names for every watch.
- **`kortex-agent`, the age of what an agent knows is a meter.** `kortex.agent.state.age` shows the seconds since the
  control plane last confirmed each kind of resource.
- **`kortex-network`, an expired certificate ends its connections.** A listener with TLS checks the validity of the
  certificate of a caller with every call. From its expiry on, a call on an open connection or in a resumed session is
  answered with 401, the connection is closed, and calls and streams that still run end. Before, a caller could go on
  and even renew an expired certificate as long as its connection or session lived.
- **`kortex-network`, clients leave the connections of an old certificate.** The next call after a renewal opens a new
  connection; calls that run finish on the old one.
- **`kortex-agent` and `kortex-control-plane`, shorter TLS sessions.** A session is resumed for ten minutes at most
  instead of a day.
- **`kortex-network`, the text of an exception stays in the service.** A route of Ktor that throws is answered with a
  problem document without the text of the exception, reported as `ServerEvent.CallFailed`, logged by its type and
  counted in `kortex.server.calls.failed`; so is an answer that breaks off.
- **`kortex-network`, silent connections take no handshake.** A connection counts against the handshakes of a TLS
  listener only once its complete ClientHello arrived, for which it has three seconds. Before, connections that sent
  nothing could take every place for the handshake timeout. One IPv4 address or IPv6 network of 64 bits gets at most
  half of the places, and `maxHandshakes` on `server`, 256 by default, sets their number.
- **`kortex-network`, refused handshakes are visible.** The counter `kortex.server.handshakes.refused` counts the
  connections a listener closed, by listener and reason, and `ServerEvent.HandshakesRefused` reports when it begins.
- **`kortex-control-plane`, the import of a peer is bounded and writes only what changed.** Endpoint slices that are the
  same as the stored ones are not written again, so a quiet peer causes no write in etcd and no event for the watchers.
  Empty slices are not stored, and each peer has a share of its own of the 100,000 endpoints and 50,000 slices this cell
  takes, at most 10,000 slices per peer. An offer beyond the share keeps the slices the peer still offers, without the
  endpoints it no longer offers, and touches none of another peer; it is reported once by
  `ControlPlaneEvent.PeerImportLimited` and degrades the indicator `federation`. What a former peer left behind is
  removed page by page, also above the upper limit of a list.
- **`kortex-network` and `kortex-agent`, a policy with operations opens nothing else.** A caller whose access policies
  name operations reached every route that is no operation of kapi, such as the own Ktor routes of an addon or the
  handshake of a WebSocket channel. The mesh listener now asks the `OperationGuard`s for every route: for an operation
  and a channel by its name, for the routes of `RouteContribution.mount` by the new `RouteContribution.operation`, and
  for routes without a name with `null`, which the agent allows only to a caller of the whole service. Everything else
  is answered with 403.
- **`kortex-network`, `RouteContribution` takes the generated routes.** Behaviour change: hand the routes kapi
  generates over as `RouteContribution(exposures, listOf(PaymentsRoutes(service)))`. Generated routes mounted by hand
  in the `mount` block have no name for the listener and stay closed to a source whose policy names operations.
  `OperationGuard.allows` takes `null` for a route without a name.
- **`kortex-control-plane`, a peered cell no longer names the slices this cell stores.** Imported endpoint slices get a
  name of their own, derived from the cell of the peering, the service and the index, that no slice of the own cell or
  of a third cell can have. Before, a peer could take the name of a slice of an unrelated service, which then had no
  endpoints in this cell. Every slice a peer offers is also checked against the contract before it is stored, and
  endpoints without an address on the mesh are left out.
- **`kortex-control-plane`, a slow peer holds up nobody else.** The leader asks each peer on its own, apart from the
  rollouts, the staged configs and the fleets, and gives all requests of one pass to a peer ten seconds together,
  whatever `Retry-After` it answers with. Before, one silent peer stretched the beat of all work of the leader from 4 to
  over 30 seconds, so a failing canary was rolled back late or not at all.
- **`kortex-control-plane`, the trust in another cell ends with its reason.** The leader compares the stored trust
  bundle of a peer with the peering and with the federation roots on every beat: it takes over a changed or removed
  region although the peer keeps its sequence, and removes a bundle whose trust domain the peering no longer names or
  that no longer chains to a root. The cleanup also runs without `federationRoots` and without `Clients` and then
  removes the trust bundles and the endpoint slices of all other cells; before, the agents kept trusting them.
- **`kortex-control-plane`, a refused trust bundle is no outage.** `TrustBundleRefusal.Refused` tells that the authority
  of the peer answered and handed out no bundle; `Unreachable` remains for one that does not answer.
- **`kortex-control-plane`, an entry that cannot be read is no longer taken for a missing one.** While etcd did not
  answer, an instance could be registered over the entry of another service, a paused rollout could start again, a
  staged config could lose its stable patch, the sequence of a trust bundle was not compared, and a rollout under way
  could be deleted. Each of them now answers with 503 and writes nothing.
- **`kortex-control-plane`, a registration that fails leaves no lease behind.** The lease is revoked when the instance
  is not written.
- **`kortex-agent`, a renewed certificate is checked before it is used.** The agent puts a certificate into use only
  when it names its own SPIFFE id, leads to one of the anchors that came with it and are trusted, and a handshake with
  it succeeds. Everything else keeps the certificate and the anchors in use and reports `CertificateRenewalFailed` with
  the new failure `EnrollmentFailure.Unusable`.
- **`kortex-agent`, no version of the anchors locks out later ones.** The version of the anchors rises by at most
  `AgentBuilder.MAX_SEQUENCE_STEP` at once; anchors with a higher one are not taken. A new enrollment through `recovery`
  replaces the anchors whatever their version, so a service gets back into its mesh without a restart.
- **`kortex-agent`, a federated mesh never answers for the own authority.** The client context of `MeshCredentials`
  refuses `service/control-plane` and `service/authority` of every other trust domain.
- **`kortex-agent`, the own authority may have any name.** The refusal of a control plane and an authority of another
  trust domain follows the services the targets of the agent name, not only the two default names.
- **`kortex-core`, an authority vouches only for its own trust domain.** `TlsMaterial` names the anchors of a trust
  domain in the new `domainAnchors`, such as `domainAnchors: { partner.example: [partner-ca.pem] }`, and the mesh
  listener of the section `server` and the clients of the section `clients` accept a SPIFFE id only from the
  authorities of its own trust domain. A trust domain that is not named there keeps the `anchors`, so several of them
  still replace an authority. Before, every authority of a section could issue the identity of a service of every trust
  domain it named.
- **`kortex-core`, shared anchors are refused.** Behaviour change: a section whose `anchors` hold several authorities
  that several `trustDomains` would share no longer starts, and `--check` refuses it as well. One root shared by the
  cells of a federation stays allowed.
- **`kortex-network`, a TLS listener switches no connection to HTTP/2 in cleartext.** The header `HTTP2-Settings` is
  always dropped behind TLS, whatever `Upgrade` names. Before, a token other than `h2c`, such as `websocket`, still
  switched the connection to HTTP/2 past a proxy in front. A switch to WebSocket works as before.
- **`kortex-control-plane`, a watch no longer loses a change that arrives as a bookmark is due.** The change was taken
  from the queue of the watch and dropped when the interval of the bookmarks ended at the same moment, and the bookmark
  that followed told the agent it had seen it, so a withdrawn access policy could stay in force on single instances. A
  bookmark now names only a revision whose changes the watch has delivered.
- **`kortex-control-plane`, a join token ends at its time.** The authority keeps the time a join token expires at with
  its digest and checks it against its clock. A change of the leader of etcd, which starts the lease of the token over,
  no longer lengthens its life; the lease only clears it away.
- **`kortex-control-plane`, a certificate without a record can be revoked.** `IssuingAuthority.revoke` also takes the
  certificate itself and checks that the key of the authority signed it. A certificate that was issued during an outage
  of etcd which the authority did not outlive can thus be revoked, which its serial number alone does not allow.
- **`kortex-control-plane`, the revocation list is served on the mesh only.** `GET /authority/revocations` is no longer
  answered on the bootstrap listener, and an instance reads the list from etcd at most every five seconds instead of
  once per call. Behaviour change: in `authority.yaml` the operation has the tag `revocations` of its own, so the
  generated client is `AuthorityRevocationsClient` instead of `AuthorityTrustClient`.
- **`kortex-control-plane`, what a change of the key means for revocations.** The README describes the steps of the
  change, and `SECURITY.md` and `AuthorityFailure.NotRevocable` say that revocations of certificates of the old key end
  with it.
- **`kortex-network`, an unusable trust anchor no longer ends the renewal.** An answer of the authority that names an
  anchor whose key cannot be used is `Malformed` as a whole, for a certificate as for a bundle, and a certificate that
  cannot be put into use counts as a failed attempt. Before, either ended the loop until a restart.
- **`kortex-network`, no proxy between services.** The clients of the mesh and the enrollment connect to the instance
  itself. Before, they followed `https.proxyHost` and the default `ProxySelector` of the JVM.
- **`kortex-network`, a refusing instance no longer holds up a call.** A call refused with `overload` or `drain` goes on
  after the usual short pause while a healthy instance it did not try is left. It waits for `Retry-After` only when
  there is none.
- **`kortex-network`, growing pauses after the certificate expired.** The pauses of the renewal start over at the expiry
  and grow up to five minutes, at once after a refusal. Before, every instance asked the authority, and drew a join
  token for its recovery, about twice a second.
- **`kortex-network`, a steady upload may take longer than `answer`.** The limit starts anew with every part of the body
  that is sent. A body whose source stops ends the call without counting against the instance; an instance that takes
  no more of it still counts as failed.
- **`kortex-agent`, a withdrawn policy stays withdrawn.** Access policies and federated cells that change at the same
  time no longer overwrite each other.
- **`kortex-control-plane`, `kortex-agent`, an unusable key in a trust bundle stays out.** The control plane refuses the
  bundle of a peer whose authority has a key that cannot anchor a certificate as `Unreadable`, and an agent that is
  offered one leaves that authority out and keeps the others.
- **`kortex-control-plane`, a peered cell lists the endpoint slices from the cache.** Its lists are answered from the
  watch cache like those of the own services, and read etcd only while the cache is not loaded, within the same bound
  of four reads at a time. The federation of the leader reads the slices through the cache as well. Before, every list
  of a peer read all slices of the registry from etcd.
- **`kortex-core`, events and crash reports of the shutdown are no longer lost.** The event bus and the failure handler
  of a service drain after its addons stopped and no longer before. An order whose request ends while the listeners
  drain leaves its event in the log, and a slow sink still gets the report of a failure in a `stop` block. The logging
  of the service follows the events until then.
- **`kortex-control-plane`, an order is logged even when the event bus refuses its event.** The control plane and the
  authority write the event to the log themselves in that case. The record of a join token in etcd also holds who drew
  the token.
- **`kortex-core`, the contract of `ServiceFailureSinks` says where messages remain.** Only the text of a crash report
  follows `failureDetail`. The cause in a report is the exception itself, and a sink never hands it to another system.
- **`kortex-core`, `launch` protects secrets given with `--set`.** The profile `production` refuses a secret on the
  command line, and every other profile warns about it. A variable of a section may still hold a secret, as the README
  now states.
- **`kortex-core`, a mistyped profile is reported.** `launch` warns about every profile without a file except
  `production` and `mock`, and suggests the name that was probably meant. A normal start writes this and every other
  warning about the configuration to the log of the service.
- **`kortex-core`, a patch no longer removes a secret.** A tunable section compares every secret before and after a
  patch and refuses each difference, also when `null` removes the entry that holds the secret.
- **`kortex-core`, `--set` and `--explain` no longer print what may be a secret.** An override without an equals sign or
  with an unusual name is named by its position only.
- **`kortex-core`, `launch` warns on Windows that it cannot check who may read a secret file.** `SECURITY.md` names this
  limit.
- **`kortex-control-plane`, configs and flags of another service.** Behaviour change: without a role binding a service
  reads and watches only the configs and flags that name it; one of another service is answered as missing. An admin or
  a role binding for the kind still reads all of them. The trust bundles of other cells stay readable for every service,
  which the documents now say.
- **`kortex-control-plane`, a watch ends with its right.** The control plane checks the right to a watch before every
  change and every bookmark, and cancels the watch once the role or its binding was withdrawn.
- **`kortex-control-plane`, a share of the watches for every service.** An instance serves at most `maxWatches` watches,
  1,000 by default. One service holds at most half of them, and at most a quarter once half are taken; this replaces the
  fixed limit of 512 per service. A refused watch is reported as `ControlPlaneEvent.WatchLimitReached`, at most once a
  minute.
- **`kortex-network`, a public listener can require a client certificate.** `server.http.requireClientCertificate` lets
  in only a client whose certificate leads to one of `tls.anchors`. Anchors without it are refused at the start and by
  `--check`, because they kept nobody out, and so are the anchors of the bootstrap listener.
- **`kortex-network`, trust domains without key material are refused.** `server.mesh.trustDomains` and
  `clients.trustDomains` need the `tls` of their section. Without it the context of the code decides whom it trusts,
  and the names had no effect.
- **`kortex-network`, a failed TLS handshake no longer writes a stack trace past `Logging`.** It is counted in
  `kortex.server.handshakes.refused` with the reason `failed`, and `Logging` gets at most one line per listener for a
  row of them, without what the peer sent.
- **`kortex-network`, `handshakeTimeout` always limits the handshake.** It is at least a millisecond, and a fraction of
  one is rounded up. Before, a shorter one switched the limit off.
