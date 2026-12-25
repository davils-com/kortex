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

package com.davils.kortex.agent.fixture

import com.davils.kaddon.core.HostBuilder
import com.davils.konnect.core.port.Port
import com.davils.kore.core.identity.UuidV7
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.agent.Agent
import com.davils.kortex.agent.MeshCredentials
import com.davils.kortex.agent.MeshDiscovery
import com.davils.kortex.controlplane.ControlPlane
import com.davils.kortex.controlplane.ControlPlaneBuilder
import com.davils.kortex.controlplane.authority.Authority
import com.davils.kortex.controlplane.authority.ownIdentity
import com.davils.kortex.controlplane.etcd.Etcd
import com.davils.kortex.core.Service
import com.davils.kortex.fixture.etcd.MemoryEtcd
import com.davils.kortex.fixture.etcd.memory
import com.davils.kortex.fixture.etcd.withMemoryEtcd
import com.davils.kortex.network.client.Clients
import com.davils.kortex.network.enrollment.Enrolled
import com.davils.kortex.network.enrollment.EnrollmentFailure
import com.davils.kortex.network.enrollment.enroll
import com.davils.kortex.network.server.Server
import com.davils.kortex.testing.withTestService
import com.davils.krypt.authority.CertificateAuthority
import com.davils.krypt.core.algorithm.KeyType
import com.davils.krypt.keystore.Identity
import com.davils.krypt.primitive.Crypto
import com.davils.krypt.primitive.signature.Signer
import com.davils.krypt.spiffe.TrustDomain
import com.davils.krypt.spiffe.bundle.BundleSet
import com.davils.krypt.spiffe.bundle.TrustBundle
import com.davils.krypt.tls.ClientAuthentication
import com.davils.krypt.tls.TlsConfigurationBuilder
import com.davils.krypt.tls.TlsContext
import com.davils.krypt.tls.TlsRole
import com.davils.krypt.tls.peer.SpiffeAuthorizer
import com.davils.krypt.tls.tls
import com.davils.krypt.tls.trust.RevocationMode
import com.davils.krypt.x509.Certificate
import com.davils.krypt.x509.name.distinguishedName
import com.davils.krypt.x509.path.TrustAnchor
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

internal const val TRUST_DOMAIN: String = "kortex.test"
internal const val CONTROL_PLANE: String = "control-plane"
internal const val AUTHORITY: String = "authority"
internal const val LOOPBACK: String = "127.0.0.1"
internal const val ZONE: String = "a"
internal const val OPERATOR: String = "operator"

private const val OPERATOR_ID: String = "spiffe://$TRUST_DOMAIN/service/$OPERATOR"
private const val ROOT_DAYS: Int = 30
private const val SERVICE_SEGMENT: String = "service"
private val protocols: List<String> = listOf("h2", "http/1.1")
private val patience: Duration = 60.seconds
private val retry: Duration = 500.milliseconds

internal fun <T> Outcome<T, *>.value(): T = checkNotNull(getOrNull()) { "Expected a success, got $this" }

internal class Root private constructor(val crypto: Crypto, val certificate: Certificate, val signer: Signer) {
    val trustDomain: TrustDomain = TrustDomain.of(TRUST_DOMAIN)

    private val bundles: BundleSet =
        BundleSet(listOf(TrustBundle(trustDomain = trustDomain, x509Authorities = listOf(certificate))))

    suspend fun identityOf(name: String): Identity = ownIdentity(
        crypto = crypto,
        certificate = certificate,
        signer = signer,
        subject = trustDomain.idOf(SERVICE_SEGMENT, name),
    )

    fun meshServer(identity: Identity): TlsContext = context(TlsRole.Server, identity) {
        clientAuthentication = ClientAuthentication.Required
        authorizer = SpiffeAuthorizer.trustDomains(bundles, trustDomain)
    }

    fun meshClient(identity: Identity): TlsContext = context(TlsRole.Client, identity) {
        isHostnameVerified = false
        authorizer = SpiffeAuthorizer.trustDomains(bundles, trustDomain)
    }

    fun bootstrapServer(identity: Identity): TlsContext = context(TlsRole.Server, identity) {
        clientAuthentication = ClientAuthentication.None
    }

    private fun context(role: TlsRole, identity: Identity, configure: TlsConfigurationBuilder.() -> Unit): TlsContext {
        val configuration = tls(role, crypto) {
            trust {
                anchors = listOf(TrustAnchor.of(certificate))
                revocation = RevocationMode.Off
            }
            identities = listOf(identity)
            applicationProtocols = protocols
            configure()
        }
        return TlsContext(configuration)
    }

    suspend fun enrolled(node: ControlPlaneNode, service: String): Enrolled = withTimeout(patience) {
        var enrolled = attemptEnrollment(node, service)
        while (enrolled == null) {
            delay(retry)
            enrolled = attemptEnrollment(node, service)
        }
        enrolled
    }

    private suspend fun attemptEnrollment(node: ControlPlaneNode, service: String): Enrolled? =
        enrollment(node, service).getOrNull()

    suspend fun enrollment(node: ControlPlaneNode, service: String): Outcome<Enrolled, EnrollmentFailure> {
        val token = node.authority.token(service).getOrNull() ?: return Outcome.Failure(EnrollmentFailure.Unavailable)
        return enroll(crypto) {
            hosts = listOf(LOOPBACK)
            port = Port(checkNotNull(node.listeners.bootstrapPort))
            this.service = node.name
            trustDomain = TRUST_DOMAIN
            anchors = listOf(certificate)
            this.token = token.text
        }
    }

    suspend fun <R> withControlPlane(validity: Duration, block: suspend (ControlPlaneNode) -> R): R =
        withControlPlaneOn(validity) { node, _ -> block(node) }

    suspend fun <R> withControlPlaneOn(validity: Duration, block: suspend (ControlPlaneNode, MemoryEtcd) -> R): R {
        val identity = identityOf(CONTROL_PLANE)
        return withMemoryEtcd { etcd ->
            withTestService(name = CONTROL_PLANE, configure = {
                kaddon {
                    install(Etcd) { memory(etcd) }
                    controlPlane(identity = identity, validity = validity, recorded = listOf(identity))
                }
            }) { tested -> block(nodeOf(CONTROL_PLANE, tested), etcd) }
        }
    }

    suspend fun <R> withRestartedControlPlane(
        etcd: MemoryEtcd,
        validity: Duration,
        meshPort: Port,
        extra: ControlPlaneBuilder.() -> Unit = {},
        block: suspend (ControlPlaneNode) -> R,
    ): R {
        val identity = identityOf(CONTROL_PLANE)
        return withTestService(name = CONTROL_PLANE, configure = {
            kaddon {
                install(Etcd) { memory(etcd) }
                install(Clients) { tls = meshClient(identity) }
                controlPlane(
                    identity = identity,
                    validity = validity,
                    recorded = listOf(identity),
                    meshPort = meshPort,
                    extra = extra,
                )
            }
        }) { tested -> block(nodeOf(CONTROL_PLANE, tested)) }
    }

    suspend fun <R> withRotatedControlPlane(
        etcd: MemoryEtcd,
        rotation: Rotation,
        block: suspend (ControlPlaneNode) -> R,
    ): R {
        val issuer = rotation.issuer
        val identity = issuer.identityOf(CONTROL_PLANE)
        return withTestService(name = CONTROL_PLANE, configure = {
            kaddon {
                install(Etcd) { memory(etcd) }
                with(issuer) {
                    controlPlane(
                        identity = identity,
                        validity = rotation.validity,
                        recorded = listOf(identity),
                        meshPort = rotation.meshPort,
                        rotation = rotation,
                    )
                }
            }
        }) { tested -> block(nodeOf(CONTROL_PLANE, tested)) }
    }

    private fun meshServerTrusting(identity: Identity, anchors: List<Certificate>): TlsContext {
        val trusted = BundleSet(listOf(TrustBundle(trustDomain = trustDomain, x509Authorities = anchors)))
        val configuration = tls(TlsRole.Server, crypto) {
            trust {
                this.anchors = anchors.map(TrustAnchor::of)
                revocation = RevocationMode.Off
            }
            identities = listOf(identity)
            applicationProtocols = protocols
            clientAuthentication = ClientAuthentication.Required
            authorizer = SpiffeAuthorizer.trustDomains(trusted, trustDomain)
        }
        return TlsContext(configuration)
    }

    fun HostBuilder.controlPlane(
        identity: Identity,
        validity: Duration,
        recorded: List<Identity>,
        meshPort: Port = Port(0),
        rotation: Rotation? = null,
        extra: ControlPlaneBuilder.() -> Unit = {},
    ) {
        val anchors = rotation?.anchors ?: listOf(certificate)
        install(Server) {
            drainTimeout = 1.seconds
            mesh {
                host = LOOPBACK
                port = meshPort
                tls = meshServerTrusting(identity, anchors)
            }
            bootstrap {
                host = LOOPBACK
                port = Port(0)
                tls = bootstrapServer(identity)
            }
        }
        install(Authority) {
            crypto = this@Root.crypto
            certificate = this@Root.certificate
            signer = this@Root.signer
            trustDomain = TRUST_DOMAIN
            this.validity = validity
            this.anchors = anchors
            bundleSequence = rotation?.sequence ?: 0L
            admin(OPERATOR_ID)
            recorded.forEach { found -> record(found.certificate) }
        }
        install(ControlPlane) {
            trustDomain = TRUST_DOMAIN
            admin(OPERATOR_ID)
            leadership = 2.seconds
            zone(ZONE)
            extra()
        }
    }

    fun nodeOf(name: String, tested: Service): ControlPlaneNode = ControlPlaneNode(
        name = name,
        service = tested,
        authority = checkNotNull(tested.addon(Authority)),
        registry = checkNotNull(tested.addon(ControlPlane)),
        listeners = checkNotNull(tested.addon(Server)),
    )

    suspend fun <R> withMember(
        service: String,
        node: ControlPlaneNode,
        member: Member = Member(),
        block: suspend (Service) -> R,
    ): R = withMember(service = service, nodes = listOf(node), member = member, block = block)

    suspend fun <R> withMember(
        service: String,
        nodes: List<ControlPlaneNode>,
        member: Member = Member(),
        block: suspend (Service) -> R,
    ): R {
        val credentials = MeshCredentials.of(crypto, enrolled(nodes.first(), member.subject ?: service))
        val found = MeshDiscovery().takeIf { member.isDiscovering }
        val ports = nodes.map { node -> node.meshPort }
        return withTestService(name = service, instance = UuidV7.random(), configure = {
            kaddon {
                install(Server) {
                    drainTimeout = 1.seconds
                    mesh {
                        host = LOOPBACK
                        port = Port(0)
                        tls = credentials.server
                    }
                    member.server(this)
                }
                install(Clients) {
                    tls = credentials.client
                    discovery = found
                    val reached = listOfNotNull(member.controlPlane).ifEmpty { ports }
                    target(CONTROL_PLANE) { reached.forEach { port -> mesh(host = LOOPBACK, port = port) } }
                    target(AUTHORITY) {
                        identity = CONTROL_PLANE
                        ports.forEach { port -> mesh(host = LOOPBACK, port = port) }
                    }
                }
                install(Agent) {
                    crypto = this@Root.crypto
                    this.credentials = credentials
                    discovery = found
                    host = LOOPBACK
                    heartbeat = 200.milliseconds
                    instanceTtl = 2.seconds
                    bundleRefresh = 1.seconds
                    settle = Duration.ZERO
                    member.agent(this)
                }
                member.extra(this)
            }
        }, block = block)
    }

    companion object {
        suspend fun create(name: String = "kortex-agent-test"): Root {
            val crypto = Crypto()
            val pair = crypto.keys.generate(KeyType.P256)
            val signer = crypto.signatures.signer(pair.privateKey)
            val root = CertificateAuthority.createRoot(
                crypto = crypto,
                signer = signer,
                subject = distinguishedName { commonName(name) },
                validity = ROOT_DAYS.days,
            )
            return Root(crypto = crypto, certificate = root, signer = signer)
        }
    }
}
