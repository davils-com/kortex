# AGENTS.md

Binding rules for every agent and every person working in this repository. Kortex is the service framework of Davils:
a Kotlin kernel on the JVM in the manner of Ktor, in which a service is assembled from plugins that depend on each
other and take everything they need from the pipeline of the service. One service runs alone as a monolith; many
services form a mesh in which they find each other, scale horizontally and speak mutual TLS over the network or HTTP
over the local IPC of Konnect. A control plane in the manner of Kubernetes keeps the state of the mesh in etcd, reached
through kvant, so that no mesh runs without etcd, an authority issues the certificates of the mesh, and every API, the
always-present ones in
`openapi.yaml` included, is generated from an OpenAPI 3.2 document by kapi. Kortex is built on Kore, krypt, Konnect,
kapi, kollect, Knot, konfig, katalog, kheck, kontext, konfetti and kontinuity, follows their rules and never logs: it reports through events, meters,
spans and health, and the plugin `Logging` of the core turns its events into logs. It is published under the Apache
License 2.0 and is built for critical infrastructure, with security and correctness first.

## Repository

| Module | Artifact | Purpose |
|---|---|---|
| `kortex-core` | `com.davils:kortex-core` | The kernel: the service, its identity and lifecycle, plugins with dependencies and contributions, the pipeline plugins read from, the coordinated shutdown, trace context and deadlines. In `configuration`, the configuration of services without I/O: a `Section` turns a model of konfig, read and validated by konfig, into the configuration of its plugin, with TLS contexts and secrets built from key material that `Materials` loads through the `MaterialSource` of the application. In `kontext`, the plugin `Kontext`: a container of kontext on the dispatcher and with the telemetry of the pipeline, the instances of bound plugins as singles, profiles that switch between live and mock variants of a module, its health in the readiness and its close in the release phase; the only way Kortex reaches kontext. In `kheck`, the plugin `Logging`: the events of the service as structured records of kheck; the only code that logs |
| `kortex-server` | `com.davils:kortex-server` | The listeners: the plugin `Server` with a public listener on Netty that terminates TLS 1.3 of krypt with h2 and http/1.1 by ALPN, an IPC listener of Konnect and a bootstrap listener over TLS without client certificates, routes contributed per exposure, the adaptive admission of kontinuity by criticality before the body of a call is read, and drain; the standard plugins `Health`, `Info` and `Metrics` generated from `openapi.yaml` |
| `kortex-client` | `com.davils:kortex-client` | The plugin `Clients`: calls to other services on the mesh with mutual TLS of krypt and over the IPC of Konnect, spread across their instances by weight with round robin or the power of two choices, preferring the own zone, cell and region by the health of each, with outlier ejection, a retry budget and an adaptive throttle of kontinuity shared per service, and the trace, deadline and criticality of the caller sent along |
| `kortex-etcd` | `com.davils:kortex-etcd` | The plugin `Etcd`: the `EtcdClient` of kvant over mutual TLS with the telemetry of the pipeline, a read of its probe key on start, a health indicator of readiness and its release in the shutdown; the only way Kortex reaches etcd |
| `kortex-application` | `com.davils:kortex-application` | The entry point of a service: `application(arguments, scope) { }` with the command line of kore, the configuration of every section from files, profiles, the environment and overrides through the file system of katalog and the store of konfig, secrets and key material from a confined directory, the guardrails of production, `--check`, `--print-config`, `--explain` and `--schema`, and the service run until its shutdown; the only module that reads the file system, the environment or the command line |
| `kortex-authority` | `com.davils:kortex-authority` | The plugin `Authority`: the certificate authority of a mesh on krypt, whose signer stays with the application, issuing X.509-SVIDs on the bootstrap listener for single-use join tokens and on the mesh for renewals, with its state in etcd and its revocation lists published by the instance that holds a mutex of etcd; `enroll` and `renew` for the services |
| `kortex-control-plane` | `com.davils:kortex-control-plane` | The plugin `ControlPlane`: the registry of a mesh in the manner of Kubernetes in etcd, with instances under leases in the zones of its cell, endpoint slices of up to 256 endpoints per slice kept by a controller under a mutex of etcd that keeps lost instances as stale and holds removals in a panic, roles, role bindings and access policies, list and watch from a resource version served from a watch cache per kind, trust bundles and peerings that federate cells under one offline root and import the endpoints other cells export, the leases, claims and records of the coordination of every service, served from `control-plane.yaml` on the mesh and denying by default |
| `kortex-plugin/kortex-plugin-postgres` | `com.davils:kortex-plugin-postgres` | The plugin `Postgres`: a `Database` of kostgres with the telemetry of the pipeline, reached on start, a health indicator of readiness and its drain and close in the shutdown |
| `kortex-plugin/kortex-plugin-redis` | `com.davils:kortex-plugin-redis` | The plugin `Redis`: a `Client` of kredis with the telemetry of the pipeline, reached on start, a health indicator of readiness and its drain and close in the shutdown |
| `kortex-plugin/kortex-plugin-kron` | `com.davils:kortex-plugin-kron` | The plugin `Scheduling`: a `Scheduler` of kron with the clock, the randomness and the telemetry of the pipeline, jobs from its configuration and from `ScheduledJobs`, its health and its drain in the shutdown; with the `Coordination` of the service, its coordinated jobs run on the leading instance only and every fire at most once |
| `kortex-testing` | `com.davils:kortex-testing` | Test support for services: `withTestService`, a service started for one test with a deterministic instance and stopped afterwards |
| `kortex-fixture` | - | The one test harness of this repository: a public key infrastructure in memory that issues SPIFFE identities and TLS contexts, Postgres and Redis, etcd in memory through kvant-testing with `BrokenEtcd` for failures, and etcd of three members under mutual TLS and roles in Testcontainers; never published |
| `kortex-agent` | `com.davils:kortex-agent` | The plugin `Agent`, which runs in every service of a mesh like a kubelet: `MeshCredentials` with the TLS contexts of the mesh from an enrollment, renewed at half of their lifetime with jitter and backoff, with the anchors of the mesh read and rotated by their sequence; the instance registered with the control plane, kept alive by heartbeats and reported ready from the watches and `Health`; `MeshDiscovery` for the clients, filled from a watch of the endpoint slices; a `MeshAuthorizer` of the access policies on the mesh listener; the `Coordination` of the service through the control plane; deregistration while the service announces its shutdown |
| `kortex-benchmark` | - | Throughput benchmarks with JMH: the registry of the control plane on the etcd in memory and calls between two services over mutual TLS and IPC; never published |
| `kortex-bom` | `com.davils:kortex-bom` | The bill of materials: one version for every published Kortex module |
| `build-logic` | - | One convention plugin per Kreate concern, composed by `kortex.jvm-library` for a library module, `kortex.fixture` for the harness, `kortex.benchmark` for the benchmarks, `kortex.bom` for the BOM and `kortex.root` for the root project; they hold nothing but `plugins { }` and `kreate { }` |

A new module enters `settings.gradle.kts`, the table above, `README.md`, the BOM and `.github/kotlin-workflow.yml` in
the commit that creates its folder; an optional integration lives in `kortex-plugin/kortex-plugin-<name>`, is named
`com.davils:kortex-plugin-<name>` and enters `settings.gradle.kts` through the list of plugins there; the modules that are never published, `kortex-fixture` and `kortex-benchmark`,
stay out of the BOM and the workflow.

Every module builds on `kortex-core`. Kore, the shutdown and the failure handling of Knot, konfig, katalog, konfetti,
kollect, kheck, kontext and the TLS of krypt are direct dependencies of the core, never optional ones; kostgres, kredis
and kron are reached only through their plugins in `kortex-plugin/`. Kortex reaches kontext only through the plugin
`Kontext` of the core: no `GlobalContainer`, no `ContainerHolder`, and nothing of Kortex resolves
with the blocking `get` of a container. Postgres and Redis are never needed by the control plane: the state of a mesh lives in etcd alone, reached
only through `kortex-etcd`, and only the control plane and the authority require it; every other service reaches that
state through the API of the control plane.

The root package of a module is `com.davils.kortex.<module without kortex- and without hyphens>`, such as
`com.davils.kortex.core` or `com.davils.kortex.controlplane`, and of a plugin `com.davils.kortex.plugin.<name>`, such
as `com.davils.kortex.plugin.kron`. Its Java module, declared in
`src/main/java/module-info.java`, has the same name and exports only packages with public API, never an `internal`
package.

Validation, violations, builders, outcomes, principals, admission and the `Davils*` annotations come from Kore
(`com.davils.kore.core`), secrets, keys, certificates, the authority and TLS from krypt, IPC, addresses and ports from
Konnect, the HTTP APIs from kapi, meters, spans and health from kollect, events from konfetti, the coordinated
shutdown from Knot and resilience from kontinuity. Kortex never builds a second one of these.

## Targets

Every module is a plain JVM library on JDK 25, built with `kortex.jvm-library`. Code lives in `src/main/kotlin`,
tests in `src/unitTest/kotlin` and, where they need a network, a socket, a container or a cluster, in
`src/integrationTest/kotlin`.

## Verify

```bash
./gradlew check
```

Nothing is done until it is green. `check` compiles with warnings as errors (Kotlin with progressive mode and extra
warnings, javac with `-Xlint:all -Werror`), runs Detekt with type resolution, the Kreate rule set and `allRules` over
the main and the test sources, both test suites, Kover verification at 97 % of lines, branches and instructions, the
API and semver check, the lint and compatibility check of every kapi document, the license header check, the changelog
check, every Trivy scan, the standards audit and the Kreate assurance gate, which blocks on every finding. The gate
reads OSV.dev and deps.dev and Trivy downloads its database, so `check` needs the network. Integration tests that start
Postgres or Redis through Testcontainers need a Docker daemon; the pipeline always has one. The build runs on JDK 25;
`gradle/gradle-daemon-jvm.properties` pins the daemon to it and toolchains are never downloaded.

## Code rules

Enforced by Detekt with the Kreate rule set, the `libraries` rule set, `allRules` and warnings as errors, without a
baseline, for main and test sources alike. Build scripts and `build-logic` follow the same rules, although Detekt does
not analyse them. Code that kapi generates follows them by construction and is excluded from coverage through
`@DavilsGenerated`.

- **License header first.** Every `.kt`, `.kts`, `.java`, `.properties` and YAML file, the OpenAPI documents
  included, starts with the Apache 2.0 header, byte for byte as in the existing files; only the files Gradle generates
  in `gradle/` are exempt.
- **No comments.** No `//`, no `/* */` other than the license header. Names, types and tests carry the intent.
- **KDoc on public API only**, with `@param`, `@return`, `@throws` and `@since`, and never on internal or private
  declarations; protected members of public open or abstract classes are API and get KDoc. A new declaration gets the
  version it first ships in; existing `@since` values never change. KDoc states what a caller must know: behaviour on
  invalid input, the limits that apply, thread safety, what is retried and every security consideration.
- **No `else`.** Return early; a `when` over a sealed type or an enum is exhaustive without `else ->`. At most two
  `return` statements per function.
- **At most two chained calls.** Name intermediate results and computed conditions.
- **Named arguments** for every call with more than three arguments or with several arguments of one type.
- **One top-level type per file**, named after it; a file of functions is named after its role.
- **No package for a single file**, except the root package and `internal` packages.
- **No `!!`, no `lateinit`.** Model absence as a type or return early.
- **Explicit API.** Everything is `internal` unless a consumer needs it. API shared between the modules of Kortex
  but not meant for consumers is public and carries `@DavilsInternal`. A kapi document that only the modules of
  Kortex speak is generated with `visibility = Internal`.
- **Names.** No type, file, function or property carries the name of the library as a prefix: `Service`, `Plugin`
  and `Listener`, never `KortexService`. The package says where a declaration comes from. Where a name meets a
  foreign type of the same name, such as `Application` of Ktor, the foreign type is imported with an alias. The ids of
  the Gradle plugins in `build-logic` keep their `kortex.` prefix.
- **Immutable values.** Public types are immutable; public collections are built with `immutableList()` and the like.
- **No public `data class`.** Write a regular class with `equals`, `hashCode` and `toString`; `value class` stays
  allowed.
- **Explicit return types** on public functions with an expression body or a result; a block body that returns
  nothing omits `: Unit`.
- **Kotlin first**, Java only where Kotlin offers no equivalent. Atomics come from `kotlin.concurrent.atomics`,
  through a local `@OptIn(ExperimentalAtomicApi::class)`. Experimental Kotlin API never appears in a public signature.
- **Configuration is a DSL** on `ValidatingBuilder` of Kore with `@DavilsDsl`; every setter calls `checkOpen()`,
  every rule reports under the path of its property with a stable `ViolationCode` of `ViolationCodes`, and every
  problem of a service, its plugins and their dependencies included, is reported at once.
- **Plugins take everything from the pipeline.** A plugin reads the identity, the scope, the dispatcher, the clock,
  the randomness, the events, the meters, the tracer, the shutdown and the other plugins only from the pipeline of
  its service, declares every plugin it needs with `requires` or `optional` and contributes to other plugins only
  through contribution keys. No plugin reaches another one by a global, a static or a side channel.
- **Expected failures are values.** Every call that reaches the network, a peer or etcd returns an `Outcome` of
  Kore with a failure type of its module; exceptions are left to programming errors and to failures of the code a
  caller hands in. `require`, `check` and `error` never guard input a caller cannot validate beforehand.
- **Foreign code is contained.** Every call into code a caller hands in, such as a plugin, a service implementation,
  a signer, a credentials provider or a material source, runs inside `isolated` or `attempted` of Kore or calls
  `rethrowIfFatal()` first in its `catch`.
- **Nothing blocks.** Every operation that waits is a suspend function or a `Flow`. No `runBlocking`, no
  `Thread.sleep`, no blocking socket. Work of the JDK that may block, such as the delegated tasks of an `SSLEngine`,
  runs on the dispatcher the caller hands in, never on an event loop of Netty. So do the reads and accepts of the IPC
  sockets of Konnect, which hold a thread for as long as their connection is open: the dispatcher of a service must
  grow with that work, as `Dispatchers.IO` does, and tests run their services on it.
- **Nothing global.** No mutable singletons, no static configuration, no threads or timers of the library's own:
  every coroutine runs in the scope and on the dispatcher the caller hands in. Recurring work, such as heartbeats,
  elections, lease renewals and certificate rotation, is a coroutine of that scope. Kortex never installs a process
  hook; `Shutdown.install` of Knot is left to the application. The one exception is the engine of Ktor on Netty:
  every public or mesh listener starts the event loops of Netty when it binds and stops them when it stops, and
  Ktor registers a hook of the process while the listener runs, which it removes when the listener stops. The client
  of etcd is the second exception: kvant owns the event loop of its transport, starts it when the client opens and
  stops it when `Etcd` releases the client. Nothing of Kortex adds to either.
- **Time and randomness are injected.** Campaigns, schedules, heartbeats and rotation read only the `Clock`, the
  `TimeSource` and the secure randomness of the pipeline; the leases of etcd run on the time of etcd, and the etcd in
  memory of the tests on the time source its test hands in.
- **No logging.** Kortex reports through konfetti events, kollect meters and spans and kollect health. Only
  the plugin `Logging` of the core writes log records, and only from those events.

## Security rules

Everything a caller hands in and everything a peer or the network sends may come from an attacker: requests, headers,
bodies, peer certificates, join tokens, certificate requests, the answers of etcd, keys and values, watch streams and
the answers of other services. Kortex is built so that a mistake of a caller fails closed.

- **Nothing is read from the file system and nothing is written to it.** No file, no trust store or key store of the
  JDK, no system property and no environment variable. A TLS configuration that includes the system trust is refused,
  because it would read the `cacerts` of the JDK. Material comes from memory or through an interface the application
  implements, such as krypt's signers and material sources. The exceptions are the socket of a named IPC address,
  which Konnect places in the directory it manages, and `kortex-application`, the entry point that stands in for the
  application: it reads the command line and the environment, and reads the disk only through the file system of
  katalog, below the directories its command line names. Configuration directories are mounted read-only, links are
  followed only inside a mount, a secret file and a private key that others may read are refused, every read is
  bounded, and the only directory it writes to is the one `--schema` names. It never logs and never prints: what it
  has to say is returned in `ApplicationExit`.
- **TLS is on and verified.** Every network listener and client speaks TLS 1.3 through a krypt `TlsContext`. The
  mesh requires client certificates and authorizes every peer by its SPIFFE identity; a public listener verifies what
  its configuration asks for. Turning TLS off needs an explicit opt-in, is refused for the mesh and the bootstrap
  listener, and is refused together with any client authentication.
- **Every peer is a principal.** The mesh and IPC listeners run every call as the principal of its peer, a mesh peer
  by the SPIFFE id of its certificate and an IPC peer as `ipc:<user>`, found by `currentPrincipal()` of Kore; a public
  listener leaves identifying its callers to the authorizers of kapi.
- **Internal APIs stay internal.** Every API declares the listeners it may be served on. The APIs of the control plane
  and the authority are never served on a public listener, and the mesh denies every operation a
  role binding does not allow. With the agent, the mesh listener of a service lets a caller through only when an
  access policy allows its service; a `MeshAuthorizer` that fails denies.
- **Bootstrap trusts only what it is handed.** A service without a certificate enrolls only with a single-use join
  token over TLS to an authority that the certificates handed out with the token prove, and only to the SPIFFE id of
  the authority. A join token is stored only as a digest and consumed in
  the same transaction that checks it.
- **etcd is reached over mutual TLS only.** `Etcd` refuses a context that trusts the trust store of the JDK, verifies
  neither host names nor peers or offers no h2, and refuses plaintext; the service authenticates by its certificate
  or a `SecretText` password, and the operator grants its user `/kortex/` and nothing else. Every write to etcd that
  is fenced, such as a slice of the endpoint controller, a revocation list or a claim, compares the create revision of
  the key that holds the lead in the same transaction; a write whose outcome is unknown is never repeated.
- **Coordination stays within a service.** A caller of the coordination API reaches only the leases, claims and
  records of the service of its SPIFFE id.
- **Secrets stay secret.** A token, a password or a key is a `SecretText` or `SecretBytes` of krypt, revealed for the
  shortest time its use needs and never kept as a `String`. No event, span, meter, message or `toString` carries a
  secret, a key, a value, a payload or the text a peer sent unless the application switched the diagnostics on, and
  then only through `SafeText`.
- **Limits before work.** Every input is checked against the `Limits` of its module before work that grows with it,
  the size of a request, a value in etcd, a list, a record and a watch buffer included; nothing is truncated
  silently, and every limit is tested at the limit and one past it.
- **A retry never repeats what left the process.** Every operation declares its safety: read-only, idempotent or
  unsafe. An unsafe operation is retried only when it provably never reached the peer.
- **Secure randomness only.** No `java.util.Random`, `kotlin.random.Random` or `ThreadLocalRandom`.

## Tests

- Kotest `FunSpec` only, Kotest assertions only, no mocking library; fakes come from `kortex-fixture`.
- One `context` per behaviour or function; test names read as sentences.
- `src/unitTest/kotlin` is fast and isolated: no I/O, no network, no socket. Services run on in-memory transports and
  virtual time; etcd runs in memory through `kortex-fixture` and kvant-testing, with the faults of kvant-testing and
  `BrokenEtcd` for failures, conflicts and outcomes that are unknown.
- `src/integrationTest/kotlin` runs real listeners on loopback, real IPC sockets and, through `kortex-fixture`, Postgres,
  Redis and etcd of three members under mutual TLS and roles, pinned by digest. A spec that needs Docker is guarded by it; the pipeline always provides it.
- A test lives in the package of the code it tests. A fixture lives in the `fixture` folder of the only subpackage
  that uses it, or in the shared `fixture` folder of the area; a `fixture` folder holds at least two files.
  `src/test` is rejected by the build.
- Property tests with adversarial generators for every parser and every security invariant.
- Every change ships with its tests; a fixed weakness ships with a test that would have caught it.

## Build

- Every module applies exactly one plugin, `id("kortex.jvm-library")`, `id("kortex.fixture")`,
  `id("kortex.benchmark")` or `id("kortex.bom")`, and declares nothing but its description and its dependencies; a
  library whose code is serialized through generated serializers also applies `id("kortex.serialization")`, and a
  library that serves or calls an API generated by kapi also applies `id("kortex.api")` and declares its documents in
  a `kapi { openApi("<name>") { ... } }` block, the one exception to this rule. Detekt, Kover, Kotest, Trivy, the
  compiler and publishing are configured only in `build-logic`, through Kreate.
- Every API is an OpenAPI 3.2 document in `src/main/openapi` of its module and is generated by kapi; no route and no
  client of an HTTP API is written by hand. The APIs every service carries are documented in
  `kortex-server/src/main/openapi/openapi.yaml`. A released document becomes the compatibility baseline of the next.
- `build-logic` holds no Kotlin classes, no tasks of its own and no Gradle API calls beyond reading the version
  catalog and, as in krypt, the substitution of `org.lz4:lz4-java` by `at.yawk.lz4:lz4-java` on the classpaths of
  Detekt, which Kreate cannot express. Every plugin in it configures one Kreate concern and applies `kortex.base`:

  | Plugin | Configures |
  |---|---|
  | `kortex.base` | The Kreate plugin, the group and the version |
  | `kortex.dependency-locking` | Strict locking of every configuration |
  | `kortex.git-hooks` | The Git hooks |
  | `kortex.trivy` | Every Trivy scan |
  | `kortex.assurance` | The assurance gate and its `ignore` rules |
  | `kortex.standards` | The standards Kortex follows, reviewed into `standards.lock` |
  | `kortex.platform` | The JDK, the Kotlin compiler and the Java module name |
  | `kortex.serialization` | The compiler plugin of kotlinx-serialization |
  | `kortex.api` | The kapi plugin that generates the servers and clients of the OpenAPI documents |
  | `kortex.testing` | Kotest and the test suites |
  | `kortex.integration-testing` | The integration test suite |
  | `kortex.detekt` | Detekt and its reports |
  | `kortex.coverage` | Kover and its verification |
  | `kortex.api-validation` | The API dump and the semver check |
  | `kortex.docs` | Dokka |
  | `kortex.publish` | The POM, the release guard and the Davils repository |
  | `kortex.archives` | The legal files and the manifest of every archive |
  | `kortex.tool-classpaths` | The version floors on the class paths of the build tools |
  | `kortex.benchmark` | JMH through kotlinx-benchmark and the regression check |
  | `kortex.changelog` | The changelog check |
  | `kortex.license-header` | The license header check |

- Dependencies are declared in `gradle/libs.versions.toml`. Libraries of JetBrains and of Davils may be added when
  they are needed; every other dependency needs the approval of a maintainer. Ktor with its Netty server engine and
  its Java client engine is approved; the native transports of Netty are excluded, so it runs on NIO. An
  integration with another Davils library that a consumer may not want, such as kostgres, kredis or kron, is a
  plugin of its own in `kortex-plugin/`. kvant with grpc-java is approved for `kortex-etcd`; the risk scores of
  grpc-netty-shaded and Guava were approved by the maintainer on 2026-12-01.
- Only `repo.davils.com` serves `com.davils` and its subgroups, through `exclusiveContent`. Everything else comes from
  Maven Central, except the Gradle plugins only the Gradle Plugin Portal has. Nothing is ever resolved from
  `mavenLocal()`.
- After a dependency changes, refresh the locks and the verification metadata and review what changed:

  ```bash
  ./gradlew kreateResolveAndLockAll :build-logic:dependencies --write-locks --write-verification-metadata pgp,sha256 --export-keys --no-configuration-cache
  ```

- Kortex is released only with released versions of Kreate and the Davils libraries. `gradle/verification-metadata.xml`
  trusts `com.davils` artifacts only by the signature of the Davils release key
  `36F578E8AD2D4391E0FA6C18154C625FAD370063` and by the one trust rule of Kreate local development for
  `-local-SNAPSHOT` builds, which `kreateLocalPublish` installs on a developer's machine and which the pipeline removes
  before every build.
- A finding of the assurance gate that is a known, harmless property of a dependency gets an `ignore` rule in
  `build-logic/src/main/kotlin/kortex.assurance.gradle.kts`, with a reason, the exact module and an expiry date no
  more than six months ahead. CRITICAL findings can never be ignored; a HIGH finding is ignored only with the
  approval of a maintainer, recorded in its reason, as for the risk scores of Netty.

## Public API

The `api/*.api` dumps are the contract. `kreateApiCheck` fails on every unrecorded change and `kreateApiSemverCheck`
on a version that does not match it. A deliberate change is recorded with `./gradlew kreateApiDump` and gets a
`CHANGELOG.md` entry. A breaking change needs a major version and a commit marked as breaking. Deprecate before
removing: `@Deprecated` with a `ReplaceWith`, for at least one minor release. The same holds for every released
OpenAPI document: `kapiCompatibility` compares it with its baseline, and the internal APIs stay compatible across one
minor version so that a cluster can be upgraded one node at a time.

## Releases

The version lives in `gradle.properties` and nowhere else. Every build without a release tag is a `-SNAPSHOT`. A
release is a tag without a `v`, such as `1.0.0`, that equals that version and sits on a commit of `main`. Snapshots go
to `https://repo.davils.com/snapshots`, releases to `https://repo.davils.com/releases`, and never to Maven Central.

## Git

Conventional Commits in English with the module as scope, such as `feat(core): ...`, `fix(etcd): ...` or
`test(fixture): ...`. Small commits, one concern each. Commit only when asked. Commits are signed. No
`Co-Authored-By` trailer and no other attribution to tools or AI assistants.
