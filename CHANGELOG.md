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
- **`kortex-postgres` and `kortex-redis`.** The plugins `Postgres` and `Redis` build a `Database` of kostgres and a
  `Client` of kredis in the scope, on the dispatcher and with the meters, tracer, events and clock of the service,
  reach the server once on start unless switched off, contribute a health indicator to readiness and drain and close
  through the shutdowns of kostgres and kredis.
- **`kortex-kheck`.** The plugin `Logging` and `EventBus.logServiceEvents` log the events of the service through kheck.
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
- **`kortex-store`.** The plugin `Store` and its `StoreClient`: a key-value store in the manner of etcd in memory,
  with revisions, ranges, transactions of comparisons and operations, watches from a revision on, leases with a time to
  live, compaction by hand and by retention and a quota, every limit checked before work. `clientFor(principal)`
  permits only what the grants of `access { }` name. The API of `store.yaml`, generated by kapi, serves it on the mesh
  and IPC listeners, with server-sent events for watches.
- **`kortex-raft`.** `RaftCore`, the Raft algorithm as a deterministic state machine with pre-vote, check-quorum,
  pipelined replication with flow control, ReadIndex, learners, single-server membership changes from members kept
  in the log, snapshots and compaction and leadership transfer, which checks every message against its members, its
  term and the limits of Raft; `RaftNode` and `raftNode { }` run it on coroutines over `LogStore`, `HardStateStore`,
  `SnapshotStore`, a `RaftTransport` and a `StateMachine`, with `memoryStorage()` in memory.
- **`kortex-raft`, the plugin `Raft`.** A member of a Raft group in a service: `raft.yaml`, an OpenAPI 3.2 document
  generated by kapi, carries batches of messages and chunks of snapshots as CBOR in `application/octet-stream` on the
  mesh and IPC listeners only; every message is handed on only when the principal that sent it is the one
  `peer(node, principal, via)` names, and a snapshot is assembled within the limits of Raft. Messages leave through
  `Clients` in an outbox per peer, bounded by `outbox`, `batchBytes`, `chunkBytes` and `timeout`.
- **`kortex-raft`, forwarded proposals.** `RaftNode.propose` works on every member: a follower hands the command
  to its leader with `Propose`, which appends it and answers with `ProposeResponse` before it replicates the entry; a
  lost answer fails the call with `RaftFailure.Indeterminate`. The plugin `Raft` takes its state machine from another
  plugin through `RaftMachines` and starts its member once every plugin of the service started.
- **`kortex-store`, replication on Raft.** `isReplicated = true` makes the store the state machine of the Raft group
  of its service: writes, compactions and the grants, renewals and revocations of leases are commands of the log,
  ranges and leases wait for ReadIndex, watches are served by every member, only the leader ends leases and a new
  leader renews them all. Snapshots keep the whole store within `MAX_REPLICATED_QUOTA_BYTES`. Calls wait up to
  `leaderWait` for a leader; `StoreFailure` gained `Unavailable`, `Indeterminate` and `TooLarge`, with the codes
  `unavailable`, `indeterminate` and `tooLarge` in `store.yaml`.
- **`kortex-server`, the bootstrap listener.** `bootstrap { }` serves the APIs that declare `Exposure.Bootstrap`
  over TLS 1.3 without client certificates; a context that asks for them, of the client role or trusting the JDK is
  refused.
- **`kortex-authority`.** The plugin `Authority` issues X.509-SVIDs with a `CertificateAuthority` of krypt whose
  signer stays with the application, keeps certificates, revocations and join tokens in the store and elects one
  instance through a lease of the store to publish the revocation lists. `authority.yaml`, an OpenAPI 3.2 document
  generated by kapi, enrolls on the bootstrap listener for a single-use join token, renews on the mesh for the SPIFFE
  id of the caller and serves the bundle and the latest revocation list. `enroll { }` and `renew` are the side of the
  services; `ownIdentity` issues the identity of a member of the control plane before its store exists.
- **`kortex-control-plane`.** The plugin `ControlPlane` keeps the registry of a mesh in the store: instances under
  leases with heartbeats, endpoint slices of the ready instances written by an endpoint controller on an elected
  leader, roles, role bindings and access policies. `control-plane.yaml`, an OpenAPI 3.2 document generated by kapi,
  lists, gets, writes with optimistic concurrency on the resource version, deletes and watches every kind over
  server-sent events, on the mesh only, authorized for the SPIFFE id of the caller and denying by default. `Registry`
  lets the service of the control plane write the first roles itself.
- **`kortex-agent`.** The plugin `Agent` runs in every service of a mesh: it registers the instance with the control
  plane, sends heartbeats, registers again when the instance was lost, reports its readiness from its watches and
  `Health`, and deregisters it while the service announces its shutdown. `MeshCredentials` hold the TLS contexts of the
  mesh listener and the clients for an enrollment and are renewed through the authority at half of their remaining
  life without a restart. `MeshDiscovery` is filled from a list and watch of the endpoint slices and prefers IPC on the
  same host. The access policies are enforced on the mesh listener: a caller of another service needs a policy that
  names it.
- **`MeshAuthorizers` in `kortex-server`.** A plugin may contribute a `MeshAuthorizer`; the mesh listener then answers
  every call with 403 that not every authorizer allows, and an authorizer that fails denies.
- **Hardening of the mesh.** A chaos test checks the linearizability of a store replicated on three services while its
  leadership moves and its leader crashes under load, and a failover test runs services with their agents through
  the loss of the leader of a control plane of three nodes. The authority records the certificates issued before its
  store in the background, so that the first member of a replicated control plane starts before its group has a
  leader.
- **`kortex-benchmark`.** Throughput benchmarks with JMH of the local store, of Raft in its deterministic simulation
  and of calls between two services over mutual TLS and over IPC.
- **`kortex-fixture`, the simulation of Raft.** A seeded cluster that drops, repeats and reorders messages,
  partitions and crashes its members, checks the safety of Raft at every step and the linearizability of every
  history.
