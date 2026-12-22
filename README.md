# kortex

Kortex is the service framework of [Davils](https://davils.com) for Kotlin on the JVM. A service is assembled from
plugins in the manner of [Ktor](https://ktor.io): plugins depend on each other, take everything they need from the
pipeline of their service and are validated together before anything starts. The same service runs alone as a
monolith or as one of many in a mesh, where services find each other, scale horizontally and talk mutual TLS over the
network or HTTP over local IPC. A control plane in the manner of Kubernetes keeps the state of the mesh in
[etcd](https://etcd.io), reached through [kvant](https://github.com/davils-com/kvant), and an authority issues the
certificates of the mesh; a mesh never runs without etcd, while a service on its own never needs it. Every API is
generated from an OpenAPI 3.2 document by [kapi](https://github.com/davils-com/kapi).

Kortex is built on [Kore](https://github.com/davils-com/kore), [krypt](https://github.com/davils-com/krypt),
[Konnect](https://github.com/davils-com/konnect), [kapi](https://github.com/davils-com/kapi),
[kollect](https://github.com/davils-com/kollect), [Knot](https://github.com/davils-com/knot),
[konfig](https://github.com/davils-com/konfig), [katalog](https://github.com/davils-com/katalog),
[kheck](https://github.com/davils-com/kheck), [kontext](https://github.com/davils-com/kontext),
[konfetti](https://github.com/davils-com/konfetti) and [kontinuity](https://github.com/davils-com/kontinuity), and it
is built for critical infrastructure: TLS 1.3 is on, the mesh authenticates every peer, nothing blocks a thread and
nothing is read from or written to the file system, except by the optional entry point `kortex-application`, which
reads the configuration from directories it confines. It is published under the [Apache License 2.0](LICENSE).

| Module | Artifact | What it holds |
|---|---|---|
| `kortex-core` | `com.davils:kortex-core` | The kernel: the service, its identity and lifecycle, plugins with dependencies and contributions, the pipeline, the coordinated shutdown, trace context and deadlines; sections of konfig that configure a plugin without I/O of its own; `Kontext`, dependency injection with kontext and profiles that switch between live services and mocks; `Logging`, the events of the service as structured logs of [kheck](https://github.com/davils-com/kheck) |
| `kortex-server` | `com.davils:kortex-server` | `Server`: a public listener with TLS 1.3 of krypt and h2 or http/1.1, an IPC listener, a bootstrap listener for enrollment, adaptive admission by criticality, drain; `Health`, `Info` and `Metrics` of `openapi.yaml` |
| `kortex-client` | `com.davils:kortex-client` | `Clients`: calls to other services on the mesh with mutual TLS or over IPC, balanced across their instances, with retries under a budget, an adaptive throttle per service and the trace, deadline and criticality of the caller |
| `kortex-etcd` | `com.davils:kortex-etcd` | `Etcd`: the client of etcd through kvant over mutual TLS, with the telemetry of the service, checked by readiness and released on shutdown; required by the control plane and the authority |
| `kortex-application` | `com.davils:kortex-application` | `application(arguments, scope) { }`: the entry point of a service, configured from files, profiles, the environment and the command line, with secrets, guardrails for production and `--check`, `--print-config`, `--explain` and `--schema` |
| `kortex-authority` | `com.davils:kortex-authority` | `Authority`: the certificate authority of a mesh, enrolling services with single-use join tokens and renewing their X.509-SVIDs over mutual TLS; `enroll` and `renew` |
| `kortex-control-plane` | `com.davils:kortex-control-plane` | `ControlPlane`: a watch cache per kind, the registry of a mesh in etcd with instances, endpoints, roles, role bindings and access policies, list and watch, denying by default, and the leases, claims and records that coordinate the instances of a service |
| `kortex-agent` | `com.davils:kortex-agent` | `Agent`: the agent in every service of a mesh, which renews its certificate, registers its instance with heartbeats and readiness, fills the discovery of the clients from the endpoint slices, lets only the callers the access policies allow through the mesh listener and gives its service the coordination of the control plane |
| `kortex-plugin/kortex-plugin-postgres` | `com.davils:kortex-plugin-postgres` | `Postgres`: a database of [kostgres](https://github.com/davils-com/kostgres), reached on start, checked by readiness, drained on shutdown |
| `kortex-plugin/kortex-plugin-redis` | `com.davils:kortex-plugin-redis` | `Redis`: a client of [kredis](https://github.com/davils-com/kredis), reached on start, checked by readiness, drained on shutdown |
| `kortex-plugin/kortex-plugin-kron` | `com.davils:kortex-plugin-kron` | `Scheduling`: a scheduler of [kron](https://github.com/davils-com/kron) with the clock and telemetry of the service, drained on shutdown and, in a mesh, running every coordinated fire on one instance at most once |
| `kortex-testing` | `com.davils:kortex-testing` | `withTestService`: a service started for one test and stopped afterwards |
| `kortex-bom` | `com.davils:kortex-bom` | The bill of materials of every module |

Every module requires JDK 25 and Kotlin 2.5 or newer.

## Installation

Kortex is published to the Davils repository, not to Maven Central. Declare it for the `com.davils` group only:

```kotlin
// settings.gradle.kts
dependencyResolutionManagement {
    repositories {
        exclusiveContent {
            forRepository { maven("https://repo.davils.com/releases") }
            filter { includeGroupAndSubgroups("com.davils") }
        }
        mavenCentral()
    }
}
```

```kotlin
// build.gradle.kts
dependencies {
    implementation(platform("com.davils:kortex-bom:1.0.0"))
    implementation("com.davils:kortex-core")
    implementation("com.davils:kortex-plugin-kron")
}
```

## A service

```kotlin
val Greeter = createPlugin(name = "greeter", configuration = ::GreeterBuilder) {
    val server = requires(Server)
    contribute(HealthIndicators, greeterHealth)
    shutdown { drain { task("greeter.drain") { action { drainGreetings() } } } }
    start { Greeter(configuration.greeting, server.get(), scope) }
}

val orders = service(scope = applicationScope, dispatcher = Dispatchers.IO) {
    identity {
        name = "orders"
        version = "1.4.0"
    }
    install(Server)
    install(Greeter) { greeting = "Hello" }
}
orders.start()
```

`service { }` runs the setup of every plugin and reports every problem at once: an invalid configuration, a missing
or cyclic dependency, a setup without a start. `start()` starts the plugins in the order of their dependencies on the
dispatcher of the service and hands every plugin its pipeline: the identity, its own scope, the dispatcher, the event
bus, the meters, the tracer, the clock, the time source and the coordinated shutdown of Knot. When a plugin fails,
every plugin that started is stopped again. `stop()` runs the shutdown phase by phase with the tasks of every plugin.

## A monolith

```kotlin
val orders = service(scope = applicationScope, dispatcher = Dispatchers.IO) {
    identity {
        name = "orders"
        version = "1.4.0"
    }
    server {
        http {
            port = Port(8443)
            tls = serverContext
        }
        ipc { address = IpcAddress.Named(IpcName("orders")) }
    }
}
orders.start()
```

`server { }` installs the listeners together with `Health`, `Info` and `Metrics`. The public listener speaks TLS 1.3
through the `TlsContext` of krypt the application hands in and negotiates h2 or http/1.1; the IPC listener lets in
only the users of the operating system it names. `GET /health/live`, `/health/ready`, `/health/startup` and `/info`
are served on every listener, `/metrics` only on IPC and the mesh unless configured otherwise. Readiness fails until
every plugin started and from the moment the shutdown begins; the listeners then refuse new calls with 503 and
`kortex-rejection: drain` and let the calls that already arrived finish within the drain timeout. A call whose
deadline leaves less than `minimumDeadline` is refused with 504 and `kortex-rejection: deadline` before any work.

Every listener admits calls before their body is read. An adaptive limit per listener finds how many calls it serves
at once from the time its handlers take; past it, calls are refused with 503, `kortex-rejection: overload` and a
`Retry-After` of one to three seconds, `sheddable` calls first and `critical-plus` calls such as the probes and
heartbeats last, from permits held back for them. Streams take permits of their own, and a call whose deadline is
shorter than its operation usually takes is refused with 504. A caller on the mesh or over IPC sends the criticality
of a call in `kortex-criticality`, and the calls a handler makes carry it on:

```kotlin
server {
    mesh {
        admission {
            mode = AdmissionMode.Observe
            maxLimit = 4_096
        }
    }
}
```

## A mesh

```kotlin
val payments = service(scope = applicationScope, dispatcher = Dispatchers.IO) {
    identity {
        name = "payments"
        version = "2.1.0"
    }
    server {
        mesh {
            port = Port(9443)
            tls = paymentsMeshContext
        }
        ipc { address = IpcAddress.Named(IpcName("payments")) }
    }
}

val orders = service(scope = applicationScope, dispatcher = Dispatchers.IO) {
    identity {
        name = "orders"
        version = "1.4.0"
    }
    install(Clients) {
        tls = ordersMeshContext
        target("payments") {
            mesh(host = "10.0.0.7", port = Port(9443))
            ipc(IpcAddress.Named(IpcName("payments")))
        }
    }
}
val clients = checkNotNull(orders.plugin(Clients))
val charges = PaymentsChargesClient(clients.api("payments"))
when (val result = charges.createCharge(order)) {
    is PaymentsCreateChargeResult.Created -> confirm(result.body)
    is PaymentsCreateChargeResult.Other -> report(result.status, result.body.title)
    is PaymentsCreateChargeResult.Unexpected -> report(result.status)
    is PaymentsCreateChargeResult.Malformed -> report(result.status, result.reason)
    is PaymentsCreateChargeResult.Failed -> retryLater(result.failure)
}
```

`PaymentsChargesClient` stands for a client that kapi generated from the OpenAPI document of `payments`.

The mesh listener requires the client certificate of every peer and authorizes it, such as by the SPIFFE ids of its
trust domain; the client authorizes the server it reaches the same way. `Clients` sends a call to one instance of the
service it names: over IPC when an instance runs on the same host, otherwise on the mesh, and streams of server-sent
events and upgrades over the mesh only. It balances by the power of two choices or round robin, leaves out an
instance whose calls failed several times in a row for a while, unless it is the last one, and sends the trace and
the deadline of the calling coroutine along as `traceparent`, `tracestate` and `kortex-deadline`, which the listeners
put into the coroutine context of the call; the mesh and IPC listeners cancel a call when its deadline passes and
answer it with 504. `api(service)` builds a client of kapi for the generated operations of a
service with the meters, the tracer and the default retries and circuit breaker of kapi. Until the control plane
arrives, the endpoints are static or come from a `Discovery` of the application.

## etcd

```kotlin
val controlPlane = service(scope = applicationScope, dispatcher = Dispatchers.IO) {
    install(Etcd) {
        tls = etcdClientContext
        client {
            endpoints("https://etcd-0.internal:2379", "https://etcd-1.internal:2379", "https://etcd-2.internal:2379")
            timeouts {
                call = 2.seconds
                keepAliveTime = 10.seconds
                keepAliveTimeout = 3.seconds
            }
        }
    }
}
```

`Etcd` opens the `EtcdClient` of kvant for its service. etcd is reached only over TLS 1.3 with the context the
application hands in, which must not trust the trust store of the JDK, must verify the members by their host names or
an authorizer and must offer h2; the service authenticates by the certificate of that context, whose common name etcd
takes as its user, or by a password in a `SecretText`. A description that switches plaintext on fails the start. The
start reads the key `/kortex/` once, so that a user etcd does not know or that may not read fails the start and not
the first call. Every call returns its failures as values; a write that reached etcd but whose answer was lost is
reported as unknown and never sent again, and the control plane answers it with the code `indeterminate`.

etcd itself is run by the operator: three or five members, peer and client TLS, `--client-cert-auth`, authentication
enabled and a role for the users of Kortex that grants read and write on the prefix `/kortex/` only. A member that
hangs instead of failing costs a read no more than the `attempt` timeout of kvant, 5 seconds by default, before the
read goes to another member, and the keepalives and watches of the service move away from it once it stops answering;
a write that reached it fails as unknown after the call deadline, 15 seconds by default. Set `attempt` and the call
deadline well below the time to live of the instances, and give that time to live room for the longest pause of a
member: a leader of etcd that comes back from a pause revokes the leases that expired in its own view.

## An authority

```kotlin
val own = ownIdentity(crypto = primitives, certificate = root, signer = hsm, subject = trustDomain.idOf("service", "authority"))
val authority = service(scope = applicationScope, dispatcher = Dispatchers.IO) {
    install(Server) {
        mesh { port = Port(9443); tls = meshContextOf(own) }
        bootstrap { port = Port(9444); tls = bootstrapContextOf(own) }
    }
    install(Etcd) { tls = etcdClientContext; client { endpoints(*etcdEndpoints) } }
    install(Authority) {
        crypto = primitives
        certificate = root
        signer = hsm
        trustDomain = "prod.example"
        record(own.certificate)
    }
}
val token = checkNotNull(authority.plugin(Authority)).token("orders")

val enrolled = enroll(primitives) {
    host = "authority.prod.example"
    trustDomain = "prod.example"
    anchors = listOf(root)
    this.token = handedOverToken
}
```

`Authority` issues the X.509-SVIDs of a trust domain with a certificate authority of krypt; its key stays behind the
signer of the application, such as an HSM. A service without a certificate enrolls on the bootstrap listener of the
authority with a single-use join token and the certificate of the authority, which come together, so that the TLS of
its first call is verified, and to the SPIFFE id of the authority only. The authority keeps a token only as a digest
under a lease of etcd and consumes it in the transaction that checks it; a token whose consumption etcd may or may not
have applied counts as used. A service renews its certificate over the mesh with `renew`, for the SPIFFE id it calls
as, and hands the new key to its TLS contexts with `TlsContext.rotate`. Every instance with the signer issues alike,
since the certificates, the revocations and the tokens live in etcd; the instance that holds a mutex of etcd publishes
the revocation lists, each fenced by the revision of that mutex. A certificate is issued only for a certification request whose signature proves
its key, and only for a SPIFFE id that comes from the token or the caller, never from the request. Short validities,
an hour by default, take the place of revocation checks on the mesh.

## A control plane

```kotlin
val controlPlane = service(scope = applicationScope, dispatcher = Dispatchers.IO) {
    install(Server) { mesh { port = Port(9443); tls = meshTls } }
    install(Etcd) { tls = etcdClientContext; client { endpoints(*etcdEndpoints) } }
    install(ControlPlane) {
        trustDomain = "prod.example"
        admin("spiffe://prod.example/service/operator")
    }
}
```

`ControlPlane` keeps the registry of a mesh in the manner of Kubernetes in etcd: the instances of the services, which
live under a lease of etcd as long as they send heartbeats, the endpoint slice of every service with its ready
instances, and the roles, role bindings and access policies. Every resource carries a resource version, the revision
of etcd it was last written at; a write names it to replace exactly that version, and a list, read page by page at one
revision, followed by a watch from that revision sees every change. Any number of instances of the control plane share
one etcd and serve alike. The API of `control-plane.yaml` is served on the mesh
only and authorized for the SPIFFE id of every caller: an instance is written only by the service it names, every
service of the trust domain reads the endpoints and the access policies, and everything else needs an admin or a role
binding. The instance that holds a mutex of etcd runs the endpoint controller, which acts on every change of the
instances, writes the slices fenced by the revision of that mutex and stops the moment the session of the mutex ends;
`Registry.isLeading` tells whether an instance leads.

Cells federate under one offline root that signs an intermediate per cell, constrained to the trust domain of that
cell. With `federationRoots` and `crypto`, a control plane accepts the `trustbundles` of other cells only when they
chain to a root and are constrained to their trust domain. For every `peering` its leader fetches the bundle of the
peer's authority and the endpoint slices of the services the peering `imports` through `Clients`, marks them stale
after half of `importTtlSeconds` without an answer and removes them after it. A control plane lists to a peer only
its own slices of the services the peering `exports`. An access policy lets the instances of other cells call only
when it names their cells in `cells`.

## Coordination

`Coordination` of `kortex-core` lets the instances of one service agree: a lease elects one holder at a time and
gives every tenure a fence larger than every fence before, a claim lets the holder of a fence do a piece of work at
most once, and records keep small texts that only the holder of a fence writes. In a mesh the agent contributes it
under `Coordinations`, served by the control plane on etcd through the API `coordination` of `control-plane.yaml`, and
the control plane contributes one to its own service directly; leases, claims and records belong to the service of
the caller, which no other service sees. A service on its own has none. A plugin uses it from its `started` block.

## Scheduling

```kotlin
val reports = service(scope = applicationScope, dispatcher = Dispatchers.IO) {
    install(Scheduling) {
        zone = TimeZoneContext.System.get("Europe/Berlin")
        job(JobId("nightly-report"), cron(nightly)) { buildReport() }
        job(JobId("cache-refresh"), every(5.minutes), isCoordinated = false) { refreshCache() }
    }
}
```

`Scheduling` of `kortex-plugin-kron` runs a scheduler of kron in the scope of its service, with the clock, the time
source, the randomness and the telemetry of the pipeline and in UTC unless another zone is set. It schedules the jobs
of its configuration and those other plugins contribute under `ScheduledJobs`, checks the readiness of the service as
degrading by default and drains its runs on shutdown. With a coordination, a scheduler campaigns for a lease of its
name: the coordinated jobs run only on the instance that leads, and every fire first claims its job and the time it
was due under the fence of the lead, so that it runs at most once in the whole service, also while the lead changes
hands. A fire that could not be claimed is skipped and reported as `SchedulingEvent.Skipped`; a fire due while the
lead changes hands may be late by up to `leadership`. Cron and one-time triggers fall due at the same moment on every
instance; an interval counts from the start of the instance that leads. `CoordinationMode.REQUIRED` refuses to start
without a coordination and `LOCAL` runs every job on every instance.



## An agent

```kotlin
val enrolled = enroll(primitives) {
    host = "authority.prod.example"
    service = "control-plane"
    trustDomain = "prod.example"
    anchors = listOf(root)
    token = joinToken
}
val credentials = MeshCredentials.of(primitives, enrolled.getOrThrow())
val found = MeshDiscovery()
val orders = service(scope = applicationScope, dispatcher = Dispatchers.IO) {
    identity { name = "orders"; version = "1.4.0" }
    install(Server) { mesh { port = Port(9443); tls = credentials.server } }
    install(Health)
    install(Clients) {
        tls = credentials.client
        discovery = found
        target("control-plane") { mesh(host = "control-plane.prod.example", port = Port(9443)) }
        target("authority") { mesh(host = "control-plane.prod.example", port = Port(9443)) }
    }
    install(Agent) {
        crypto = primitives
        this.credentials = credentials
        discovery = found
        host = "10.0.0.7"
    }
}
```

`Agent` runs in every instance of a service like a kubelet. It registers the instance with the control plane under its
instance id, with its mesh listener and, when it names its host, its IPC listener, sends a heartbeat every three
seconds, registers again when the control plane lost the instance and reports it ready once its watches are synced and
the readiness of `Health` is not down. It lists and watches the endpoint slices and fills the `MeshDiscovery` of the
clients, so that `clients.api("payments")` balances across the ready instances of payments, over IPC when one runs on
the same host; an instance the control plane lost stays in the slices as stale for a while and is used only when no
other is left. It lists and watches the access policies and lets a caller through the mesh listener only when it is an
instance of the same service or a policy for this service names its service as a source; every other call is
answered with 403. It renews the certificate of the service at half of its lifetime, give or take a tenth, tries again
with growing pauses, and hands the new one with its anchors to the TLS contexts of `MeshCredentials` without a restart;
it reads the anchors of the mesh every five minutes, so that the authority can rotate its certificate, and reports
`mesh_certificate`. It marks the instance as terminating while the service announces its shutdown.

The control plane runs no agent; the other services reach it and the authority through static targets of their
clients. Any number of independent services, such as orders, payments and billing, share one mesh: each enrolls with a
token for its own SPIFFE id, scales by starting more instances, and is reachable from another service only once an
access policy allows it.

## Configuration

A service is configured in code, or from files through `kortex-application`. Every plugin has a section, a model of
[konfig](https://github.com/davils-com/konfig) under the key of its id, and `application` reads them from
`application.yaml`, the files of the active profiles, the environment and the command line:

```kotlin
fun main(arguments: Array<String>): Unit = runBlocking {
    val exit = application(arguments.toList(), this) {
        name = "orders"
        version = "1.0.0"
        sections(ServerSection, EtcdSection, PostgresSection)
        service { settings ->
            identity { name = "orders"; version = "1.0.0" }
            install(Server, settings[ServerSection])
            install(Postgres, settings[PostgresSection]) { database { pool { maxSize = 20 } } }
            install(Kontext) { profile = if (settings.isMock) Profiles.MOCK else Profiles.LIVE }
        }
    }
    print(exit.output)
    System.err.print(exit.errors)
    exitProcess(exit.code)
}
```

```yaml
postgres:
  endpoint: { host: db.internal, database: orders }
  user: orders
  password: ${file:postgres/password}
  tls:
    anchors: [postgres/ca.pem]
```

```bash
orders --config /etc/orders --config /etc/orders.d --profile production --secrets /run/secrets
```

Each layer overrides the one before: `application.yaml` of every `--config` directory in order, then
`application.<profile>.yaml` of every `--profile`, then the environment, such as `KORTEX_POSTGRES_POOL__MAXSIZE`,
then `--set postgres/pool/maxSize=30`; what the code sets on a plugin overrides them all. A secret is a reference,
`${env:NAME}` or `${file:name}` below `--secrets`, never a value; key material lies there as well, and a secret file or
a private key that others may read is refused. The profile `production` refuses the profile `mock`, a section that
turns TLS off and a secret written as plain text. `--check` validates everything and ends, `--print-config` shows the
effective configuration with every secret masked and its fingerprint, `--explain postgres/pool/maxSize` shows a
value and where it came from, and `--schema <directory>` writes the schema and documentation of every section.

While a service runs, the control plane can change a section through a `config`, a JSON merge patch that `tunable`
applies over the configuration the service started with and refuses when the result is invalid or reaches a secret.
A config with `staged` reaches one canary instance first and then the shares of its steps; it moves on only when
every instance it covers applied the patch and falls back to the patch before as soon as one refuses it.

Feature flags come from the `flags` of the control plane, read through the plugin `Flags`:

```kotlin
val checkout = Flag.bool("new-checkout", default = false)
val flags = service.plugin(Flags)
if (flags.valueOf(checkout, subject = user.id)) newCheckout() else oldCheckout()
```

The first rule whose versions, cells, regions and zones name the evaluation and whose share draws its instance or
subject chooses the value; otherwise the fallback of the flag applies, and the default of the code without one.

## Architecture

- **Monolith.** One service with its public listener, optionally an IPC listener, and the standard plugins: health,
  readiness, liveness, startup, info and metrics, documented in `kortex-server/src/main/openapi/openapi.yaml`.
- **Mesh.** etcd of three or five members holds the state; two or more instances of the control-plane service run
  the API server and the authority on it, and only they reach etcd. Every other service runs the agent: it enrolls
  with a single-use join token against a pinned authority, renews its certificate over mutual TLS, registers its
  instance, keeps its lease, reports its readiness, enforces the access policies on its mesh listener and coordinates
  its instances through the control plane. Clients watch the endpoints of the services they call and balance across
  the ready ones, preferring IPC on the same host.
- **Plugins.** Optional integrations live in `kortex-plugin/`: Postgres, Redis and kron. Logging through kheck, dependency
  injection through kontext and the configuration through konfig are part of `kortex-core`.

## Security

Kortex assumes that every request, peer, certificate, token and message may come from an attacker.
[SECURITY.md](SECURITY.md) describes the threat model, the known limitations and how to report a vulnerability.

## Building

```bash
./gradlew check
```

It needs JDK 25 and network access. [AGENTS.md](AGENTS.md) holds the rules every change follows and
[CONTRIBUTING.md](CONTRIBUTING.md) how a change gets in.

```bash
./gradlew :kortex-benchmark:benchmark
```

runs the throughput benchmarks of `kortex-benchmark` with JMH: reads and writes of the registry of the control plane
on the etcd in memory, and calls between two services over mutual TLS and over IPC. `smokeBenchmark` runs them briefly.

## License

Copyright 2026 Davils. Licensed under the [Apache License, Version 2.0](LICENSE).
