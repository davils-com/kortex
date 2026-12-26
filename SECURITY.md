# Security Policy

## Supported Versions

Security fixes are released for the latest minor version of the current major release.

| Version | Supported |
|---------|-----------|
| 1.0.x   | Yes       |

## Reporting a Vulnerability

**Do not open a public issue for a security problem.**

Report it privately through GitHub's
[private vulnerability reporting](https://github.com/davils-com/kortex/security/advisories/new),
or by email to development@davils.com.

Please include:

- the affected Kortex version, module and JDK, and whether the service ran alone, in a mesh or over IPC,
- a description of the impact — what an attacker gains,
- the steps to reproduce it, ideally as a minimal Kotlin snippet or test,
- any mitigation you are already aware of.

We acknowledge a report within three working days and agree on a disclosure date with you.

## Threat Model

Kortex is a library: it runs with the privileges of the application that uses it and serves the listeners the
application declares. It treats as untrusted everything that does not come from the code of the application: every
request and connection on a listener, every peer of the mesh and of IPC, every certificate a peer presents, every join
token and certificate request, every answer of etcd, every key, value and watch it serves and every answer of another
service.

Kortex guarantees:

- **No network listener and no client without TLS 1.3**, unless the application switches TLS off explicitly for a
  public listener behind its own termination. The mesh and the bootstrap listener can never run without TLS. Trust
  comes from the krypt material the application or the authority hands in; a configuration that includes the trust
  store of the JDK is refused. A listener with TLS never upgrades a connection to h2c, so that a request to upgrade
  cannot carry other requests past a proxy in front of it.
- **Every peer of the mesh is authenticated and authorized.** A connection without a certificate of the trust domain
  is refused during the handshake, and every operation is checked against the role bindings of the control plane. An
  authority vouches only for the trust domain it is named for: the sections `server` and `clients` name the anchors of
  another trust domain in `tls.domainAnchors`, and `launch` refuses several authorities that several trust domains
  would share.
- **A client of the mesh authorizes the server it reaches.** The addon `Clients` speaks TLS 1.3 with a client
  context of krypt that must authorize the server, such as by its SPIFFE id; a context without an authorizer or with
  the trust store of the JDK is refused. A call leaves the process only for an instance of the service it names: the
  destinations of its kapi client allow that service alone, and its host is replaced by an endpoint of the
  configuration or the discovery. An endpoint is a host name or an IP address with a port and nothing else, checked by
  the control plane and again by the client, and it must identify itself as that service: by the SPIFFE id
  `spiffe://<trust domain>/service/<name>` on the mesh and by the name of its service over IPC, where the listener
  refuses a call meant for another service. An instance that registers a foreign address gains no call there. An
  endpoint that never answers is given up after the timeouts of the clients and left out, so that a lost host cannot
  hold the calls of a service.
- **A public caller cannot stretch or shorten the work of a service.** A trace a caller sends is kept; a
  `kortex-deadline` is honoured only on the mesh, IPC and bootstrap listeners: a call still running when its deadline
  passes is cancelled and answered with 504, and one whose deadline passed before it arrived does no work.
- **etcd is reached only over mutual TLS, by the control plane and the authority only.** `Etcd` refuses a TLS context
  that trusts the trust store of the JDK, verifies neither the host names nor the identities of the members or offers
  no h2, and refuses a description that switches plaintext on; a password is sent only to verified host names. The
  start reads `/kortex/` once, so that a user etcd does not know fails the start. Every other service reaches the
  state of the mesh only through the API of the control plane. kvant decodes every answer of etcd strictly within its
  limits, checks every request against them before it is sent and never sends a write twice.
- **Leadership is fenced.** The endpoint controller and the publisher of the revocation lists run only while their
  instance holds a mutex of etcd, and every write they make compares the create revision of that mutex in the same
  transaction, so that an instance that lost its session can no longer write. The leases of the coordination give
  every tenure a larger fence, and every claim and record write compares it in the same transaction.
- **Coordination stays within a service.** A caller of the coordination API reaches only the leases, claims and
  records of the service its SPIFFE id names; a claim is taken at most once. A service holds a limited number of claims
  and of records, so that none fills etcd for the others.
- **Enrollment trusts only the authority it is handed.** A service enrolls over TLS verified against the certificates
  that come with its join token, to the SPIFFE id of the authority only. The authority keeps a join token only as a
  digest with the time it expires at, which no change in etcd extends, compares it in constant time, consumes it in the
  same transaction that checks it and never tells which part of a token failed; a token whose consumption etcd may or
  may not have applied counts as used. It issues only for a certification request whose signature verifies, for a SPIFFE
  id of its trust domain that the token or the caller names, never one the request names; renewals are served only on
  the mesh and enrollment only on the bootstrap listener. One instance publishes the revocation lists, fenced by the
  revision of its mutex of etcd. A SPIFFE id holds at most as many valid certificates as `maxCertificates` allows, and
  what the authority keeps of a certificate leaves etcd after it expired, so that no service can use up the quota of
  etcd by renewing.
- **The control plane denies by default.** Every call is authorized for the SPIFFE id of its caller: an instance is
  written, renewed and removed only by the service it names, every service of the trust domain may read the endpoints,
  the access policies and the trust bundles of other cells, and the configs and flags that name it, though it may learn
  the names of the others; every other operation needs an admin of the configuration or a role binding. A watch ends
  as soon as the right to it is withdrawn, and one service holds at most half of the watches of a control plane. A write
  replaces a resource only at the resource version it names, and the endpoint controller writes only while it holds
  its mutex of etcd.
- **A service is called only by the services its access policies name.** With the agent, the mesh listener lets a
  call through only when its caller is an instance of the same service or an access policy for this service names
  the service of the caller; until the policies are listed, every other caller is denied, and an authorizer that fails
  denies. A policy that names operations lets its sources call exactly those, checked before the body of the call is
  read and before the handshake of a WebSocket channel is answered; a route an addon writes itself is open to them only
  under the `operation` its `RouteContribution` names. Certificates are renewed at half of their remaining life,
  so that a service keeps working through an outage of the authority for about half of its validity.
- **Only a named operator acts on the life of a mesh.** Writing a fleet, ordering an instance to drain and drawing a
  join token need an admin of the configuration or, on the control plane, a role with that very verb; no service has
  them by default, and an event names who gave an order, also while the instance that takes it shuts down; an order the
  event bus no longer takes is logged directly, and etcd keeps with a join token who drew it. A drain that would leave a
  fleet fewer ready instances than it needs is refused, also when two are ordered at once, so that a mistaken order
  cannot take a service down. An agent follows an order only from the control plane it authenticated.
- **A join token is worth one instance.** It is drawn for one service, expires after an hour by default and a day at
  most, enrolls once and appears in no event, log or `toString`. Whoever holds one before it is used can enroll as
  that service: hand it over a channel only the instance can read, such as a file its platform mounts for it alone.
- **The control plane holds no credentials of the agents and starts nothing.** It issues certificates for keys it never
  sees and only says what is missing; a control plane that is taken over can empty endpoints and issue identities, but
  it cannot run code on the hosts of the services.
- **Internal APIs are never public.** The APIs of the control plane and the authority can only be served on the mesh
  and bootstrap listeners they declare.
- **Calls between services take no proxy.** The clients of the mesh and the enrollment connect to the instance itself
  and ignore the proxy settings of the JVM.
- **Nothing is read from the file system and nothing is written to it.** Kortex reads no file, no key store, no system
  property and no environment variable. The only path it touches is the socket of a named IPC address in the directory
  Konnect manages. The exception is `launch`, the optional entry point of `kortex-core`: it reads the command line and
  the environment, mounts the directories of `--config` and `--secrets` read-only through the file system of katalog,
  follows a link only within them, bounds every read, refuses a secret file or a private key that others may read,
  judged by the file a link leads to, and writes only below the directory of `--schema`. A secret is a reference that is
  resolved in memory; the profile `production` refuses one written as plain text in a file or on the command line. A
  variable of a section may hold a secret itself: it is no more exposed than the variable a reference names.
- **Nothing blocks a thread.** Every operation suspends; the delegated work of TLS and the reads and accepts of IPC
  sockets run on the dispatcher the application hands in, never on an event loop. That dispatcher must grow with
  blocking work, as `Dispatchers.IO` does: on one with a fixed number of threads, open IPC connections can take every
  thread and stop the service.
- **People sign in at one service only.** Passwords, second factors, sessions and signing keys exist in the service
  with the addon `Auth`. A password is hashed with PBKDF2 over an HMAC with a key that is not in the database; TOTP
  secrets, sealed fields, waiting messages and signing keys are encrypted with keys from the directory of the secrets;
  tokens, codes and sessions are stored as digests only. Every key of the database holds the tenant, and row security
  separates the tenants once more: the start is refused when the role of the service could bypass it.
- **An unknown account answers like a known one**, in what a login says and in the work it does. Wrong attempts slow
  down an account and a network on every instance, with growing pauses instead of a lock, so that nobody can lock
  another person out. A code, a passkey challenge, an authorization code and a refresh token work once; a second use of
  a refresh token ends the session.
- **A browser is only trusted from a known page.** The session is a `__Host-` cookie that is `HttpOnly`, `Secure` and
  `SameSite=Strict`, and a call that changes something needs the origin of a frontend of the configuration. Redirects
  are compared letter by letter, PKCE with S256 is required, and neither the implicit nor the password grant exists.
  A statement an application signs counts once and only for the issuer of its tenant.
- **An agent accepts only a token that is meant for it.** `AuthGuard` checks the signature, the algorithm, the type,
  the issuer of the tenant, the audience and the times with keys it got over mutual TLS. A token is never passed on: a
  call to another agent carries one of its own, which the auth service issues only to an agent it knows, for an agent
  it may call and never for longer than the first. Sessions that end, a tenant that is closed and rights that change
  count within seconds.
- **What cannot be decided is refused.** A permission the agent did not declare, a value a condition needs and does
  not get, and an auth service that is away for longer than the configured time refuse the call. A rule that forbids
  beats every rule that allows.
- **Nobody raises their own rights.** A role is given only by somebody who holds all it allows, with a second factor,
  never to the own account and never against the roles that exclude each other; every change of a role, a user or a
  setting is stored in one transaction with its entry in the audit trail. The role of the service can only extend that
  trail; what is older than the configured time, and never younger than 90 days, a function of the owner of the schema
  removes. An emergency role needs a reason and raises an event. There is no default account and no default password.
- **Bounded input.** Every request, value in etcd, list, record and watch buffer is checked against limits before work
  that grows with it. An instance takes at most 64 KiB and a service registers at most `maxInstances` of them; lists are
  read from etcd and handed to agents in pages that fit an answer, and the history of a cache is bounded in bytes.
- **No secret in telemetry.** Tokens, passwords and keys are `SecretText`s or `SecretBytes` of krypt; events, spans,
  meters and failures carry neither secrets nor payloads nor the text a peer sent, unless the application switches the
  diagnostics on, and then only escaped through `SafeText`.
- **No repetition of work that left the process.** An unsafe operation whose result is unknown is never retried.

## Scope

The following are **in scope**:

- a way to reach an internal API on a public listener, to join the mesh without a valid join token or to act in the
  mesh beyond the role bindings of a service,
- a way to make Kortex accept a peer it should not trust, or run a mesh or bootstrap listener without TLS,
- a way to make Kortex read or write a file, a system property or an environment variable,
- an answer of etcd or a request that makes Kortex write without the fence it needs, run a claimed piece of work twice,
  use unbounded memory or CPU or crash with an unexpected exception,
- a way to act as another user or in another tenant, to get past a second factor, to use a code, a refresh token or a
  passkey challenge twice, to learn whether an account exists, or to get a permission no role gives,
- a secret, a payload or an unescaped peer message in an event, span, meter, failure or `toString`.

The following are **not** vulnerabilities in Kortex:

- a vulnerability in the JDK, Ktor, Netty, grpc-java, etcd or a Davils library — report those to the respective
  project,
- the operation of etcd: its members, peer TLS, backups, defragmentation, quota, users and roles are run by the
  operator,
- the code of the addons and services an application writes itself, and the role bindings it grants,
- the pages of the frontend in front of `Auth`, and the roles the administrators of a tenant give,
- `kortex-fixture` and `kortex-benchmark`, which are never published,
- `kortex-example`, a demonstration whose operator keeps the key of its root and the passwords of the people it plays in
  a volume. Do not run it in production; keep the key of an authority in an HSM behind a `Signer`.

## Known Limitations

- **A hanging member of etcd delays writes.** kvant moves reads, keepalives and watches off a member that stops
  answering, but a write that reached it fails as unknown only after the call deadline, and the control plane answers
  503 meanwhile while the agents try again. Set the call deadline of `Etcd` well below the time to live of the
  instances.
- **A paused leader of etcd revokes leases.** A leader that comes back from a pause revokes the leases that expired in
  its own view, even when a new leader kept them alive, and costs the instances behind them their registration and a
  leader of the coordination its lead. Give the instances a time to live well above the longest pause a member of etcd
  may suffer.
- **The signer of the authority stays with the application.** Kortex never holds the private key of the certificate
  authority; keeping it safe is up to the signer the application hands in.
- **The configuration is read once unless `Config` is installed.** `launch` reads and validates the configuration when
  it starts. A changed file takes effect with the next start; with the addon `Config` that follows the settings, it
  reaches the sections that take changes while they run. Rotated key material reaches an addon only where the addon
  itself reloads it, as `Postgres` and `Redis` do.
- **A failed read of a mount is only in its result.** katalog 2.0 refuses a read that would leave its mount or exceeds a
  limit, but reports it neither as an event nor in a meter. Log such a result where the path comes from outside.
- **The coordination of `Postgres` is as durable as its replication.** A failover to an asynchronous standby can forget
  the last lease, claim or record. The addon refuses to start with asynchronous standbys, but does not notice one that
  is added later. Restoring a backup takes the fences back; stop the service first.
- **A run of an exclusive job can be lost.** It is claimed before it begins and never repeated, so an instance that dies
  in between takes it along. A paused process may wake up after another instance took over; the action has to fence its
  writes with `JobScope.fence` or a unique key.
- **A shared connection to Redis keeps its certificate.** kredis replaces the shared connections only when they break,
  so a rotated client certificate is used by new connections alone.
- **The health of a database is known by its connections.** `Postgres` and `Redis` report an outage once opening a
  connection fails; a service that sends nothing may stay `Up` for a while.
- **Two clients of one kind share a registry only partly.** With kostgres 2.0.0 and kredis 2.0.0 the gauges of the
  connections show the first database or the first Redis of a service only.
- **PBKDF2 resists graphics cards less than Argon2id.** The key outside of the database makes a stolen database
  useless on its own, and the stored form names its parameters, so that a later login can move to another function. Keep
  `auth/keys` apart from the backups of the database.
- **An access token is a bearer token.** Whoever steals one can use it until it expires, five minutes by default, or
  until its session ends. It is not bound to a key of the application.
- **An end and a change of rights take seconds.** The agents ask for them every two seconds by default, and rights an
  agent holds count until then. Mark a permission as critical where an outage must not stretch that.
- **An operation with a resource or a value decides in the code.** Its `security` lets in whoever has the permission for
  anything; the agent has to call `Permissions.check` with the resource and the values of the call.
- **The codes of an authenticator app use HMAC-SHA-1 by default**, as most apps know nothing else. `login.totp` switches
  to SHA-256. The attacks on SHA-1 do not concern its use in an HMAC.
- **A code of an authenticator app can be phished.** Only a passkey is bound to the page. Offer passkeys, and ask for
  one in the conditions of the roles that matter.
- **The permissions of files are not checked on Windows.** The file system of katalog does not read the access list of a
  file there, so `launch` cannot refuse a secret file or a private key that others may read. It warns once `--secrets`
  is given; restrict that directory to the account of the service.
- **A private key is recognised by its PEM label.** `launch` refuses key material that others may read
  when it is a PEM text with a `PRIVATE KEY` block; a key in another encoding is not recognised as one.
- **A policy without operations grants every operation.** Name the operations wherever a caller needs only some.
- **The authority decides which anchors the mesh trusts.** The agent starts with the anchors of its enrollment and
  follows the bundle of the authority from then on, never back to an older one, so that a root can be rotated without
  a restart; whoever holds the signer of the authority can therefore move the trust of the mesh. The version of the
  anchors rises by at most 2^32 at once, so that a wrong one never locks out every later one, and a new enrollment
  through `recovery` takes the anchors whatever their version.
- **A renewed certificate is tried before it is used.** The agent keeps its certificate when the renewed one names
  another service, does not lead to the anchors that came with it, is not valid by the clock of the service or when no
  handshake succeeds with it, and reports `CertificateRenewalFailed`. Certificates of the mesh use P-256, P-384, P-521,
  Ed25519, Ed448 or RSA from 3072 bits on, because the TLS of the JDK has no signature scheme for ML-DSA yet.
- **A service without a fleet has no floor.** Any of its instances may be drained; describe a fleet for every service
  that matters.
- **The mesh does not check revocation.** X.509-SVIDs are short-lived, twelve hours by default, and the mesh relies on
  their expiry; the authority publishes revocation lists, but the TLS of the mesh does not consult them yet. The expiry
  takes effect at once: a listener checks the certificate of a caller with every call, also on an open connection and in
  a resumed TLS session, answers 401 from its expiry on and closes the connection, and ends a call or a stream that
  still runs then. A client opens new connections as soon as its own certificate was renewed.
- **Revocations end with the key of the authority.** The authority revokes only certificates of the key it has now.
  After a change of the key, certificates of the old key are trusted until they expire or its anchor is taken away, also
  those that were revoked before.
- **A certificate issued during an outage of etcd may have no record.** The authority records it once etcd is back. When
  the authority ends before that, the certificate can only be revoked with the certificate itself, not with its serial
  number.
- **Netty reads one setting of the operating system.** When it loads, Netty reads the limit of the backlog of
  listening sockets from the operating system, on Linux from `/proc/sys/net/core/somaxconn`. Kortex itself reads
  nothing, excludes the native transports of Netty so that no native library is loaded, and never uses its blocking
  transport or its generator of self-signed certificates.
- **Ktor and Netty own a few threads and a hook.** A public listener runs on the event loops of Netty, which it
  starts when it binds and stops when it stops, and Ktor registers a hook of the process while a listener runs that
  stops the listener when the process ends. Kortex starts no thread of its own.
- **The client of the JDK owns a few threads.** The clients reach the mesh through the HTTP client of the JDK, one
  per service called, which runs a selector thread of its own while the clients are open; they are closed when
  the addon `Clients` stops.
- **IPC authenticates the operating system user.** The name of a service over IPC keeps an honest listener from taking
  a call meant for another service; it proves nothing about a listener that lies. A local peer is identified by the
  user of its process, which Konnect reads from the socket. Services that must be told apart on one host run as
  different users or present a JWT-SVID.

## Verifying a Release

Releases are published to `https://repo.davils.com/releases` and signed with the release key of Davils, fingerprint
`36F578E8AD2D4391E0FA6C18154C625FAD370063`, so a consumer can pin it as a `trusted-key` in its own
`gradle/verification-metadata.xml`. A release also carries a signed build provenance attestation made by the GitHub
Actions run that built it:

```bash
gh attestation verify kortex-core-1.0.0.jar --repo davils-com/kortex --signer-repo davils-com/kotlin-workflow
```

Snapshots in `https://repo.davils.com/snapshots` are neither signed nor attested and are not meant for production.
