# kortex

Kortex is the service framework of [Davils](https://davils.com) for Kotlin on the JVM. A service is assembled from
addons of [Kaddon](https://github.com/davils-com/kaddon): addons depend on each other, extend each other at declared
points and are validated together before anything starts. The same service runs alone as a monolith or as one of many
in a mesh, where services find each other, scale horizontally and talk mutual TLS over the network or HTTP over local
IPC. Control planes in the manner of Kubernetes watch over the life of the mesh and keep its state in
[etcd](https://etcd.io), reached through [kvant](https://github.com/davils-com/kvant), and issue its certificates; a
mesh never runs without etcd, while a service on its own never needs it. Every API is generated from an OpenAPI 3.2
document by [kapi](https://github.com/davils-com/kapi).

Kortex is built on [Kore](https://github.com/davils-com/kore), [Kaddon](https://github.com/davils-com/kaddon),
[krypt](https://github.com/davils-com/krypt), [Konnect](https://github.com/davils-com/konnect),
[kapi](https://github.com/davils-com/kapi), [kollect](https://github.com/davils-com/kollect),
[Knot](https://github.com/davils-com/knot), [konfig](https://github.com/davils-com/konfig),
[katalog](https://github.com/davils-com/katalog), [kheck](https://github.com/davils-com/kheck),
[kontext](https://github.com/davils-com/kontext), [konfetti](https://github.com/davils-com/konfetti) and
[kontinuity](https://github.com/davils-com/kontinuity), and it is built for critical infrastructure: TLS 1.3 is on,
the mesh authenticates every peer, nothing blocks a thread and nothing is read from or written to the file system,
except by `launch`, the optional entry point of a process, which reads the configuration from directories it confines,
and by the addon `FileSystem` below the directories its configuration names.
It is published under the [Apache License 2.0](LICENSE).

| Module | Artifact | What it holds |
|---|---|---|
| `kortex-core` | `com.davils:kortex-core` | `kortex { }`, a service made of addons with its shutdown and failure handler; `launch`, its entry point with the command line, files, secrets and the guardrails of production; the addons `Logging`, `Process`, `Kontext` and `Flags`; sections that configure an addon, coordination, trace context, deadlines and criticality |
| `kortex-network` | `com.davils:kortex-network` | The addon `Server` with a public, a mesh, an IPC and a bootstrap listener, adaptive admission and drain, and `Health`, `Info` and `Metrics`; the addon `Clients`, calls to other services balanced across their instances with timeouts, retries under a budget and an adaptive throttle; `enroll` and `renew`; the contracts of the mesh |
| `kortex-control-plane` | `com.davils:kortex-control-plane` | The addon `ControlPlane`, the registry of a mesh with instances, endpoints, fleets, drains, access policies, rollouts, configs and flags; the addon `Authority`, its certificate authority; the addon `Etcd`, the only way to etcd |
| `kortex-agent` | `com.davils:kortex-agent` | The addon `Agent` in every service of a mesh: it renews the certificate, registers the instance, sends its heartbeats, follows an order to drain, fills the discovery of the clients, enforces the access policies and brings the coordination |
| `kortex-addon-filesystem` | `com.davils:kortex-addon-filesystem` | The addon `FileSystem`: directories of the disk as confined, bounded mounts of katalog, read-only unless configured otherwise |
| `kortex-addon-config` | `com.davils:kortex-addon-config` | The addon `Config`: changed files of `launch` while the service runs, and the live configurations of the application |
| `kortex-addon-postgres` | `com.davils:kortex-addon-postgres` | The addon `Postgres` on kostgres: transactions, replicas, migrations, notifications, the outbox, Exposed and a coordination in the database |
| `kortex-addon-redis` | `com.davils:kortex-addon-redis` | The addon `Redis` on kredis: a server, a cluster or Sentinel, with caches, subscriptions, queues, locks, rate limits and idempotency |
| `kortex-addon-job` | `com.davils:kortex-addon-job` | The addon `Jobs` on kron: scheduled jobs on every instance or on one at a time, claimed before each run |
| `kortex-addon-auth-service` | `com.davils:kortex-addon-auth-service` | The addon `Auth` of an auth service: users of many tenants, registration, login with a second factor or a passkey, OAuth 2 and OpenID Connect, roles and permissions, administration and audit |
| `kortex-addon-auth-guard` | `com.davils:kortex-addon-auth-guard` | The addon `AuthGuard` of every other agent: it checks the tokens of users and what they may do, without a call to the auth service |
| `kortex-testing` | `com.davils:kortex-testing` | `withTestService`: a service started for one test and stopped afterwards; `withTestIssuer`: an auth service that signs tokens of users nobody had to register |
| `kortex-bom` | `com.davils:kortex-bom` | The bill of materials of every module |

`kortex-example` is not published: it is [a whole mesh to run and to copy from](#the-example).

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
}
```

## A service

```kotlin
val Greeter = createAddon<Greetings>(id = "com.acme.greeter") {
    requires(Server)
    val greetings = CompletableDeferred<Greetings>()
    val routes = GreeterRoutes(GreeterApi { greetings.await() })
    extend(Routes, RouteContribution(setOf(Exposure.Public), listOf(routes)))
    start { Greetings(clock).also(greetings::complete) }
    stop { opened -> opened.close() }
}

suspend fun main() {
    val service = kortex {
        identity {
            name = "greeter"
            version = SemanticVersion.parse("1.4.0")
        }
        shutdown { gracePeriod = 20.seconds }
        kaddon {
            install(Logging) { kheck { console() } }
            install(Process)
            server { http { port = Port(8443); tls = serverContext } }
            install(Greeter)
        }
    }
    val ended = service.run()
    exitProcess(ended.fold(onSuccess = { report -> report.exitCode.value }, onFailure = { 70 }))
}
```

`GreeterRoutes` stands for routes that kapi generated from the OpenAPI document of the service.

`kortex { }` runs the setup of every addon and reports every problem at once: an invalid configuration, a missing or
cyclic dependency, an extension of a point nobody declares. Every service has the coordinated shutdown and the failure
handler of Knot, which can be tuned but not switched off. What reaches outside comes from an addon: `Logging` writes
the log, `Process` ties the service to the signals and the uncaught exceptions of the JVM. `start()` starts the addons
in the order in which they require each other and hands each one its scope, the dispatcher, the events, the meters, the
clock, the randomness and the shutdown through its context. When one fails, every addon that started is stopped again;
a start that is cancelled stops none of them, so let it end instead of putting a time limit around it.
`stop()` runs the shutdown phase by phase and stops the addons in reverse, and `run()` starts the service and returns
once it stopped. The stop of one addon may take two fifths of the grace period, at most 30 seconds, so that one that
hangs keeps neither the others from stopping nor the log from closing; `timeouts { stop = … }` in `kaddon { }` changes
that limit. With `Process`, the process ends with 70 after a fatal failure and after a start that failed; every
other end is told by the exit code of the report, which `main` hands on. An addon of your own that wraps its start in
`explained { }` says in the log and in the exit text of `launch` why it failed, when it throws a
`StartRefusedException`; without it, only the class of the exception is known. `addon(Greeter)` answers the instance of
an addon that runs.

## A monolith

```kotlin
val orders = kortex {
    identity {
        name = "orders"
        version = SemanticVersion.parse("1.4.0")
    }
    kaddon {
        server {
            http {
                port = Port(8443)
                tls = serverContext
            }
            ipc { address = IpcAddress.Named(IpcName("orders")) }
        }
    }
}
orders.start()
```

`server { }` installs the listeners together with `Health`, `Info` and `Metrics`. The public listener speaks TLS 1.3
through the `TlsContext` of krypt the application hands in and negotiates h2 or http/1.1; the IPC listener lets in
only the users of the operating system it names. The section `server` lets only clients with a certificate of
`tls.anchors` through the public listener when it sets `requireClientCertificate`. `GET /health/live`,
`/health/ready`, `/health/startup` and `/info` are served on every listener, `/metrics` only on IPC and the mesh
unless configured otherwise. Readiness fails until every addon started and from the moment the shutdown begins; the
listeners then refuse new calls with 503 and `kortex-rejection: drain` and let the calls that already arrived finish
within the drain timeout. A call whose deadline leaves less than `minimumDeadline` is refused with 504 and
`kortex-rejection: deadline` before any work.

A caller cannot hold a listener by being slow. A connection has three seconds to send its ClientHello and only then
takes one of the `maxHandshakes` a listener runs at once, 256 by default, of which one address gets at most half;
`kortex.server.handshakes.refused` counts the connections that are closed and the handshakes that fail. A connection
that has not sent the headers of its first call within `headersTimeout` of its handshake, 10 seconds by default, is
closed. A call that waits longer than `bodyTimeout` for
more of its body, 30 seconds by default and counted anew with every kibibyte that arrives, is cancelled and answered
with 408; a listener whose callers stream a body with longer pauses sets a longer one. A call is also cancelled when
its connection ends, so work that must outlive its caller belongs into a scope of the addon. Both timeouts hold for
every listener; over IPC `bodyTimeout` bounds the whole body, and the headers of a call have the 45 seconds of Konnect.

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

```
            etcd-1   etcd-2   etcd-3            only the control planes reach etcd
               \       |       /
   control-plane-1  control-plane-2  control-plane-3
   registry, life, fleets, policies, certificates; one of them leads
               |  mutual TLS: heartbeats, watches, policies
      +--------+-----------------+
   ai-1  ai-2  ai-3        payment-1  payment-2  payment-3
   .../service/ai          .../service/payment        one SPIFFE identity per kind
```

A mesh has two kinds of services. A few instances of the **control plane** hold the state of the mesh in etcd, look
after the life of every instance and issue the certificates. Every other service carries the **agent** and covers one
topic, such as payments or the assessment of risks: it is a process of its own with an identity, rights and a fleet of
its own, and it scales by starting more instances. The control plane tells what is missing or too much; starting and
stopping processes is the task of the platform that runs them, such as Kubernetes, Nomad or systemd.

The mesh keeps working without its control planes: the agents call each other from the endpoints, policies and
certificates they hold, while new instances, renewals and coordination wait.

## A control plane

```kotlin
val credentials = ownCredentials(service = "control-plane") {
    crypto = primitives
    certificate = root
    signer = hsm
    trustDomain = "prod.example"
}
val controlPlane = kortex {
    identity {
        name = "control-plane"
        version = SemanticVersion.parse("1.0.0")
    }
    kaddon {
        install(Logging) { kheck { console() } }
        install(Process)
        install(Server) {
            mesh { port = Port(9443); tls = credentials.mesh }
            bootstrap { port = Port(9444); tls = credentials.bootstrap }
        }
        install(Health)
        install(Etcd) {
            tls = etcdClientContext
            client {
                endpoints(
                    "https://etcd-0.internal:2379",
                    "https://etcd-1.internal:2379",
                    "https://etcd-2.internal:2379",
                )
                timeouts { call = 5.seconds }
            }
        }
        install(Authority) {
            crypto = primitives
            certificate = root
            signer = hsm
            trustDomain = "prod.example"
            own = credentials
            admin("spiffe://prod.example/service/operator")
        }
        install(ControlPlane) {
            trustDomain = "prod.example"
            admin("spiffe://prod.example/service/operator")
        }
    }
}
```

`ControlPlane` keeps the registry of a mesh in the manner of Kubernetes in etcd: the instances of the services, which
live under a lease of etcd as long as they send heartbeats, the endpoint slice of every service with its ready
instances, the fleets, and the roles, role bindings and access policies. Every resource carries a resource version, the
revision of etcd it was last written at; a write names it to replace exactly that version, and a list, read page by page
at one revision, followed by a watch from that revision sees every change. When an instance of the control plane stops,
it ends its watches as its drain begins, and their callers go on at another one. Any number of instances of the control
plane share one etcd and serve alike. The API of `control-plane.yaml` is served on the mesh only and authorized for the
SPIFFE id of every caller: an instance is written only by the service it names, every service of the trust domain reads
the endpoints, the access policies and the trust bundles of other cells, and the configs and flags that name it;
everything else needs an admin or a role binding. A watch ends as soon as the right to it is withdrawn. The instance
that holds a mutex of etcd runs the controllers, which act on every change of the instances, write fenced by the
revision of that mutex and stop the moment the session of the mutex ends; `Registry.isLeading` tells whether an instance
leads.

An agent that discovers its peers holds five watches. An instance of the control plane serves `maxWatches` of them,
1,000 by default, which is enough for 200 agents; one service holds at most half of them, and at most a quarter once
half are taken. A watch past that is refused with 429, its agent reads whole lists instead, and the control plane
reports `ControlPlaneEvent.WatchLimitReached`. For more agents run more control planes, or raise `maxWatches` together
with the `streams` of the admission of the mesh listener, 1,024 by default.

To give a running mesh another `cell` or `region`, restart its control planes with it one after the other. The leader
writes the endpoint slices under the new name and keeps the former ones for two minutes, and every agent learns its new
place with the answer to a heartbeat, so that no service has to restart.

An instance asks etcd every three seconds whether what it serves is current. When etcd does not confirm it twice in a
row, which takes at most fifteen seconds after the connection was lost, it ends its watches, answers new ones with 503,
reports `ControlPlaneEvent.CacheOutdated` and is not ready, so that the agents read from another instance. When no
instance has etcd, the agents keep what they know; `kortex.agent.state.age` shows for each kind how long ago the control
plane last confirmed it.

### The life of a mesh

An instance is what its heartbeats say it is. It counts as ready only while it reports so; one that misses its
heartbeats loses its lease and stays in the endpoints as `stale` for two minutes, used only when no other is left; and
when more than half of the ready instances vanish within a minute, the control plane suspects itself and removes
nothing for five minutes.

A `fleet` says how many instances of a service are wanted and how many it needs at least:

```json
{ "metadata": { "name": "payment" }, "replicas": 3, "minReady": 2 }
```

The leader counts the instances that are registered, ready, draining and stale and writes the condition into the
status of the fleet: `met`, `degraded` with fewer ready ones than wanted, `unavailable` with fewer than it needs, or
`surplus`. Every change of it is an event and a log record, and the meters `kortex.controlplane.fleet.instances` and
`kortex.controlplane.fleet.condition` show it to an autoscaler or an alert.

An operator drains an instance with `drainInstance`. The order travels with the answer to its next heartbeat; the
instance leaves the endpoints, serves for the `settle` of its agent, finishes the calls that arrived and ends its
process with exit code 0. An order that would leave a fleet fewer ready instances than it needs is refused, also when
two are given at once. A platform must not restart a process that ended with 0, or a drained instance returns; a
restart on failure is right.

Cells federate under one offline root that signs an intermediate per cell, constrained to the trust domain of that
cell. With `federationRoots` and `crypto`, a control plane accepts the `trustbundles` of other cells only when they
chain to a root and are constrained to their trust domain. For every `peering` its leader fetches the bundle of the
peer's authority and the endpoint slices of the services the peering `imports` through `Clients`, marks them stale
after half of `importTtlSeconds` without an answer and removes them after it. Each peer is asked on its own, has ten
seconds to answer and a share of what the cell takes. A bundle that is refused or does not arrive is an event with its
reason, and the readiness indicator `federation` stays degraded while a peering has no valid bundle. Without
`federationRoots`, the leader removes the bundles and the slices of all other cells. A control plane lists to a peer
only its own slices of the services the peering `exports`; it knows the peer by the service name in its SPIFFE id,
which is `identity`, or `controlPlane` when the target of the clients has the same name. A cell has one peering at
most. An access policy lets the instances of other cells call only when it names their cells in `cells`.

### The authority

`Authority` issues the X.509-SVIDs of a trust domain with a certificate authority of krypt; its key stays behind the
signer of the application, such as an HSM. It may run in the process of the control plane, as above, or in one of its
own that alone reaches the signer. `ownCredentials` issues the certificate of the service that carries it, which has
nobody to enroll with; handed to the addon as `own`, it is recorded, revocable and renewed in place like every other.

A service without a certificate enrolls on the bootstrap listener with a single-use join token and the certificate of
the authority, which come together, so that the TLS of its first call is verified, and to the SPIFFE id of the authority
only. An admin of the authority draws a token for a service with `createJoinToken` on the mesh, or the process of the
authority with `token("payment")`; nobody else can. The authority keeps a token only as a digest with the time it
expires at, which its clock decides, and consumes it in the transaction that checks it; a token whose consumption etcd
may or may not have applied counts as used. A certificate is issued only for a certification request whose signature
proves its key, and only for a SPIFFE id that comes from the token or the caller, never from the request. Short
validities, twelve hours by default, take the place of revocation checks on the mesh. The certificates, the revocations
and the tokens live in etcd, so that every instance with the signer issues alike; the one that holds a mutex of etcd
publishes the revocation lists, each fenced by the revision of that mutex. A list names a revoked certificate until the
first list after its expiry and holds more than 20,000 of them; above about 1,200 it is larger than krypt reads by
default, so a reader sets `X509Limits.maximumBytes`. An instance that cannot publish hands the mutex on, tells it as an
`AuthorityEvent` and counts it, and the health indicator `authority_revocations` is degraded once the published list
expired. The list is served on the mesh only.

The start fails when the certificate of the authority leads to none of its `anchors`, of which there are at most eight,
through its `intermediates`. No certificate outlives the one it was issued with: `kortex.authority.issuer.remaining`
tells how long that is still valid, and the health indicator `authority_issuer` is degraded once less than `validity` is
left. It is degraded too while the signer fails or takes longer than six seconds; the authority then answers 503, so
that a service asks the next instance, and a join token stays usable until a certificate was issued for it.

An authority that etcd takes no write from within three seconds goes on issuing and records those certificates once etcd
is back. When it ends before that, `revoke` no longer knows them by their serial number; hand it the certificate itself
instead.

The key of an authority changes in three steps, each on every instance before the next one: hand out the old and the new
anchor with a higher `bundleSequence`, switch to the new `certificate` and `signer`, and take the old anchor away with a
higher `bundleSequence` once the last certificate of the old key expired. Revocations of certificates of the old key end
with the second step: the authority refuses to revoke them, and its new list speaks only for the new key. Revoke what
you have to before it and keep the last list of the old key for your own validators, or take the old anchor away at
once when the old key or a certificate of it is not to be trusted any more.

### etcd

`Etcd` opens the `EtcdClient` of kvant for its service. etcd is reached only over TLS 1.3 with the context the
application hands in, which must not trust the trust store of the JDK, must verify the members by their host names or
an authorizer and must offer h2; the service authenticates by the certificate of that context, whose common name etcd
takes as its user, or by a password in a `SecretText`. A description that switches plaintext on fails the start. The
start reads the key `/kortex/` once, so that a user etcd does not know or that may not read fails the start and not
the first call. Every call returns its failures as values; a write that reached etcd but whose answer was lost is
reported as unknown and never sent again, and the control plane answers it with the code `indeterminate`.

etcd itself is run by the operator: three or five members, peer and client TLS, `--client-cert-auth`, authentication
enabled and a role for the users of Kortex that grants read and write on the prefix `/kortex/` only. A member that hangs
instead of failing costs a read no more than the `attempt` timeout, 2 seconds by default, before the read goes to
another member, and the keepalives and watches of the service move away from it once it stops answering; a write that
reached it fails as unknown after the call deadline, 5 seconds by default. In the DSL the defaults are those of kvant, 5
and 15 seconds: set `call = 5.seconds` there, since a caller on the mesh waits 10 seconds for its answer. Set `attempt`
and the call deadline well below the time to live of the instances, and give that time to live room for the longest
pause of a member: a leader of etcd that comes back from a pause revokes the leases that expired in its own view.

#### Restoring etcd from a backup

Restore with `etcdutl snapshot restore --bump-revision 1000000000 --mark-compacted`. The revision then goes on from a
larger one than ever before, so that every resource version, watch and fence of the time before the restore stays
valid or is refused, and every control plane and agent reads the restored state by itself.

Without these options the revision goes back to the one of the backup. A running control plane notices within a few
seconds that etcd answers with a smaller revision or as another cluster: it reports `ControlPlaneEvent.CacheRewound`
with both revisions, cancels its watches and is not ready until it read etcd again. An agent whose connection only fell
silent opens another watch after 30 seconds, and the control plane cancels a watch from a revision etcd does not have
yet, so that the agent lists again. Neither can be told apart from an ordinary gap once the restored etcd has passed the
revision an agent or a control plane saw last; restart every control plane and then every agent in that case.

What was written after the backup is gone whatever the options are:

- A fence of the time before may be larger than the ones etcd hands out now when the revision went back, so that a
  store of your own that compares fences refuses the new holder. `--bump-revision` prevents it.
- A certificate revoked after the backup counts as good again. Revoke it once more, or wait until it expired.
- A join token used after the backup can be used again until it expires. Withdraw or let expire what was handed out.
- An instance registers again with its next heartbeat; a policy, role, rollout or fleet has to be applied again.

## An agent

```kotlin
val enrolled = enroll(primitives) {
    hosts = listOf("control-plane-1.prod.example", "control-plane-2.prod.example", "control-plane-3.prod.example")
    service = "control-plane"
    trustDomain = "prod.example"
    anchors = listOf(root)
    token = joinToken
}
val issued = checkNotNull(enrolled.getOrNull()) { "Not enrolled: ${enrolled.failureOrNull()}" }
val credentials = MeshCredentials.of(primitives, issued)
val found = MeshDiscovery()
val payment = kortex {
    identity {
        name = "payment"
        version = SemanticVersion.parse("1.0.0")
    }
    kaddon {
        install(Logging) { kheck { console() } }
        install(Process)
        install(Server) { mesh { port = Port(9443); tls = credentials.server } }
        install(Health)
        install(Clients) {
            tls = credentials.client
            discovery = found
            target("control-plane") {
                mesh(host = "control-plane-1.prod.example", port = Port(9443))
                mesh(host = "control-plane-2.prod.example", port = Port(9443))
                mesh(host = "control-plane-3.prod.example", port = Port(9443))
            }
        }
        install(Agent) {
            crypto = primitives
            this.credentials = credentials
            discovery = found
            authority = "control-plane"
            host = "10.0.0.7"
        }
        install(Payment)
    }
}
```

`Agent` runs in every instance of a service like a kubelet. It registers the instance with the control plane under its
instance id, with its mesh listener and, when it names its host, its IPC listener, sends a heartbeat every three
seconds, registers again when the control plane lost the instance and reports it ready once its watches are synced and
the readiness of `Health` is not down. It lists and watches the endpoint slices and fills the `MeshDiscovery` of the
clients. It lists and watches the access policies and lets a caller through the mesh listener only when it is an
instance of the same service or a policy for this service names its service as a source; every other call is answered
with 403. A policy that names operations opens exactly those: the operations and WebSocket channels of the generated
routes a `RouteContribution` carries by their names, and routes an addon writes itself by the `operation` of their
contribution. A route without a name stays closed to the sources of such a policy. It renews the certificate of the
service at half of its lifetime, give or take a tenth, tries again with pauses that grow up to five minutes, also after
the certificate expired, and hands the new one with its anchors to the TLS contexts of `MeshCredentials` without a
restart; it reads the anchors of the mesh every five minutes, so that the authority can rotate its certificate, and
reports `mesh_certificate`. When the control plane refuses the instance, such as for a zone it does not know, the agent
publishes `AgentEvent.RegistrationRefused` with the status and the code, and an instance that was never confirmed does
not get ready, so that a rollout stops before it replaces the instances that work; an instance that was confirmed once,
and every instance while the control plane does not answer, stays ready. It marks the instance as terminating while the
service announces its shutdown, and it starts that shutdown itself when the control plane orders the instance to drain.
The instance then keeps serving for `settle`, two seconds by default, before its listeners drain, so that a caller that
has not read the change yet loses no call; the grace period of the shutdown must grant that time.

The control plane runs no agent; the other services reach it and the authority through static targets of their
clients. Any number of kinds of services share one mesh: each enrolls with tokens for its own SPIFFE id and is
reachable from another service only once an access policy allows it.

## Calls between services

```kotlin
val Payment = createAddon<Bookings>(id = "com.acme.payment") {
    requires(Server)
    val clients = requires(Clients)
    start { Bookings(risks = AiAssessmentsClient(clients.get().api("ai"))) }
}

when (val result = risks.assess(request)) {
    is AiAssessResult.Ok -> decide(result.body)
    is AiAssessResult.ServiceUnavailable -> retryLater(result.body)
    is AiAssessResult.Unexpected -> report(result.status)
    is AiAssessResult.Malformed -> report(result.status, result.reason)
    is AiAssessResult.Failed -> retryLater(result.failure)
}
```

`AiAssessmentsClient` stands for a client that kapi generated from the OpenAPI document of `ai`.

The mesh listener requires the client certificate of every peer and authorizes it, and the client authorizes the
server it reaches the same way: an instance must carry the SPIFFE id of the service that was called, so a target that
reaches a service under another name, such as an authority within the control plane, sets `identity`. `Clients` sends
a call to one instance of the service it names: over IPC when an instance runs on the same host, otherwise on the
mesh, and streams of server-sent events and upgrades over the mesh only. It balances by the power of two choices or
round robin, prefers the own zone, cell and region, leaves out an instance whose calls failed several times in a row
for a while, unless it is the last one, leaves out one that is overloaded or drains for the `Retry-After` it asked
for, and repeats a call on an instance it did not try yet: at once when another healthy one is left, and after the
`Retry-After` of the instance that refused it otherwise. It sends the trace, the criticality and the deadline of the
calling coroutine along, which the listeners put into the coroutine context of the call; the mesh and IPC listeners
cancel a call when its deadline passes and answer it with 504.

A host that is gone refuses nothing, it only never answers. `timeouts { connect = 3.seconds; answer = 10.seconds }`,
the defaults, bound how long an attempt waits for a connection and for an answer to begin; a silent instance counts as
failed, and a call that may be repeated goes to the next one. The limit of the answer starts anew with every part of
the body that is sent, so a steady upload may take longer; a body whose source stops ends the call and does not count
against the instance. An instance also counts as failed when the deadline or the timeout of a call passes before that,
as long as it had at least 250 ms to begin its answer. A connection that went silent, such as after a failover of a
firewall, is left once no call over it was answered for the length of `answer`: the next call opens a new one, and
running calls finish where they are.

## Coordination

`Coordination` of `kortex-core` lets the instances of one service agree: a lease elects one holder at a time and
gives every tenure a fence larger than every fence before, a claim lets the holder of a fence do a piece of work at
most once, and records keep small texts that only the holder of a fence writes. In a mesh the agent contributes it
under `Coordinations`, served by the control plane on etcd through the API `coordination` of `control-plane.yaml`, and
the control plane contributes one to its own service directly; leases, claims and records belong to the service of
the caller, which no other service sees. A service on its own has none. An addon reaches it through
`serviceExtensions()`, once the service started. A claim is forgotten after its retention, at most 30 days; what must
never happen twice needs a record. The payments of the example book under one lease per idempotency key and write down
their intention before and the booking after, so that three instances that get the same call at once book it once.

Outside of a mesh the addon `Postgres` brings a coordination in its database, and `Jobs` can agree through files alone.

## Files, databases and jobs

These addons connect a service to what it needs besides other services. Each is an artifact of its own, has a section
for `launch` and contributes its health, its meters and its log. Add what the service uses:

```kotlin
dependencies {
    implementation(platform("com.davils:kortex-bom:<version>"))
    implementation("com.davils:kortex-addon-filesystem")
    implementation("com.davils:kortex-addon-postgres")
    implementation("com.davils:kortex-addon-job")
}
```

```kotlin
kaddon {
    install(FileSystem, settings[FileSystemSection])
    install(Config, settings[ConfigSection]) { follow(settings) }
    install(Postgres, settings[PostgresSection])
    install(Redis, settings[RedisSection]) { impact = Impact.Degrading }
    install(Jobs, settings[JobsSection]) {
        uses(Postgres)
        job(JobId("ledger.close"), every(1.hours)) {
            action { checkNotNull(addon(Postgres)).database.closeLedger(scheduledAt) }
        }
    }
}
```

```yaml
filesystem:
  mounts:
    migrations: { directory: /etc/orders/migrations }
postgres:
  applicationName: orders
  endpoint: { host: postgres.internal, database: orders }
  credentials: { user: orders, passwordFile: postgres }
  owner: { user: orders_owner, passwordFile: postgres-owner }
  tls: { anchors: [store-ca.pem] }
  migrations: { mode: Migrate, mount: migrations }
  outbox: { enabled: true }
redis:
  addresses: ["redis.internal:6379"]
  credentials: { user: orders, passwordFile: redis }
  tls: { anchors: [store-ca.pem] }
  caches: { receipts: { near: true } }
jobs:
  jobs: { ledger.close: { cron: "0 * * * *", timeout: 10m } }
```

### Files

`FileSystem` opens the directories it is told as mounts of [katalog](https://github.com/davils-com/katalog), and its
instance is the `FileSystem` of katalog. A path such as `migrations://V1__create.sql` never leaves its mount, also not
through a link. The start is refused when a directory is missing, may be written by more accounts than expected or
overlaps with `--secrets`. The other addons reach files only through it.

### Configuration at runtime

`Config` reads the files of `launch` again in an interval and hands a valid change to the sections that take one while
they run. A file that is not valid any more is refused as a whole, the last good values stay, and the health is
degraded until it is repaired. What is only read at the start is reported as waiting for a restart, and so is a value
that was removed from a file: write the value you want instead of deleting it. A config of the control plane wins over
a file. In a mesh leave out the section with the join token, which serves only once: `follow(settings, except =
setOf(EnrollmentSection))`. The application opens its own typed configurations from a mount with
`configuration(definition)`.

### Postgres

`Postgres` opens a `PostgresSession` with the database, the migrator, the notifier, the outbox and Exposed, each only
when it is switched on. TLS is on and trusts only the anchors of the configuration; passwords and certificates are read
again while the service runs. Migrations come from a mount, the classpath or the code and run as the owner of the
schema, so that the account of the service needs no right to change it. The outbox publishes a message at least once,
and the application or another addon brings the publisher. `postgres("reporting")` describes a second database.

`coordination { }` lets the instances of a service agree through the database, without a mesh. It needs synchronous
standbys, because a failover to an asynchronous one can forget the last lease; the start is refused with asynchronous
ones unless the configuration allows them. In a mesh the agent brings the coordination, and a service has only one.

### Redis

`Redis` opens a `RedisSession` for exactly one of a server, a cluster or a primary behind Sentinel. Caches,
subscriptions and queues need a single server, and the configuration refuses them otherwise. A lock or a leader of Redis
saves work but protects no data: after a failover it can have two holders. Use the coordination for that.

### Jobs

A job of `Jobs` is exclusive unless it says otherwise: one instance of the service runs it, elected through the
coordination of the agent, the one of `Postgres`, or a lock on a mount with `exclusivity: Files`. The instance claims
every run before it begins, so a run happens at most once; when the instance dies right after the claim, that run is
lost, and the next one takes place on another instance. A service with exclusive jobs and nothing to agree through does
not start. `JobBoard` lists, schedules, pauses, resumes, starts and cancels jobs, and a tuning of the section `jobs`
switches a job off or changes its cron expression and its timeout on every instance without a restart.

## Users and permissions

People sign in at one service, and every agent checks for itself who calls and what they may do. The service with the
addon `Auth` keeps the accounts in Postgres; every other agent installs `AuthGuard`, which needs no database. The pages
people see are yours: `Auth` offers the API behind them.

### The auth service

```kotlin
kaddon {
    install(Server, settings[ServerSection]) { meshTls = credentials.server }
    install(Postgres, settings[PostgresSection])
    install(Jobs, settings[JobsSection])
    install(Auth, settings[AuthSection])
}
```

```yaml
auth:
  party: { id: example.org, name: Example, origins: ["https://login.example.org"] }
  tenants: { acme: Acme }
  registration:
    mode: Open
    fields:
      - { name: company, required: true }
      - { name: terms, kind: Consent, required: true, version: "2026-12" }
  login: { requireSecondFactor: true }
  clients:
    acme:
      - id: shop
        name: The shop
        redirects: ["https://shop.example.org/callback"]
        scopes: [openid, email, permissions]
        audiences: [orders, payment]
        trusted: true
  agents:
    - { peer: "spiffe://example.org/service/orders", audience: orders, targets: [payment] }
  administration: { exposures: [Public], owners: { acme: auth/owner } }
  mail:
    host: smtp.example.org
    sender: login@example.org
    links:
      verify: "https://login.example.org/verify?tenant={tenant}#{token}"
      reset: "https://login.example.org/reset?tenant={tenant}#{token}"
      invite: "https://login.example.org/join?tenant={tenant}#{token}"
```

The directory `--secrets` holds two files with a line `<id> <32 bytes in base64url>` for every key: `auth/keys`, newest
first, protects the passwords, the personal data and the keys that sign the tokens, and `auth/index` finds unique
values again. **Keep a copy of both apart from the backups of the database.** Without `auth/keys` no password and no
token works any more, and `auth/index` can never be changed.

- **Registration** is open, by invitation, with an approval or closed. A tenant asks for a user name, a mail address
  or a phone number and for any field of its own; `GET /auth/{tenant}/registration` describes them to the frontend.
- **Login** takes a password and then an authenticator app, a passkey or a recovery code, or a passkey alone. Who needs
  a second factor and has none sets it up while signing in. Wrong attempts slow an account and a network down on every
  instance. A device its user signed in with before counts for itself, so nobody can lock another person out.
- **Applications** use OAuth 2.1 and OpenID Connect at `https://login.example.org/auth/{tenant}`: the code flow with
  PKCE, pushed requests, client credentials, refresh tokens that work once, token exchange, introspection, revocation
  and discovery. Access tokens are JWTs signed with ES384 and valid for five minutes.
- **The first owner** of a tenant signs in and sends the code from `owners` to `POST /auth/{tenant}/admin/ownership`.
  There is no default password.
- **A tenant** comes from the configuration or from `AuthSession.createTenant` while the service runs. `suspendTenant`
  closes one without losing anything, within seconds on every instance and in every agent, and `resumeTenant` opens it
  again.

`login`, `passwords`, `registration`, `throttle`, `tokens` and `administration` set the limits of the installation, such
as how long a session lasts or how many wrong attempts are free. The owner of a tenant can make the registration, the
second factor, the length of passwords and the sessions stricter while the service runs, never looser.

An instance keeps no state, so add as many as the logins need. A password check is meant to be expensive, for an
attacker who stole the database as well: `login.parallelism` bounds how many run at once, four by default, and more than
`login.queue` waiting ones are answered with 503. Measured with the images of `kortex-example` over TLS 1.3 on an AMD
Ryzen 9 7950X3D:

| What | One core does |
|---|---|
| A login with a password | about 3 a second, each 0.35 s |
| A call of an agent with its token, role and condition checked | about 4,000 a second |

So an auth service that has to sign in 100 people a second needs some 35 cores for a while; a session that lasts and a
passkey, which needs no such check, take the peak away. One agent answered 38,000 calls a second on 16 connections, 99
of 100 within 1.5 ms, because it asks the auth service for none of them. An attempt that is slowed down costs 3 ms.

### In every agent

```kotlin
install(AuthGuard, settings[AuthGuardSection]) {
    permissions {
        permission("payment.refund") {
            title = "Refund a payment"
            resource = "account"
            attribute("amount", AttributeKind.Number)
        }
    }
}
```

An operation asks for a permission in its OpenAPI document, on the public listener for a browser or an app and on the
mesh for another agent:

```yaml
paths:
  /payments/{key}/refund:
    post:
      security:
        - auth: [payment.refund]
components:
  securitySchemes:
    auth: { type: http, scheme: bearer, bearerFormat: JWT }
```

What depends on the call is checked in the code:

```kotlin
val decision = guard.permissions.check("payment.refund", Resource("account", account, owner = holder)) {
    attribute("amount", amount)
}
if (!decision.isAllowed) return PaymentRefundResponse.Forbidden(refused)
```

`guard.caller()` tells who the call acts for, `permissions.filter` keeps what the caller may see of a list, and
`guard.api("ledger")` calls another agent for the same user with a token of its own; the token of the caller never
leaves the agent. A session that ends and a role that changes count in every agent within seconds. While the auth
service is away the agents go on for `outageTime`, five minutes by default, and then refuse every token.

A role may ask for a strong or a recent login. If only that is missing, the agent answers 401 with
`insufficient_user_authentication` instead of 403, and the app sends its user to `authorize` with `acr_values` or
`max_age`. In the code of an operation the decision has the reason `Unproven`.

A test of an agent needs no auth service and no account. `withTestIssuer` of `kortex-testing` signs the tokens and
tells the agent the roles:

```kotlin
withTestIssuer(tls = issuerTls) { issuer ->
    issuer.role("clerk", permissions = setOf("payment.refund"))
    issuer.give(user = "ada", role = "clerk")
    val token = issuer.token(user = "ada", audience = "payment")
}
```

### Roles

The permissions come from the agents, the roles from each tenant, through `auth-admin.yaml` and without a restart. A
role allows and forbids permissions, includes other roles and may carry conditions, such as an amount, the owner of a
resource, the time, the network or how the user signed in; a rule that forbids beats every rule that allows. A role is
given to a user, a group, an application or an agent, for the whole tenant, a unit of its organisation, a kind of
resource or a single one, and for as long as needed. A policy names roles that exclude each other, roles a second
person has to approve and roles that somebody may take in an emergency, with a reason and an alarm. Nobody gives or
takes a role that can do more than they can themselves. Every change is a version that can be restored, and a new
policy can first run as a trial that only counts what it would refuse.

## Configuration

A service is configured in code, or from files through `launch`, the entry point of a process. Every addon has a
section, a model of [konfig](https://github.com/davils-com/konfig) under a key of its own, and `launch` reads them from
`application.yaml`, the files of the active profiles, the environment and the command line before anything is built:

```kotlin
suspend fun main(arguments: Array<String>) {
    val exit = launch(arguments.toList()) {
        name = "orders"
        version = SemanticVersion.parse("1.0.0")
        sections(LoggingSection, ServerSection, EtcdSection)
        kortex { settings ->
            kaddon {
                install(Logging, settings[LoggingSection]) { kheck { console() } }
                install(Process)
                install(Server, settings[ServerSection])
                install(Etcd, settings[EtcdSection])
            }
        }
    }
    print(exit.output)
    System.err.print(exit.errors)
    exitProcess(exit.code)
}
```

```yaml
etcd:
  endpoints: ["https://etcd-0.internal:2379", "https://etcd-1.internal:2379"]
  tls:
    identity: { certificates: etcd.pem, key: etcd-key.pem }
    anchors: [etcd-ca.pem]
  timeouts: { call: 5s }
```

```bash
orders --config /etc/orders --config /etc/orders.d --profile production --secrets /run/secrets
```

Each layer overrides the one before: `application.yaml` of every `--config` directory in order, then
`application.<profile>.yaml` of every directory for every `--profile` in order, at most 16 files together, then the
environment, such as `KORTEX_ETCD_TIMEOUTS__CALL`, then `--set etcd/timeouts/call=2s`; what the code sets on an addon
overrides them all. A secret is a reference, `${env:NAME}` or `${file:name}` below `--secrets`, never a value; key
material lies there as well, and a secret file or a private key that others may read is refused. The files of a volume
of Kubernetes, links within the volume, are read, and the permissions of the file a link leads to count: a volume of a
Secret needs `defaultMode: 0400` and a process that owns the files. The profile `production` refuses the profile `mock`,
a section that turns TLS off and a secret written as plain text, in a file or with `--set`, where the list of processes
and the shell history show it; other profiles warn about both. The environment may hold a secret itself, such as
`KORTEX_ETCD_PASSWORD`, because `${env:NAME}` reads it from the same place. A profile without a file, apart from
`production` and `mock`, is reported as a warning, since it may be a mistyped name; a start writes its warnings to the
log of the service. Windows does not tell `launch` who may read a file: there it warns instead of refusing, and keeping
the directory of `--secrets` private is up to its access list. `--check` validates everything and ends,
`--print-config` shows the effective configuration with every secret masked and its fingerprint, `--explain
etcd/timeouts/call` shows a value and where it came from, and `--schema <directory>` writes the schema and documentation
of every section and needs no configuration. The exit codes are 0 after an orderly shutdown, 64 for a wrong command
line, 70 for a failure and 78 for a refused configuration.

A directory of `--config` or `--secrets` that is missing is refused. A top-level key of a file that is no section of the
application and a variable that starts like one of a section but sets nothing are warnings that name the likely
spelling; a key that starts with `x-` or `$` is left alone. Kubernetes gives every pod variables for the services of its
namespace, and those of a service named `kortex-enrollment` look like the section `enrollment`: `KORTEX_ENROLLMENT_PORT`
holds `tcp://…` instead of a port, and the start is refused with a message that names the variable. Give the service
another name or set `enableServiceLinks: false` in the pod.

While a service runs, the control plane can change a section through a `config`, a JSON merge patch that `tunable`
applies over the configuration the service started with and refuses when the result is invalid, sets or removes a
secret, names a key the section does not have or changes a field that is only read at the start; the instance then logs
the places it refused, `kortex.tuning.refusals` counts it, and the control plane publishes `ConfigRefused` with the
first instance that refused it. A config for a section the service does not have is neither applied nor refused. A
config with `staged` reaches one canary instance first and then the shares of its steps; it moves on only when every
instance it covers is ready and applied the patch. It falls back to the patch before as soon as one refuses it, and when
an instance it reached fails or vanishes without having said that it stops, after the interval of the steps and at least
twice the time to live of an instance.

Feature flags come from the `flags` of the control plane, read through the addon `Flags`:

```kotlin
val checkout = Flag.bool("new-checkout", default = false)
val flags = service.addon(Flags)
if (flags?.valueOf(checkout, subject = user.id) == true) newCheckout()
```

The first rule whose versions, cells, regions and zones name the evaluation and whose share draws its instance or
subject chooses the value; otherwise the fallback of the flag applies, and the default of the code without one. A flag
of a service has one resource at most; the control plane refuses a second one with 409.

## The example

`kortex-example` runs three control planes on etcd of three members, three agents that assess payments and answer
questions, three that book payments and two where people sign in, each kind with its own identity, rights and fleet.
With Docker:

```bash
./gradlew :kortex-example:installDist
```

```bash
docker compose -f kortex-example/deploy/compose.yaml up --build -d
```

Its operator prepares the certificates, guards etcd, applies the fleets and policies and hands out join tokens. It
also shows and drives the mesh:

```bash
docker compose -f kortex-example/deploy/compose.yaml run --rm operator fleets
```

`fleets` and `instances` show what the control plane sees, `ask how are you` streams an answer of an ai agent,
`book order-0001 12000` books a payment, once however often it is repeated, and `drain payment-1` lets an instance go
unless the fleet needs it. `up -d ai-4` starts a fourth agent, which takes calls at once and turns the fleet into
`surplus`. `docker compose kill` shows how the mesh goes on without an agent, a member of etcd or every control plane.

The payments live in Postgres. A booking and its message in the outbox are one transaction; the relay hands the message
to a publisher that keeps the receipt in Redis, where a later question finds it. An exclusive job closes the period
every minute, on one payment agent at a time. `docker compose kill redis` shows that the bookings go on without the
receipts. A changed `deploy/config/payment/application.yaml`, such as another `cron` of `payment.closing`, takes effect
within seconds.

People pay through the public listener of the same agents. The operator plays the browser, the authenticator app and
the shop of each of them:

```bash
docker compose -f kortex-example/deploy/compose.yaml run --rm operator join ada
```

`join miriam` signs up a second person, and `own ada` makes the first one the owner of the tenant, who describes what
a customer may do. `pay miriam shop-0001 12000` is refused until `trust ada miriam` makes them a customer, needs no new
login after that, and is refused again seconds after `distrust ada miriam`. A customer may pay up to 500 euros at once.
`docker compose kill auth-1` shows that every instance knows the same people.

The model of the ai agents is a rule: `ModelProvider` and `Ledger` are the interfaces a real one implements. A `Ledger`
refuses a key it booked before, finds the entry of a key it booked,
and stops when it is cancelled: a call to it ends after 30 seconds, and the payment stays unresolved until the ledger
finds it. The operator keeps the key of the root in a volume, which only an example may; a mesh in production keeps it
in an HSM behind a `Signer` and lets its platform hand out the join tokens.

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
