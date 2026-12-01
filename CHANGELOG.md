# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## Unreleased

## 1.0.0 - 2026-11-29

### Added

- **`kortex-core`, the identity of a service.** `serviceIdentity { name; version }` describes a service by a name that
  is a label of the domain name system and a semantic version, draws a new time-ordered instance for every
  description and reports every problem at once under stable violation codes.
- **`kortex-server`, TLS of krypt in Netty.** A listener terminates TLS 1.3 with a `TlsContext` of krypt in front of
  the HTTP/2 and HTTP/1.1 pipeline of Ktor on Netty, negotiates h2 or http/1.1 by ALPN, refuses plain text, runs the
  delegated work of the handshake on the dispatcher of the caller, and hands the verified session of every call to
  the peer checks of kapi; a rotated identity reaches every new connection without a restart. A request to upgrade
  to h2c inside TLS is answered in HTTP/1.1, so that no proxy in front can be used to smuggle requests past it.
- **The system API.** `kortex-server/src/main/openapi/openapi.yaml`, an OpenAPI 3.2 document of the probes of
  liveness, readiness and startup, the identity and the meters of a service, generated into
  `com.davils.kortex.server.system` by kapi.
- **`kortex-core`, the kernel.** `service(scope, dispatcher) { identity { }; telemetry { }; install(Plugin) { } }`
  assembles a service from plugins made with `createPlugin`: validated configurations, `requires` and `optional`
  dependencies started in their order, contributions under typed keys, shutdown tasks in the phases of Knot and one
  `start` that receives the pipeline of the service. Missing and cyclic dependencies, duplicates and broken setups are
  reported at once; a failed start stops every started plugin again. Events of the service are published on
  `ServiceEvent.TOPIC`.
- **Trace context and deadlines.** `TraceContext` reads and writes `traceparent` and `tracestate` of the Trace
  Context of the W3C within its limits and carries the trace in the coroutine context; `CallDeadline` carries the time
  a call has left in `kortex-deadline`, cut to an hour.
- **`kortex-testing`.** `withTestService { }` starts a service for one test on `Dispatchers.IO` and stops it
  afterwards.
- **`kortex-server`, the listeners.** The plugin `Server` binds a public listener on Netty, with TLS 1.3 of krypt and
  h2 or http/1.1 by ALPN or, by explicit opt-in, plain text, and an IPC listener of Konnect, once every plugin started.
  Each listener serves the routes contributed under `Routes` for its `Exposure` with kapi, `TlsPeers` and `IpcPeers`
  installed. When the shutdown drains, new calls are refused with 503 and `Retry-After` and the calls that arrived
  finish within the drain timeout.
- **The standard plugins.** `Health` serves liveness, readiness and startup from the indicators contributed under
  `HealthIndicators` through kollect, with readiness failing until the start completed and once the shutdown began;
  `Info` serves the identity; `Metrics` serves the meters in the format of Prometheus on IPC and the mesh;
  `server { }` installs them together.
- **`kortex-core`.** `started { }` runs once every plugin started; `HealthIndicators` and `IndicatorContribution` let
  every plugin contribute to the health of the service.
- **`kortex-plugin-postgres` and `kortex-plugin-redis`.** The plugins `Postgres` and `Redis` build a `Database` of kostgres and a
  `Client` of kredis in the scope, on the dispatcher and with the meters, tracer, events and clock of the service,
  reach the server once on start unless switched off, contribute a health indicator to readiness and drain and close
  through the shutdowns of kostgres and kredis.
- **`kortex-plugin-kheck`.** The plugin `Logging` and `EventBus.logServiceEvents` log the events of the service through
  kheck. The optional integrations live in `kortex-plugin/` as `com.davils:kortex-plugin-<name>` with the packages
  `com.davils.kortex.plugin.<name>`.
- **`kortex-core`.** A plugin's `shutdown { instance -> }` receives the instance its start returned.
- **`kortex-server`, the mesh listener.** `server { mesh { } }` binds a listener on Netty that requires TLS 1.3 with
  the certificate of every peer and an authorizer, such as by SPIFFE ids, and serves the routes of `Exposure.Mesh`.
- **`kortex-server`, trace and deadline of a caller.** Every listener puts the `traceparent` and `tracestate` a
  caller sent into the coroutine context of the call; the mesh, IPC and bootstrap listeners also honour its
  `kortex-deadline`: a call still running when the deadline passes is cancelled and answered with 504, and a call
  whose deadline already passed does no work. A header that breaks its format is ignored.
- **`kortex-client`.** The plugin `Clients` and its instance `ServiceClients` call the other services: `http(service)`
  and `api(service)` send each call to one instance, over IPC on the same host when preferred and otherwise on the
  mesh with a client `TlsContext` of krypt, balanced by the power of two choices or round robin with outlier
  ejection, with the default retries and circuit breaker of kapi and the trace and deadline of the caller. Endpoints
  are static targets or come from a `Discovery`; the clients close in the release phase of the shutdown.
- **`kortex-core`, randomness of the pipeline.** `telemetry { entropy = ... }` hands the secure randomness of the
  service to every plugin as `Pipeline.entropy`; the clients balance with it.
- **`kortex-server`, the caller of a call.** The mesh and IPC listeners run every call as a principal of Kore: a mesh
  peer by the SPIFFE id of its certificate, an IPC peer as `ipc:<user>`.
- **`kortex-etcd`.** The plugin `Etcd` opens the `EtcdClient` of kvant over mutual TLS with the telemetry of the
  service: it refuses a context that trusts the JDK, verifies no peer or offers no h2, refuses plaintext, authenticates
  by certificate or a `SecretText` password, reads its probe key on start so that a user etcd does not know fails the
  start, contributes its health to readiness and releases the client in the shutdown. etcd keeps the state of a mesh;
  the control plane and the authority require it.
- **`kortex-server`, the bootstrap listener.** `bootstrap { }` serves the APIs that declare `Exposure.Bootstrap`
  over TLS 1.3 without client certificates; a context that asks for them, of the client role or trusting the JDK is
  refused.
- **`kortex-authority`.** The plugin `Authority` issues X.509-SVIDs with a `CertificateAuthority` of krypt whose
  signer stays with the application, keeps certificates, revocations and join tokens in etcd and publishes the
  revocation lists from the instance that holds a mutex of etcd, each fenced by its revision. `authority.yaml`, an OpenAPI 3.2 document
  generated by kapi, enrolls on the bootstrap listener for a single-use join token, renews on the mesh for the SPIFFE
  id of the caller and serves the bundle and the latest revocation list. `enroll { }` and `renew` are the side of the
  services; `ownIdentity` issues the identity of a member of the control plane before the authority runs.
- **`kortex-control-plane`.** The plugin `ControlPlane` keeps the registry of a mesh in etcd: instances under leases
  of etcd with heartbeats, endpoint slices of the ready instances written by an endpoint controller under a mutex of
  etcd and fenced by its revision, roles, role bindings and access policies. Lists are read page by page at one
  revision; a write whose outcome etcd left unknown is answered with `indeterminate` and never repeated. `control-plane.yaml`, an OpenAPI 3.2 document generated by kapi,
  lists, gets, writes with optimistic concurrency on the resource version, deletes and watches every kind over
  server-sent events, on the mesh only, authorized for the SPIFFE id of the caller and denying by default. `Registry`
  lets the service of the control plane write the first roles itself and tells with `isLeading` whether its instance
  runs the endpoint controller.
- **Coordination.** `Coordination` and `Coordinations` in `kortex-core`: leases with fences, claims taken at most once
  and fenced records, scoped to the service of the caller, served by the control plane on etcd through the
  `coordination` API of `control-plane.yaml` and contributed by the agent and, for its own service, by the control
  plane.
- **`kortex-plugin-kron`.** The plugin `Scheduling` runs a scheduler of kron with the clock, the randomness and the
  telemetry of the service, in UTC unless told otherwise, schedules the jobs of its configuration and of
  `ScheduledJobs`, contributes its health and drains in the shutdown; with a coordination, its coordinated jobs run on
  the leading instance only and every fire at most once, reported as `SchedulingEvent`.
- **`kortex-agent`.** The plugin `Agent` runs in every service of a mesh: it registers the instance with the control
  plane, sends heartbeats, registers again when the instance was lost, reports its readiness from its watches and
  `Health`, and deregisters it while the service announces its shutdown. `MeshCredentials` hold the TLS contexts of the
  mesh listener and the clients for an enrollment and are renewed through the authority at half of their remaining
  life without a restart. `MeshDiscovery` is filled from a list and watch of the endpoint slices and prefers IPC on the
  same host. The access policies are enforced on the mesh listener: a caller of another service needs a policy that
  names it.
- **`MeshAuthorizers` in `kortex-server`.** A plugin may contribute a `MeshAuthorizer`; the mesh listener then answers
  every call with 403 that not every authorizer allows, and an authorizer that fails denies.
- **Hardening of the mesh.** A failover test runs services with their agents on a control plane of three instances
  and etcd of three members under mutual TLS and roles through the loss of the leading instance and a paused member of
  etcd. The authority records the certificates issued before it ran in the background, until etcd takes writes. A
  heartbeat for an instance whose lease ran out is answered with 404 to its service, so that its agent registers again.
- **`kortex-benchmark`.** Throughput benchmarks with JMH of the registry of the control plane on the etcd in memory
  and of calls between two services over mutual TLS and over IPC.
- **`kortex-fixture`, etcd.** etcd in memory through kvant-testing, `BrokenEtcd` for failures and conflicts, and etcd
  of three members under mutual TLS and roles in Testcontainers, pinned by digest.
- **`kortex-configuration`.** A `Section` turns a model of knot, read and validated by knot, into the configuration of
  its plugin without I/O of its own: `install(plugin, configured) { }` applies it before the code of the caller, which
  overrides it. `Materials` loads identities, anchors and certificates through the `MaterialSource` of the application,
  `TlsMaterial` describes the key material of a TLS context without the trust store of the JDK, `DurationText` reads
  durations such as `5s`, and every problem of a section is reported at once under its JSON pointer.
- **Sections of every plugin.** `ServerSection` (`server`), `ClientsSection` (`clients`), `EtcdSection` (`etcd`),
  `ControlPlaneSection` (`control-plane`), `AuthoritySection` (`authority`), `AgentSection` (`agent`),
  `PostgresSection` (`postgres`), `RedisSection` (`redis`) and `SchedulingSection` (`scheduling`), whose jobs bind
  to the actions the code registers; a section that turns TLS off says so for the guardrails of production.
- **`kortex-kontext`.** The plugin `Kontext` holds a container of kontext on the dispatcher and with the telemetry of
  the service, binds the instances of plugins with `bind(plugin)`, picks the live or mock variants of its modules by
  `profile`, contributes its health to readiness and closes the container in the release phase of the shutdown.
- **`kortex-application`.** `application(arguments, scope) { }` is the entry point of a service: it reads every
  section from `application.yaml` of the directories of `--config`, the files of the profiles of `--profile`, the
  environment (`KORTEX_<SECTION>_…`) and `--set`, resolves secrets from `${env:…}`, `${file:…}` below `--secrets` and
  resolvers of the application, loads key material there, refuses a secret file or private key others may read, and
  in the profile `production` refuses the profile `mock`, plaintext sections and plaintext secrets. `--check`,
  `--print-config` with masked secrets and a SHA-256 fingerprint, `--explain`, `--schema`, `--version` and `--help`
  end without starting; otherwise the service is assembled from `Settings`, its shutdown installed in the process
  and the exit code of the shutdown returned. The configuration directories are mounted read-only through Knot and
  no link is followed out of them.
