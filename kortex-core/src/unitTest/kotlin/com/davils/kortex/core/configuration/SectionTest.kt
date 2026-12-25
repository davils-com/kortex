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

package com.davils.kortex.core.configuration

import com.davils.knot.environment.Environment
import com.davils.knot.environment.environment
import com.davils.konfig.core.secret.Secret
import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.core.configuration.fixture.ANCHOR
import com.davils.kortex.core.configuration.fixture.CERTIFICATES
import com.davils.kortex.core.configuration.fixture.Gateway
import com.davils.kortex.core.configuration.fixture.GatewayBuilder
import com.davils.kortex.core.configuration.fixture.GatewayModel
import com.davils.kortex.core.configuration.fixture.GatewaySection
import com.davils.kortex.core.configuration.fixture.KEY
import com.davils.kortex.fixture.configuration.MemoryMaterials
import com.davils.kortex.fixture.configuration.valueOf
import com.davils.kortex.fixture.pki.TestPki
import com.davils.kortex.testing.withTestService
import com.davils.krypt.keystore.material.MaterialFailure
import com.davils.krypt.tls.ClientAuthentication
import com.davils.krypt.tls.TlsRole
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.types.shouldBeInstanceOf

private const val PHRASE: String = "phrase-for-tests"
private const val HOST: String = "gateway.internal"
private const val CODE_PORT: Int = 9443
private const val FILE_PORT: Int = 8443
private const val TLS: String = "/tls"
private const val SECTION: String = "gateway"
private const val IDENTITY_AT: String = "/tls/identity"
private const val JOB_AT: String = "/jobs/cleanup"
private const val ANCHORS_AT: String = "/tls/anchors"
private const val DOMAIN_ANCHORS_AT: String = "/tls/domainAnchors"
private const val PARTNER: String = "partner.example"
private const val PARTNER_ANCHOR: String = "partner-ca.pem"
private const val NEXT_ANCHOR: String = "partner-ca-next.pem"
private const val LONG_NAME: Int = 4_097
private const val HOST_LINE: String = "host: $HOST"
private const val TLS_LINE: String = "tls:"
private const val IDENTITY_LINE: String = "  identity:"
private const val CERTIFICATES_LINE: String = "    certificates: $CERTIFICATES"
private const val KEY_LINE: String = "    key: $KEY"
private const val ANCHORS_LINE: String = "  anchors: [$ANCHOR]"
private const val SERVER_LINE: String = "  serverName: $HOST"

private val text: String = listOf(
    HOST_LINE,
    "port: $FILE_PORT",
    "password: \${env:GATEWAY_PASSWORD}",
    TLS_LINE,
    IDENTITY_LINE,
    CERTIFICATES_LINE,
    KEY_LINE,
    ANCHORS_LINE,
    SERVER_LINE,
).joinToString(separator = "\n")

private fun locked(): IdentityMaterial =
    IdentityMaterial(certificates = CERTIFICATES, key = KEY, password = Secret(PHRASE))

private fun served(identity: IdentityMaterial): TlsMaterial =
    TlsMaterial(identity = identity, anchorNames = listOf(ANCHOR), serverName = HOST)

private fun meshOf(
    material: TlsMaterial,
    vararg trustDomains: String = arrayOf(TestPki.TRUST_DOMAIN, PARTNER),
): Section<GatewayModel, GatewayBuilder> = section(GatewaySection.definition) { _ ->
    meshContext(role = TlsRole.Server, material = material, trustDomains = trustDomains.toList(), at = TLS)
}

private suspend fun gatewayOf(text: String, environment: Environment = Environment.EMPTY): GatewayModel =
    GatewaySection.definition.valueOf(text, environment)

private suspend fun prepared(): Pair<MemoryMaterials, GatewayModel> {
    val source = MemoryMaterials()
    val pki = TestPki.create()
    source.identity(certificates = CERTIFICATES, key = KEY, identity = pki.server(TestPki.HOST))
    source.anchor(name = ANCHOR, anchor = pki.anchor)
    val model = gatewayOf(text, environment { variable(name = "GATEWAY_PASSWORD", value = PHRASE) })
    return source to model
}

private suspend fun preparedBy(
    source: MemoryMaterials,
    section: Section<GatewayModel, GatewayBuilder>,
): Outcome<Configured<GatewayBuilder>, SectionFailure> = section.prepare(gatewayOf(HOST_LINE), source.materials())

private fun <B> Outcome<Configured<B>, SectionFailure>.configured(): Configured<B> =
    shouldBeInstanceOf<Outcome.Success<Configured<B>>>().value

private fun Outcome<*, SectionFailure>.problems(): List<SectionProblem> =
    shouldBeInstanceOf<Outcome.Failure<SectionFailure>>().failure.problems

class SectionTest : FunSpec({
    context("a section") {
        test("turns a text with a secret reference and key material into the configuration of its addon") {
            val (source, model) = prepared()
            checkNotNull(model.password).toString() shouldNotContain PHRASE
            val configured = GatewaySection.prepare(model, source.materials()).configured()
            configured.section shouldBe SECTION
            configured.toString() shouldBe "Configured(section=gateway, steps=1)"
            val builder = GatewayBuilder()
            configured.applyTo(builder)
            val settings = builder.build()
            settings.host shouldBe HOST
            settings.port shouldBe FILE_PORT
            settings.password?.reveal { chars -> chars.concatToString() } shouldBe PHRASE
            val context = checkNotNull(settings.tls)
            context.configuration.identities.size shouldBe 1
            context.configuration.serverName shouldBe HOST
            GatewaySection.id shouldBe SECTION
            GatewaySection.toString() shouldBe "Section(gateway)"
            GatewaySection.isPlaintext(model) shouldBe false
        }

        test("reports every missing piece of key material at once") {
            val (source, model) = prepared()
            source.remove(KEY)
            source.remove(ANCHOR)
            val failure = GatewaySection.prepare(model, source.materials())
            failure.problems() shouldContainExactlyInAnyOrder listOf(
                SectionProblem.Material(at = IDENTITY_AT, failure = MaterialFailure.Missing),
                SectionProblem.Material(at = ANCHORS_AT, failure = MaterialFailure.Missing),
            )
            val refused = failure.shouldBeInstanceOf<Outcome.Failure<SectionFailure>>().failure
            refused.section shouldBe SECTION
            refused shouldBe SectionFailure(section = SECTION, problems = refused.problems)
            refused shouldNotBe SECTION
            refused.hashCode() shouldBe SectionFailure(section = SECTION, problems = refused.problems).hashCode()
            refused.toString() shouldNotContain KEY
        }

        test("reports a TLS configuration that breaks a rule of krypt at the place of its material") {
            val (source, model) = prepared()
            val serving = section<GatewayModel, GatewayBuilder>(GatewaySection.definition) { found ->
                context(TlsRole.Server, TlsMaterial(anchorNames = found.tls.anchors), at = TLS)
                problem(at = "/extra", failure = MaterialFailure.Malformed)
            }
            val problems = serving.prepare(model, source.materials()).problems()
            problems.map(SectionProblem::at) shouldBe listOf(TLS, "/extra")
            val refused = problems.first().shouldBeInstanceOf<SectionProblem.Refused>()
            refused.violations.isEmpty() shouldBe false
            val same = SectionProblem.Refused(at = TLS, violations = refused.violations)
            refused shouldBe same
            refused shouldNotBe TLS
            refused.hashCode() shouldBe same.hashCode()
            refused.toString() shouldBe """Refused(at="/tls", violations=${refused.violations.size})"""
        }
    }

    context("the key material of a text") {
        test("is read with its optional fields left out and with every field set") {
            val (source, _) = prepared()
            val lines = listOf(HOST_LINE, TLS_LINE, IDENTITY_LINE, CERTIFICATES_LINE)
            val sparse = gatewayOf(lines.joinToString(separator = "\n"))
            sparse.tls shouldBe TlsMaterial(identity = IdentityMaterial(certificates = CERTIFICATES))
            val full = listOf(
                HOST_LINE,
                TLS_LINE,
                IDENTITY_LINE,
                CERTIFICATES_LINE,
                KEY_LINE,
                "    password: \${env:KEY_PASSWORD}",
                ANCHORS_LINE,
                SERVER_LINE,
                "  verifyHostnames: false",
            )
            val variables = environment { variable(name = "KEY_PASSWORD", value = PHRASE) }
            val every = gatewayOf(full.joinToString(separator = "\n"), variables)
            every.tls.isHostnameVerified shouldBe false
            every.tls.identity shouldBe locked()
            val anonymous = section<GatewayModel, GatewayBuilder>(GatewaySection.definition) { found ->
                val context = context(TlsRole.Client, TlsMaterial(anchorNames = found.tls.anchors), at = TLS)
                configure { tls = context }
            }
            anonymous.prepare(every, source.materials()).configured()
            source.remove(ANCHOR)
            GatewaySection.prepare(every, source.materials()).problems() shouldBe
                listOf(SectionProblem.Material(at = ANCHORS_AT, failure = MaterialFailure.Missing))
            source.remove(KEY)
            GatewaySection.prepare(sparse, source.materials()).problems() shouldBe
                listOf(SectionProblem.Material(at = IDENTITY_AT, failure = MaterialFailure.NoKey))
        }
    }

    context("a context of the mesh") {
        test("requires and authorizes every peer of its trust domains and speaks h2") {
            val source = MemoryMaterials()
            val pki = TestPki.create()
            source.identity(certificates = CERTIFICATES, key = KEY, identity = pki.svid("orders"))
            source.anchor(name = ANCHOR, anchor = pki.anchor)
            val identity = IdentityMaterial(certificates = CERTIFICATES, key = KEY)
            val material = TlsMaterial(identity = identity, anchorNames = listOf(ANCHOR))
            val domains = listOf(TestPki.TRUST_DOMAIN, "Not A Domain")
            val meshed = section<GatewayModel, GatewayBuilder>(GatewaySection.definition) { _ ->
                val server = meshContext(role = TlsRole.Server, material = material, trustDomains = domains, at = TLS)
                val client = meshContext(role = TlsRole.Client, material = material, trustDomains = domains, at = TLS)
                configure { tls = server ?: client }
                checkNotNull(server).configuration.clientAuthentication shouldBe ClientAuthentication.Required
                checkNotNull(client).configuration.clientAuthentication shouldBe ClientAuthentication.None
                client.configuration.isHostnameVerified shouldBe false
                server.configuration.applicationProtocols shouldBe listOf("h2", "http/1.1")
                checkNotNull(server.configuration.authorizer)
            }
            val (_, model) = prepared()
            meshed.prepare(model, source.materials()).configured()
            val unanchored = section<GatewayModel, GatewayBuilder>(GatewaySection.definition) { _ ->
                meshContext(role = TlsRole.Client, material = material, trustDomains = domains, at = TLS)
            }
            val unloaded = unanchored.prepare(model, MemoryMaterials().materials())
            unloaded.problems().map(SectionProblem::at) shouldBe listOf(IDENTITY_AT, ANCHORS_AT)
            isTrustDomain(TestPki.TRUST_DOMAIN) shouldBe true
            isTrustDomain("Not A Domain") shouldBe false
        }

        test("trusts for every trust domain only its own authorities") {
            val (source, model) = prepared()
            source.anchor(name = PARTNER_ANCHOR, anchor = TestPki.create(PARTNER).anchor)
            source.anchor(name = NEXT_ANCHOR, anchor = TestPki.create(PARTNER).anchor)
            val material = TlsMaterial(
                identity = locked(),
                anchorNames = listOf(ANCHOR),
                domainAnchorNames = mapOf(PARTNER to listOf(PARTNER_ANCHOR, NEXT_ANCHOR)),
            )
            preparedBy(source, meshOf(material)).configured()
            val gateway = section<GatewayModel, GatewayBuilder>(GatewaySection.definition) { _ ->
                context(role = TlsRole.Client, material = material, at = TLS) shouldBe null
            }
            gateway.prepare(model, source.materials()).problems() shouldBe listOf(
                SectionProblem.Unbound(at = DOMAIN_ANCHORS_AT),
            )
        }

        test("refuses several authorities that several trust domains would share") {
            val (source, _) = prepared()
            source.anchor(name = PARTNER_ANCHOR, anchor = TestPki.create(PARTNER).anchor)
            val shared = TlsMaterial(identity = locked(), anchorNames = listOf(ANCHOR, PARTNER_ANCHOR))
            val problem = SectionProblem.SharedAnchors(at = ANCHORS_AT)
            val problems = preparedBy(source, meshOf(shared)).problems()
            problems shouldBe listOf(problem)
            problems.first().hashCode() shouldBe problem.hashCode()
            problem shouldNotBe SectionProblem.Unbound(at = ANCHORS_AT)
            problem.toString() shouldBe """SharedAnchors(at="/tls/anchors")"""
            val single = TlsMaterial(identity = locked(), anchorNames = listOf(ANCHOR, ANCHOR))
            preparedBy(source, meshOf(single)).configured()
            val rotating = TlsMaterial(identity = locked(), anchorNames = listOf(ANCHOR, PARTNER_ANCHOR))
            preparedBy(source, meshOf(rotating, TestPki.TRUST_DOMAIN)).configured()
        }

        test("reports the anchors of an unknown trust domain and a missing anchor of a known one") {
            val (source, _) = prepared()
            val material = TlsMaterial(
                identity = locked(),
                anchorNames = listOf(ANCHOR),
                domainAnchorNames = mapOf(PARTNER to listOf("missing.pem"), "other.example" to listOf(ANCHOR)),
            )
            val problems = preparedBy(source, meshOf(material)).problems()
            problems shouldBe listOf(
                SectionProblem.Material(at = "$DOMAIN_ANCHORS_AT/$PARTNER", failure = MaterialFailure.Missing),
                SectionProblem.Unbound(at = "$DOMAIN_ANCHORS_AT/other.example"),
            )
        }
    }

    context("the certificates of a section") {
        test("are loaded in their order and a missing one or an unbound name is a problem at its place") {
            val (source, model) = prepared()
            val loading = section<GatewayModel, GatewayBuilder>(GatewaySection.definition) { _ ->
                val loaded = certificates(listOf(ANCHOR, CERTIFICATES), at = "/certificates")
                loaded.size shouldBe 2
                certificates(listOf("missing.pem"), at = "/missing") shouldBe emptyList()
                unbound(at = JOB_AT)
            }
            val problems = loading.prepare(model, source.materials()).problems()
            problems shouldBe listOf(
                SectionProblem.Material(at = "/missing", failure = MaterialFailure.Missing),
                SectionProblem.Unbound(at = JOB_AT),
            )
            val unbound = SectionProblem.Unbound(at = JOB_AT)
            unbound.hashCode() shouldBe problems.last().hashCode()
            unbound shouldNotBe TLS
            unbound.toString() shouldBe """Unbound(at="/jobs/cleanup")"""
            val blank = source.materials().certificates(listOf(" "))
            blank.shouldBeInstanceOf<Outcome.Failure<MaterialFailure>>()
        }
    }

    context("the materials") {
        test("name no material when a name is blank and keep loading what is named") {
            val (source, _) = prepared()
            val materials = source.materials()
            val blank = IdentityMaterial(certificates = " ")
            materials.identity(blank).shouldBeInstanceOf<Outcome.Failure<MaterialFailure>>().failure shouldBe
                MaterialFailure.Missing
            materials.anchors(listOf("", ANCHOR)).shouldBeInstanceOf<Outcome.Failure<MaterialFailure>>()
            val long = IdentityMaterial(certificates = "a".repeat(LONG_NAME))
            val keyless = IdentityMaterial(certificates = CERTIFICATES, key = " ")
            materials.identity(keyless).shouldBeInstanceOf<Outcome.Failure<MaterialFailure>>()
            materials.anchors(listOf("gateway/unknown.pem")).shouldBeInstanceOf<Outcome.Failure<MaterialFailure>>()
            materials.identity(long).shouldBeInstanceOf<Outcome.Failure<MaterialFailure>>()
            materials.anchors(listOf(ANCHOR)).shouldBeInstanceOf<Outcome.Success<*>>()
            val locked = locked()
            materials.identity(locked).shouldBeInstanceOf<Outcome<*, MaterialFailure>>()
            locked.password?.reveal() shouldBe PHRASE
            materials.toString() shouldNotContain PHRASE
        }
    }

    context("the key material of a model") {
        test("shows its names but never a password") {
            val locked = locked()
            locked.toString() shouldNotContain PHRASE
            IdentityMaterial(certificates = CERTIFICATES).toString() shouldBe
                """IdentityMaterial(certificates="$CERTIFICATES", key="$CERTIFICATES", password=none)"""
            locked shouldBe locked()
            locked.hashCode() shouldBe locked().hashCode()
            locked shouldNotBe IdentityMaterial(certificates = CERTIFICATES)
            val tls = served(locked)
            tls shouldBe served(locked())
            tls.hashCode() shouldBe served(locked()).hashCode()
            tls shouldNotBe TlsMaterial()
            tls.toString() shouldNotContain PHRASE
            TlsMaterial().toString() shouldBe
                "TlsMaterial(identity=none, anchors=[], serverName=none, isHostnameVerified=true, domainAnchors={})"
            val material = SectionProblem.Material(at = TLS, failure = MaterialFailure.Missing)
            material shouldNotBe TLS
            tls shouldNotBe TLS
            locked shouldNotBe TLS
            material.hashCode() shouldBe SectionProblem.Material(at = TLS, failure = MaterialFailure.Missing).hashCode()
            material.toString() shouldBe """Material(at="/tls", failure=Missing)"""
        }
    }

    context("an addon installed from its section") {
        test("takes the section first and the code of the caller last") {
            val (source, model) = prepared()
            val configured = GatewaySection.prepare(model, source.materials()).configured()
            val settings = withTestService(
                configure = { kaddon { install(Gateway, configured) { port = CODE_PORT } } },
            ) { tested -> checkNotNull(tested.addon(Gateway)) }
            settings.host shouldBe HOST
            settings.port shouldBe CODE_PORT
            val fromFile = withTestService(configure = { kaddon { install(Gateway, configured) } }) { tested ->
                checkNotNull(tested.addon(Gateway))
            }
            fromFile.port shouldBe FILE_PORT
        }
    }
})
