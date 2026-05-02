# Kotlin SDK for Coinbase AgentKit — Full Technical Plan

> Revised and validated against CDP API v2. Incorporates exception hierarchy, retry logic,
> idempotency, structured logging, JaCoCo coverage enforcement, KtLint/Detekt, SemVer release
> process, complete open-source scaffolding, and all corrections identified during agent review:
> dual PEM format handling, `@Transient` field contract, idempotency key safety,
> `walletSecret` threading, strict network ID validation, and Maven group ID policy.

---

## Table of Contents

1. [Background & Research Summary](#1-background--research-summary)
2. [Architecture Overview](#2-architecture-overview)
3. [Tech Stack Decisions](#3-tech-stack-decisions)
4. [Phase 0 — Open-Source Scaffolding](#4-phase-0--open-source-scaffolding-day-1)
5. [Phase 1 — Project Bootstrap](#5-phase-1--project-bootstrap-weeks-12)
6. [Phase 2 — CDP REST Client](#6-phase-2--cdp-rest-client-weeks-23)
7. [Phase 3 — Core Abstractions](#7-phase-3--core-abstractions-weeks-34)
8. [Phase 4 — CdpWalletProvider](#8-phase-4--cdpwalletprovider-weeks-45)
9. [Phase 5 — Built-in Action Providers](#9-phase-5--built-in-action-providers-weeks-56)
10. [Phase 6 — Framework Extensions](#10-phase-6--framework-extensions-weeks-78)
11. [Phase 7 — Testing Strategy](#11-phase-7--testing-strategy-weeks-79)
12. [Phase 8 — Examples](#12-phase-8--examples-week-9)
13. [Phase 9 — Publishing & CI/CD](#13-phase-9--publishing--cicd-week-10)
14. [Full Project Roadmap](#14-full-project-roadmap)
15. [Key References](#15-key-references)

---

## 1. Background & Research Summary

AgentKit is Coinbase Developer Platform's toolkit for giving AI agents a crypto wallet and onchain
interaction capabilities. It is designed to be both framework-agnostic and wallet-agnostic. Official
SDK support currently exists only in TypeScript and Python. The CDP SDK itself (the underlying wallet
layer) is available in TypeScript, Python, and Go — with no official Kotlin/JVM support.

This makes a Kotlin SDK a meaningful, non-trivial open-source contribution that fills a genuine gap
in the ecosystem. It targets the Android and server-side JVM developer communities who want to build
AI agents with onchain capabilities without leaving the JVM.

CDP Wallets v2 uses a TEE (Trusted Execution Environment) architecture where private keys are
generated and used for signing inside an AWS Nitro Enclave. Unencrypted keys are never exposed —
not even to Coinbase. Developers authenticate using scoped API credentials and a separate wallet
secret that is used to generate a Wallet Authentication JWT sent in the `X-Wallet-Auth` header on
wallet-authenticated operations, including account creation and transaction signing (see Phase 4).
This security model must be documented prominently for SDK users.

The Kotlin SDK calls the CDP REST API v2 directly, mirroring the same layered design used by the
TypeScript and Python reference implementations.

---

## 2. Architecture Overview

The SDK is structured in four layers:

```
┌─────────────────────────────────────────────────────────────────┐
│                  Framework Extension Layer                       │
│   LangChain4j  │  Spring AI  │  MCP Server  │  Raw Tool DSL     │
│   Adapts AgentKit actions into AI framework tool formats         │
└────────────────────────────┬────────────────────────────────────┘
                             │
┌────────────────────────────▼────────────────────────────────────┐
│                       AgentKit Core                              │
│   AgentKit class · AgentKitConfig · Action registry              │
│   ActionProvider interface · WalletProvider interface            │
│   Network model · Tool schema serialiser                         │
└────────────────────────────┬────────────────────────────────────┘
                             │
┌────────────────────────────▼────────────────────────────────────┐
│                       Provider Layer                             │
│  CdpWalletProvider  │  ViemProvider  │  WalletActions            │
│  TEE / MPC keys     │  External EOA  │  DeFiActions              │
│  EVM + Solana       │  signer        │  Swap, stake, Pyth        │
└────────────────────────────┬────────────────────────────────────┘
                             │
┌────────────────────────────▼────────────────────────────────────┐
│              CDP REST API v2 + JWT Auth                          │
│  Ktor HTTP client · ECDSA P-256 / Ed25519 JWT signing            │
│  EVM · Solana · Policy · Faucet endpoints                        │
│  base-mainnet / base-sepolia / all EVM chains                    │
└─────────────────────────────────────────────────────────────────┘
```

**Module structure:**

```
agentkit-kotlin/
├── agentkit-core/              # Core interfaces + AgentKit class
├── agentkit-cdp-client/        # CDP REST client + JWT auth
├── agentkit-wallet-cdp/        # CdpWalletProvider
├── agentkit-actions-wallet/    # WalletActionProvider (transfer, deploy, balance)
├── agentkit-actions-defi/      # DeFiActionProvider (swap, stake, Pyth prices)
├── agentkit-langchain4j/       # LangChain4j extension
├── agentkit-spring-ai/         # Spring AI extension
├── agentkit-mcp/               # Model Context Protocol server
├── examples/
│   ├── chatbot-langchain4j/
│   ├── defi-executor/
│   └── mass-payout/
├── docs-site/                  # Docusaurus + Dokka
├── gradle.properties           # GROUP, VERSION_NAME, POM_* — single source of truth
├── build.gradle.kts
└── settings.gradle.kts
```

---

## 3. Tech Stack Decisions

| Concern | Choice | Rationale |
|---|---|---|
| Language | Kotlin 1.9+ (JVM 17) | Coroutines, sealed classes, DSL builders |
| HTTP client | Ktor Client (CIO engine) | Suspending, multiplatform-ready |
| Serialisation | `kotlinx.serialization` | Compile-time safe, no reflection |
| Crypto / JWT | Bouncy Castle + `nimbus-jose-jwt` | Ed25519 + ECDSA P-256/SEC1 signing for CDP auth |
| Logging | SLF4J API + Logback | Standard JVM logging, user-replaceable backend |
| Build | Gradle KTS + version catalog | Type-safe build scripts, centralised deps |
| Code quality | KtLint + Detekt | Linting and static analysis on every PR |
| Coverage | JaCoCo (≥ 80% enforced per module) | Build fails below threshold |
| Testing | JUnit 5 + MockK + WireMock | Mock HTTP server for all API interactions |
| Benchmarks | JMH | JWT generation p99 < 5ms target |
| Docs | Dokka (API ref) + Docusaurus (guides) | Standard Kotlin doc toolchain |
| Publishing | Maven Central via `vanniktech/gradle-maven-publish-plugin` | Standard JVM distribution |
| CI | GitHub Actions (matrix JVM 17/21) | Tag-triggered publish |

---

## 4. Phase 0 — Open-Source Scaffolding (Day 1)

Create these files before writing any SDK code. They are required for Maven Central publishing and
set the tone for community contributions.

**Repository files to create on day 1:**

```
agentkit-kotlin/
├── LICENSE                           # Apache-2.0 full SPDX text
├── CONTRIBUTING.md                   # Contribution workflow, commit conventions, PR process
├── CODE_OF_CONDUCT.md                # Contributor Covenant v2.1 full text
├── SECURITY.md                       # Responsible disclosure: GitHub Security Advisory URL
├── CHANGELOG.md                      # Keep-a-Changelog format, SemVer
├── gradle.properties                 # Maven coordinates — single source of truth (see §13.1)
├── .github/
│   ├── ISSUE_TEMPLATE/
│   │   ├── bug_report.yml
│   │   └── feature_request.yml
│   └── PULL_REQUEST_TEMPLATE.md
```

**Versioning policy (document in `CONTRIBUTING.md`):**

Follow Semantic Versioning strictly. During `0.x.y` incubation, breaking changes are allowed in
minor bumps — document every one in `CHANGELOG.md`. The first stable release is `1.0.0` once all
framework extensions are tested and the public API surface is frozen. Use annotated Git tags
(`git tag -a v0.1.0 -m "initial release"`). The GitHub Actions release job triggers only on tag
push matching `v*`.

**`CHANGELOG.md` starter format:**

```markdown
# Changelog

All notable changes to this project will be documented in this file.
Format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).
This project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

## [0.1.0] - YYYY-MM-DD
### Added
- Initial release: CDP REST client, CdpWalletProvider, WalletActionProvider
- LangChain4j, Spring AI, and MCP extensions
- LangChain4j chatbot, DeFi executor, and mass payout examples
```

---

## 5. Phase 1 — Project Bootstrap (Weeks 1–2)

### 5.1 — `settings.gradle.kts`

```kotlin
rootProject.name = "agentkit-kotlin"
include(
    "agentkit-core",
    "agentkit-cdp-client",
    "agentkit-wallet-cdp",
    "agentkit-actions-wallet",
    "agentkit-actions-defi",
    "agentkit-langchain4j",
    "agentkit-spring-ai",
    "agentkit-mcp",
)
```

### 5.2 — Root `build.gradle.kts`

```kotlin
plugins {
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.mavenPublish) apply false
    alias(libs.plugins.ktlint) apply false
    alias(libs.plugins.detekt) apply false
    alias(libs.plugins.dokka) apply false
}

subprojects {
    apply(plugin = "org.jlleitschuh.gradle.ktlint")
    apply(plugin = "io.gitlab.arturbosch.detekt")
    apply(plugin = "jacoco")

    tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
        kotlinOptions {
            jvmTarget = "17"
            freeCompilerArgs = listOf(
                "-Xjsr305=strict",
                "-opt-in=kotlinx.coroutines.ExperimentalCoroutinesApi",
            )
        }
    }

    tasks.withType<Test>().configureEach {
        useJUnitPlatform()
    }

    tasks.jacocoTestReport {
        reports { xml.required = true }
    }

    // Enforced at subproject level so no module can hide below the threshold
    tasks.jacocoTestCoverageVerification {
        violationRules {
            rule { limit { minimum = "0.80".toBigDecimal() } }
        }
    }

    tasks.check {
        dependsOn(tasks.jacocoTestCoverageVerification)
    }
}
```

### 5.3 — `gradle/libs.versions.toml`

```toml
[versions]
kotlin            = "1.9.25"
ktor              = "2.3.12"
coroutines        = "1.8.1"
serialization     = "1.7.1"
nimbusJose        = "9.40"
bouncyCastle      = "1.78.1"
slf4j             = "2.0.13"
logback           = "1.5.6"
langchain4j       = "0.32.0"
springAi          = "1.0.0"
mcpKotlin         = "0.4.0"
junit             = "5.11.0"
mockk             = "1.13.11"
wireMock          = "3.6.0"
jmh               = "1.37"
dokka             = "1.9.20"
ktlint            = "12.1.1"
detekt            = "1.23.6"
mavenPublish      = "0.29.0"

[libraries]
ktor-client-core          = { module = "io.ktor:ktor-client-core",                         version.ref = "ktor" }
ktor-client-cio           = { module = "io.ktor:ktor-client-cio",                          version.ref = "ktor" }
ktor-content-negotiation  = { module = "io.ktor:ktor-client-content-negotiation",          version.ref = "ktor" }
ktor-serialization-json   = { module = "io.ktor:ktor-serialization-kotlinx-json",          version.ref = "ktor" }
ktor-client-logging       = { module = "io.ktor:ktor-client-logging",                      version.ref = "ktor" }
kotlinx-serialization     = { module = "org.jetbrains.kotlinx:kotlinx-serialization-json", version.ref = "serialization" }
kotlinx-coroutines        = { module = "org.jetbrains.kotlinx:kotlinx-coroutines-core",    version.ref = "coroutines" }
kotlinx-coroutines-test   = { module = "org.jetbrains.kotlinx:kotlinx-coroutines-test",    version.ref = "coroutines" }
nimbus-jose               = { module = "com.nimbusds:nimbus-jose-jwt",                     version.ref = "nimbusJose" }
bouncy-castle             = { module = "org.bouncycastle:bcpkix-jdk18on",                  version.ref = "bouncyCastle" }
slf4j-api                 = { module = "org.slf4j:slf4j-api",                              version.ref = "slf4j" }
logback-classic           = { module = "ch.qos.logback:logback-classic",                   version.ref = "logback" }
langchain4j-core          = { module = "dev.langchain4j:langchain4j-core",                 version.ref = "langchain4j" }
spring-ai-core            = { module = "org.springframework.ai:spring-ai-core",            version.ref = "springAi" }
mcp-kotlin-sdk            = { module = "io.modelcontextprotocol:kotlin-sdk",               version.ref = "mcpKotlin" }
junit-jupiter             = { module = "org.junit.jupiter:junit-jupiter",                  version.ref = "junit" }
mockk                     = { module = "io.mockk:mockk",                                   version.ref = "mockk" }
wiremock                  = { module = "org.wiremock:wiremock-jetty12",                    version.ref = "wireMock" }
jmh-core                  = { module = "org.openjdk.jmh:jmh-core",                        version.ref = "jmh" }

[plugins]
kotlin-jvm           = { id = "org.jetbrains.kotlin.jvm",                  version.ref = "kotlin" }
kotlin-serialization = { id = "org.jetbrains.kotlin.plugin.serialization", version.ref = "kotlin" }
dokka                = { id = "org.jetbrains.dokka",                        version.ref = "dokka" }
ktlint               = { id = "org.jlleitschuh.gradle.ktlint",              version.ref = "ktlint" }
detekt               = { id = "io.gitlab.arturbosch.detekt",                version.ref = "detekt" }
mavenPublish         = { id = "com.vanniktech.maven.publish",               version.ref = "mavenPublish" }
```

---

## 6. Phase 2 — CDP REST Client (Weeks 2–3)

### 6.1 — API v2 alignment

The CDP API v2 is the current authoritative surface. All path prefixes are versioned per sub-API.
Define them as constants so a future version bump is a one-line change:

```kotlin
// agentkit-cdp-client/src/main/kotlin/coinbase/agentkit/client/CdpApiConfig.kt

object CdpApiConfig {
    const val BASE_URL   = "https://api.coinbase.com"
    const val EVM_V1     = "/evm/v1"      // EVM accounts, transactions, balances
    const val SOLANA_V1  = "/solana/v1"   // Solana accounts
    const val POLICY_V1  = "/policy/v1"   // Policy engine
    const val FAUCET_V1  = "/faucet/v1"   // Testnet faucet
    const val ONCHAIN_V1 = "/onchain/v1"  // Onchain data (token prices, etc.)
}
```

### 6.2 — JWT authentication (Ed25519 + ECDSA, both PEM formats supported)

CDP API keys support both Ed25519 (preferred, newer) and ECDSA P-256. The JWT must include `sub`,
`iss: "cdp"`, `aud: ["cdp_service"]`, `nbf`, `exp` (120 s), and a `uris` claim formatted as
`"METHOD host/path"`.

**Key format handling:** CDP portal issues ECDSA keys in PKCS#8 format
(`-----BEGIN PRIVATE KEY-----`). Keys generated by OpenSSL and other tools often use the
SEC1/traditional format (`-----BEGIN EC PRIVATE KEY-----`). The SDK handles both. A third,
unrecognised header throws `IllegalArgumentException` with a clear message — it never silently
parses the wrong format.

```kotlin
sealed class CdpApiKey {
    abstract val keyId: String
    data class Ed25519Key(override val keyId: String, val privateKeyBase64: String) : CdpApiKey()
    data class EcdsaKey(override val keyId: String, val pemPrivateKey: String) : CdpApiKey()
}

object CdpJwtSigner {
    private val log = LoggerFactory.getLogger(CdpJwtSigner::class.java)

    fun buildJwt(key: CdpApiKey, method: String, host: String, path: String): String {
        val uri = "${method.uppercase()} $host$path"
        val now = Instant.now()
        val claims = JWTClaimsSet.Builder()
            .subject(key.keyId)
            .issuer("cdp")
            .audience("cdp_service")
            .notBeforeTime(Date.from(now))
            .expirationTime(Date.from(now.plusSeconds(120)))
            .claim("uris", listOf(uri))
            .build()
        val header = JWSHeader.Builder(
            if (key is CdpApiKey.Ed25519Key) JWSAlgorithm.EdDSA else JWSAlgorithm.ES256
        ).keyID(key.keyId).build()

        return when (key) {
            is CdpApiKey.Ed25519Key -> {
                val raw  = Base64.getDecoder().decode(key.privateKeyBase64)
                val seed = raw.copyOf(32)
                val octetKey = OctetKeyPair
                    .Builder(Curve.Ed25519, Base64URL.encode(raw.copyOfRange(32, 64)))
                    .d(Base64URL.encode(seed))
                    .build()
                SignedJWT(header, claims).apply { sign(Ed25519Signer(octetKey)) }.serialize()
            }
            is CdpApiKey.EcdsaKey -> {
                val pk = loadEcPrivateKey(key.pemPrivateKey)
                SignedJWT(header, claims).apply { sign(ECDSASigner(pk as ECPrivateKey)) }.serialize()
            }
        }.also {
            log.debug("Generated JWT for {} {} (expires 120s)", method, path)
        }
    }

    /**
     * Loads an EC private key from PEM, handling both common formats:
     *
     * - PKCS#8  (`-----BEGIN PRIVATE KEY-----`)     — issued by CDP portal; parsed via
     *   standard JCA [PKCS8EncodedKeySpec]. No BouncyCastle PEMParser required.
     * - SEC1/traditional (`-----BEGIN EC PRIVATE KEY-----`) — issued by OpenSSL and other
     *   tools; parsed via BouncyCastle [PEMParser] + [JcaPEMKeyConverter].
     *
     * Throws [IllegalArgumentException] for any unrecognised PEM header, giving the caller
     * an actionable message rather than a cryptic ASN.1 parse failure.
     */
    internal fun loadEcPrivateKey(pem: String): PrivateKey = when {
        pem.contains("BEGIN PRIVATE KEY") -> {
            // PKCS#8 — standard Java path
            val stripped = pem
                .replace("-----BEGIN PRIVATE KEY-----", "")
                .replace("-----END PRIVATE KEY-----", "")
                .replace("\\s".toRegex(), "")
            val encoded = Base64.getDecoder().decode(stripped)
            KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(encoded))
        }
        pem.contains("BEGIN EC PRIVATE KEY") -> {
            // SEC1/traditional — requires BouncyCastle PEMParser
            Security.addProvider(BouncyCastleProvider())
            val reader    = PEMParser(StringReader(pem))
            val pemObject = reader.readObject()
                ?: throw IllegalArgumentException(
                    "Could not parse EC PRIVATE KEY PEM block. " +
                    "Ensure the key is a valid SEC1-encoded EC private key."
                )
            JcaPEMKeyConverter()
                .setProvider("BC")
                .getPrivateKey(pemObject as org.bouncycastle.asn1.pkcs.PrivateKeyInfo)
        }
        else -> throw IllegalArgumentException(
            "Unrecognised PEM format. Expected '-----BEGIN PRIVATE KEY-----' (PKCS#8, " +
            "issued by CDP portal) or '-----BEGIN EC PRIVATE KEY-----' (SEC1/OpenSSL). " +
            "Received a PEM block with an unsupported header."
        )
    }
}
```

### 6.3 — Exception hierarchy

The CDP API returns structured errors with `errorType`, `errorMessage`, `correlationId`, and
`errorLink`. Map these to a Kotlin sealed exception hierarchy so callers can handle specific cases:

```kotlin
// agentkit-core/src/main/kotlin/coinbase/agentkit/core/exceptions/

sealed class AgentKitException(message: String, cause: Throwable? = null) :
    RuntimeException(message, cause)

data class CdpApiException(
    val httpStatus: Int,
    val errorType: String,
    val errorMessage: String,
    val correlationId: String,
    val errorLink: String,
) : AgentKitException(
    "CDP API error [$httpStatus/$errorType]: $errorMessage (correlationId=$correlationId)"
)

class CdpAuthException(val correlationId: String) : AgentKitException(
    "Authentication failed (correlationId=$correlationId). " +
    "Verify your API key ID and secret at https://portal.cdp.coinbase.com"
)

class CdpRateLimitException(val retryAfter: Int, correlationId: String) : AgentKitException(
    "Rate limit exceeded. Retry after ${retryAfter}s (correlationId=$correlationId)"
)

class CdpNetworkException(message: String, cause: Throwable) :
    AgentKitException("Network error: $message", cause)

class AgentKitActionExecutionException(actionName: String, cause: Throwable) :
    AgentKitException("Action '$actionName' failed: ${cause.message}", cause)

@Serializable
data class CdpErrorBody(
    val errorType: String,
    val errorMessage: String,
    val correlationId: String = "",
    val errorLink: String = "",
)
```

### 6.4 — HTTP client with retry, back-off, and structured logging

```kotlin
class CdpHttpClient(
    private val key: CdpApiKey,
    private val baseUrl: String = CdpApiConfig.BASE_URL,
    private val maxRetries: Int = 3,
) {
    private val log = LoggerFactory.getLogger(CdpHttpClient::class.java)
    private val json = Json { ignoreUnknownKeys = true }

    private val http = HttpClient(CIO) {
        install(ContentNegotiation) { json(json) }
        install(HttpTimeout) { requestTimeoutMillis = 30_000 }
        install(Logging) {
            logger = object : Logger {
                override fun log(message: String) =
                    this@CdpHttpClient.log.debug("[ktor] {}", message)
            }
            level = LogLevel.INFO
        }
    }

    suspend inline fun <reified T> get(path: String): T =
        executeWithRetry("GET", path) {
            http.get("$baseUrl$path") { authorize("GET", path) }
        }

    /**
     * Issues a POST request.
     *
     * [idempotencyKey] should always be supplied for state-mutating operations.
     * Use [UUID.randomUUID().toString()] for per-call uniqueness (ad-hoc sends),
     * or [idempotencyKey(seed)] for deterministic deduplication (batch operations).
     *
     * [walletSecret] is used to generate the Wallet Authentication JWT for
     * wallet-authenticated endpoints. The generated JWT is sent in the
     * `X-Wallet-Auth` header.
     */
    suspend inline fun <reified T, reified B : Any> post(
        path: String,
        body: B,
        idempotencyKey: String? = null,
        walletSecret: String? = null,
    ): T = executeWithRetry("POST", path) {
        http.post("$baseUrl$path") {
            authorize("POST", path)
            idempotencyKey?.let { header("Idempotency-Key", it) }
            walletSecret?.let {
                header("X-Wallet-Auth", CdpWalletJwtSigner.buildJwt(it, "POST", hostFromBaseUrl(), path))
            }
            contentType(ContentType.Application.Json)
            setBody(body)
        }
    }

    private fun HttpRequestBuilder.authorize(method: String, path: String) {
        val host = baseUrl.removePrefix("https://")
        header(
            HttpHeaders.Authorization,
            "Bearer ${CdpJwtSigner.buildJwt(key, method, host, path)}",
        )
    }

    private suspend inline fun <reified T> executeWithRetry(
        method: String,
        path: String,
        crossinline block: suspend () -> HttpResponse,
    ): T {
        var lastException: Throwable? = null
        repeat(maxRetries) { attempt ->
            try {
                val response = block()
                return when (response.status.value) {
                    in 200..299 -> response.body()
                    401 -> {
                        val err = response.body<CdpErrorBody>()
                        throw CdpAuthException(err.correlationId)  // never retry auth failures
                    }
                    429 -> {
                        val retryAfter = response.headers["Retry-After"]?.toIntOrNull() ?: 60
                        val err = response.body<CdpErrorBody>()
                        log.warn("Rate limited on {} {} — waiting {}s", method, path, retryAfter)
                        delay(retryAfter * 1_000L)
                        lastException = CdpRateLimitException(retryAfter, err.correlationId)
                        return@repeat
                    }
                    in 500..599 -> {
                        val err = runCatching { response.body<CdpErrorBody>() }.getOrElse {
                            CdpErrorBody("internal_server_error", "Server error ${response.status.value}")
                        }
                        val backoffMs = (Math.pow(2.0, attempt.toDouble()) * 500).toLong()
                        log.warn(
                            "CDP 5xx on {} {} (attempt {}/{}) — retrying in {}ms — correlationId={}",
                            method, path, attempt + 1, maxRetries, backoffMs, err.correlationId,
                        )
                        delay(backoffMs)
                        lastException = CdpApiException(
                            response.status.value, err.errorType,
                            err.errorMessage, err.correlationId, err.errorLink,
                        )
                        return@repeat
                    }
                    else -> {
                        val err = response.body<CdpErrorBody>()
                        throw CdpApiException(
                            response.status.value, err.errorType,
                            err.errorMessage, err.correlationId, err.errorLink,
                        )
                    }
                }
            } catch (e: CdpAuthException) { throw e }   // propagate immediately, no retry
            catch (e: IOException) {
                log.warn("Network error on {} {} (attempt {})", method, path, attempt + 1, e)
                delay((Math.pow(2.0, attempt.toDouble()) * 500).toLong())
                lastException = CdpNetworkException(e.message ?: "IO error", e)
            }
        }
        throw lastException ?: AgentKitException("Request failed after $maxRetries attempts")
    }
}
```

### 6.5 — Idempotency support

The CDP API v2 supports idempotency keys on all write operations to prevent duplicate side effects
on retry. Two helpers cover both use cases:

```kotlin
/**
 * Returns a stable idempotency key derived from a deterministic [seed] string via UUID v3
 * (name-based). Use this when the same logical operation should produce the same key across
 * process restarts — for example, keying a batch payment row by its stable row ID.
 *
 * For operations where per-call uniqueness is needed (ad-hoc transfers, one-off sends),
 * use UUID.randomUUID().toString() directly at the call site.
 *
 * NEVER use System.nanoTime() as a seed — it is not stable across process restarts and
 * provides no deduplication guarantee if the process crashes mid-batch.
 */
fun idempotencyKey(seed: String): String =
    UUID.nameUUIDFromBytes(seed.toByteArray(Charsets.UTF_8)).toString()
```

Idempotency key strategy per call site:

| Call site | Strategy | Rationale |
|---|---|---|
| `sendTransaction` (ad-hoc) | `UUID.randomUUID()` default param | Each call is intentionally unique |
| `sendTransaction` (batch) | `idempotencyKey("${rowId}:${address}:${amount}")` | Safe to retry the same row |
| `createAccount` | `idempotencyKey("create:${accountName ?: "default"}:${networkId}")` | Idempotent creation |
| `deployContract` | `UUID.randomUUID()` | Deployment is always a distinct operation |

### 6.6 — Complete typed endpoint models

All endpoints required by AgentKit, modelled as `@Serializable` data classes.

**`@Transient` contract:** Fields annotated `@Transient` are intentionally excluded from
serialisation by `kotlinx.serialization`. They exist solely to carry data needed by the caller
to construct the URL path before invoking `client.post(...)`. They must never appear in the HTTP
request body, and the field values will always be empty strings when deserialised. A required
serialisation correctness test is included immediately below.

```kotlin
// EVM Accounts
@Serializable data class CreateEvmAccountRequest(val name: String? = null)
@Serializable data class ImportAccountRequest(val mnemonicPhrase: String, val network: String)
@Serializable data class EvmAccount(val address: String, val name: String, val network: String)
@Serializable data class ListEvmAccountsResponse(
    val accounts: List<EvmAccount>,
    val nextPageToken: String? = null,
)

// Transactions
/**
 * Request body for sending an EVM transaction.
 *
 * @property fromAddress NOT serialised (@Transient). Used by [CdpWalletProvider] to
 *   construct the URL path: `/evm/v1/accounts/{fromAddress}/send-transaction`.
 *   Never send this field in the request body.
 * @property idempotencySeed NOT serialised (@Transient). Used by [CdpWalletProvider]
 *   to derive the idempotency key before calling [CdpHttpClient.post]. Never sent.
 */
@Serializable data class SendTransactionRequest(
    val network: String,
    val to: String,
    val value: String,           // hex-encoded wei, e.g. "0x38D7EA4C68000"
    val data: String? = null,    // hex-encoded calldata
    val gasLimit: String? = null,
    @Transient val fromAddress: String = "",       // URL path only — never serialised
    @Transient val idempotencySeed: String = "",   // idempotency seed — never serialised
)

@Serializable data class TransactionResponse(
    val transactionHash: String,
    val status: String,   // "pending" | "confirmed" | "failed"
    val network: String,
)

// Message signing
@Serializable data class SignMessageRequest(val message: String)
@Serializable data class SignMessageResponse(val signature: String)

// Smart contract deployment
@Serializable data class DeployContractRequest(
    val network: String,
    val abi: JsonArray,
    val bytecode: String,
    val constructorArgs: JsonArray? = null,
)
@Serializable data class DeployContractResponse(
    val transactionHash: String,
    val contractAddress: String? = null,
)

// Token balances
@Serializable data class TokenBalance(val assetId: String, val amount: String, val decimals: Int)
@Serializable data class BalancesResponse(val balances: List<TokenBalance>)

// Faucet (testnet only)
@Serializable data class FaucetRequest(
    val address: String,
    val network: String,
    val token: String = "eth",
)
@Serializable data class FaucetResponse(val transactionHash: String)

// Solana
@Serializable data class CreateSolanaAccountRequest(val name: String? = null)
@Serializable data class SolanaAccount(val address: String, val name: String)
@Serializable data class SolanaSendTransactionRequest(
    val network: String,
    val transaction: String,   // base64-encoded serialised Solana transaction
)
@Serializable data class SolanaTransactionResponse(val signature: String, val status: String)
```

**Required serialisation correctness test:**

```kotlin
@Test fun `SendTransactionRequest Transient fields are absent from serialised JSON`() {
    val req = SendTransactionRequest(
        network          = "base-sepolia",
        to               = "0xABC",
        value            = "0x1",
        fromAddress      = "0xSENDER",
        idempotencySeed  = "batch-row-42",
    )
    val json = Json.encodeToString(req)
    assertFalse("fromAddress"     in json, "fromAddress must not appear in serialised body")
    assertFalse("idempotencySeed" in json, "idempotencySeed must not appear in serialised body")
    assertTrue("base-sepolia"     in json, "network must be present")
    assertTrue("0xABC"            in json, "to must be present")
}
```

---

## 7. Phase 3 — Core Abstractions (Weeks 3–4)

### 7.1 — Interfaces

```kotlin
// agentkit-core/src/main/kotlin/coinbase/agentkit/core/

interface WalletProvider {
    val network: Network
    suspend fun getDefaultAddress(): String
    suspend fun getBalance(assetId: String): BigDecimal
    suspend fun signMessage(message: String): String
    /**
     * Sends a transaction. [idempotencyKey] defaults to a random UUID for ad-hoc sends.
     * For batch operations where safe retry across process restarts is needed, supply a
     * stable key derived from the row/operation ID via [idempotencyKey(seed)].
     */
    suspend fun sendTransaction(
        to: String,
        value: BigDecimal,
        data: String? = null,
        idempotencyKey: String = UUID.randomUUID().toString(),
    ): String
    suspend fun deployContract(abi: String, bytecode: String, args: List<Any>): String
}

interface ActionProvider {
    val name: String
    fun supportsNetwork(network: Network): Boolean
    fun getActions(): List<AgentKitAction>
}

data class AgentKitAction(
    val name: String,
    val description: String,
    val inputSchema: JsonObject,           // full JSON Schema object
    val requiredFields: List<String> = emptyList(),
    val execute: suspend (JsonObject) -> String,
)
```

### 7.2 — `Network` and `Networks` (strict validation — no silent chainId=0)

A silent `chainId = 0` fallback would corrupt EIP-155 transaction signatures downstream.
`Networks.fromId` throws `IllegalArgumentException` for any unrecognised ID with a message that
tells the developer what to do next. Custom networks are constructed via `Networks.custom()`,
which enforces `chainId > 0`. Solana networks use `chainId = -1` as a sentinel — they are
non-EVM and a chainId is not meaningful; downstream code must check `network.isEvm` before any
EVM-specific operation.

```kotlin
data class Network(
    val id: String,            // e.g. "base-mainnet", "base-sepolia"
    val chainId: Int,          // EVM chain ID; -1 sentinel for non-EVM (Solana)
    val displayName: String,
    val isEvm: Boolean = true,
)

object Networks {
    val BASE_MAINNET     = Network("base-mainnet",     8453,     "Base Mainnet")
    val BASE_SEPOLIA     = Network("base-sepolia",     84532,    "Base Sepolia")
    val ETHEREUM         = Network("ethereum",          1,        "Ethereum Mainnet")
    val ETHEREUM_SEPOLIA = Network("ethereum-sepolia",  11155111, "Ethereum Sepolia")
    val SOLANA_MAINNET   = Network("solana-mainnet",   -1,       "Solana Mainnet",  isEvm = false)
    val SOLANA_DEVNET    = Network("solana-devnet",    -1,       "Solana Devnet",   isEvm = false)

    /**
     * Returns the [Network] for the given [id], or throws [IllegalArgumentException].
     *
     * A silent chainId=0 fallback is intentionally NOT provided — it would corrupt EIP-155
     * signatures. For custom or private EVM networks, use [Networks.custom].
     */
    fun fromId(id: String): Network = when (id) {
        "base-mainnet"     -> BASE_MAINNET
        "base-sepolia"     -> BASE_SEPOLIA
        "ethereum"         -> ETHEREUM
        "ethereum-sepolia" -> ETHEREUM_SEPOLIA
        "solana-mainnet"   -> SOLANA_MAINNET
        "solana-devnet"    -> SOLANA_DEVNET
        else -> throw IllegalArgumentException(
            "Unknown network ID: '$id'. Supported networks: base-mainnet, base-sepolia, " +
            "ethereum, ethereum-sepolia, solana-mainnet, solana-devnet. " +
            "For a custom or private EVM network, use Networks.custom(id, chainId, displayName)."
        )
    }

    /**
     * Creates a custom EVM [Network] for private chains or networks not yet built into the SDK.
     * [chainId] must be a positive integer — 0 is reserved and causes EIP-155 failures.
     */
    fun custom(id: String, chainId: Int, displayName: String): Network {
        require(chainId > 0) {
            "chainId must be a positive integer for EVM networks. Got $chainId for '$id'. " +
            "For Solana, use the built-in Networks.SOLANA_* constants."
        }
        return Network(id, chainId, displayName, isEvm = true)
    }
}
```

### 7.3 — `AgentKitConfig` with actionable validation messages

```kotlin
data class AgentKitConfig(
    val apiKeyId: String?     = System.getenv("CDP_API_KEY_ID"),
    val apiKeySecret: String? = System.getenv("CDP_API_KEY_SECRET"),
    val walletSecret: String? = System.getenv("CDP_WALLET_SECRET"),
    val networkId: String?    = System.getenv("NETWORK_ID") ?: "base-sepolia",
    val walletProvider: WalletProvider? = null,
    val actionProviders: List<ActionProvider> = emptyList(),
) {
    fun validate(): AgentKitConfig = apply {
        if (walletProvider == null) {
            requireNotNull(apiKeyId) {
                "CDP_API_KEY_ID is not set. Create an API key at " +
                "https://portal.cdp.coinbase.com, then: export CDP_API_KEY_ID=<your-key-id>"
            }
            requireNotNull(apiKeySecret) {
                "CDP_API_KEY_SECRET is not set. " +
                "Export CDP_API_KEY_SECRET=<your-private-key-pem-or-base64>"
            }
        }
    }
}
```

### 7.4 — `AgentKit` class

```kotlin
class AgentKit private constructor(
    val walletProvider: WalletProvider,
    private val actionProviders: List<ActionProvider>,
) {
    private val log = LoggerFactory.getLogger(AgentKit::class.java)

    fun getActions(): List<AgentKitAction> =
        actionProviders
            .filter { it.supportsNetwork(walletProvider.network) }
            .flatMap { it.getActions() }

    suspend fun executeTool(name: String, args: JsonObject): String {
        val action = getActions().firstOrNull { it.name == name }
            ?: return """{"error":"unknown_action","action":"$name"}"""
        return try {
            action.execute(args)
        } catch (e: CdpApiException) {
            log.error(
                "CDP API error in action '{}': {} (correlationId={})",
                name, e.errorMessage, e.correlationId,
            )
            """{"error":"cdp_api_error","errorType":"${e.errorType}","message":"${e.errorMessage}","correlationId":"${e.correlationId}"}"""
        } catch (e: AgentKitException) {
            log.error("AgentKit error in action '{}': {}", name, e.message)
            throw AgentKitActionExecutionException(name, e)
        }
    }

    companion object {
        suspend fun from(config: AgentKitConfig): AgentKit {
            config.validate()
            val walletProvider = config.walletProvider ?: CdpWalletProvider.create(
                CdpWalletProviderConfig(
                    apiKeyId     = config.apiKeyId!!,
                    apiKeySecret = config.apiKeySecret!!,
                    walletSecret = config.walletSecret ?: "",
                    networkId    = config.networkId ?: "base-sepolia",
                )
            )
            val actionProviders = config.actionProviders.ifEmpty {
                listOf(walletActionProvider(walletProvider))
            }
            return AgentKit(walletProvider, actionProviders)
        }
    }
}
```

---

## 8. Phase 4 — CdpWalletProvider (Weeks 4–5)

### 8.1 — `walletSecret` threading

CDP Wallets v2 requires a `walletSecret` in addition to the API key for wallet-authenticated
operations. Keys live inside AWS Nitro Enclaves — the unencrypted private key is never exposed to
the SDK, the caller, or Coinbase.

The `walletSecret` is not sent directly as a raw header value. Instead, it is used to generate a
Wallet Authentication JWT that is sent in the `X-Wallet-Auth` header. This behavior is documented
in the CDP authentication reference and must be implemented via a named `walletSecret` parameter on
`CdpHttpClient.post`, similar to `idempotencyKey`.

The `X-Wallet-Auth` header must be:
- **Present** on wallet-authenticated write operations such as `create-account`,
  `import-account`, `send-transaction`, `sign-message`, and `deploy-contract`
- **Absent** on read-only operations that do not require wallet authentication, such as
  `get-balance` and `faucet`

WireMock tests in §11.4 verify both conditions.

### 8.2 — Implementation

```kotlin
data class CdpWalletProviderConfig(
    val apiKeyId: String,
    val apiKeySecret: String,
    /**
     * Wallet secret required by CDP v2 for wallet-authenticated operations.
     * It is used to generate the Wallet Authentication JWT sent in the
     * `X-Wallet-Auth` header on requests such as account creation and
     * transaction signing.
     */
    val walletSecret: String,
    val networkId: String = "base-sepolia",
    val mnemonicPhrase: String? = null,
    val accountName: String? = null,
)

/**
 * WalletProvider backed by Coinbase Developer Platform (CDP) Server Wallets v2.
 *
 * ## Security model
 * Private keys are generated and used for signing inside AWS Nitro Enclaves (TEEs).
 * The unencrypted key is NEVER exposed — not to this SDK, not to the caller, not to Coinbase.
 * All signing is performed server-side via CDP API calls authenticated with the API key JWT
 * and the wallet secret.
 *
 * ## Wallet secret
 * [CdpWalletProviderConfig.walletSecret] is required for wallet-authenticated operations.
 * It is used to generate the Wallet Authentication JWT sent in the `X-Wallet-Auth` header
 * on requests such as account creation, import, transaction signing, and message signing.
 * It is not used on read-only calls such as `getBalance` and `getDefaultAddress`.
 *
 * ## Mainnet guard
 * [requestFaucet] throws [IllegalStateException] if called on a mainnet network.
 */
class CdpWalletProvider private constructor(
    private val config: CdpWalletProviderConfig,
    private val client: CdpHttpClient,
    private var account: EvmAccount,
    override val network: Network,
) : WalletProvider {

    companion object {
        suspend fun create(config: CdpWalletProviderConfig): CdpWalletProvider {
            val key     = CdpApiKey.Ed25519Key(config.apiKeyId, config.apiKeySecret)
            val client  = CdpHttpClient(key)
            val network = Networks.fromId(config.networkId)
            val account = if (config.mnemonicPhrase != null) {
                client.post<EvmAccount, ImportAccountRequest>(
                    path           = "${CdpApiConfig.EVM_V1}/accounts/import",
                    body           = ImportAccountRequest(config.mnemonicPhrase, config.networkId),
                    idempotencyKey = idempotencyKey("import:${config.mnemonicPhrase.take(8)}:${config.networkId}"),
                )
            } else {
                client.post<EvmAccount, CreateEvmAccountRequest>(
                    path           = "${CdpApiConfig.EVM_V1}/accounts",
                    body           = CreateEvmAccountRequest(config.accountName),
                    idempotencyKey = idempotencyKey("create:${config.accountName ?: "default"}:${config.networkId}"),
                )
            }
            return CdpWalletProvider(config, client, account, network)
        }
    }

    override suspend fun getDefaultAddress(): String = account.address

    override suspend fun getBalance(assetId: String): BigDecimal {
        val response = client.get<BalancesResponse>(
            "${CdpApiConfig.EVM_V1}/accounts/${account.address}/balances?network=${network.id}"
        )
        val token = response.balances.firstOrNull { it.assetId == assetId }
            ?: return BigDecimal.ZERO
        return token.amount.toBigDecimal().movePointLeft(token.decimals)
    }

    override suspend fun signMessage(message: String): String =
        client.post<SignMessageResponse, SignMessageRequest>(
            path         = "${CdpApiConfig.EVM_V1}/accounts/${account.address}/sign-message",
            body         = SignMessageRequest(message),
            walletSecret = config.walletSecret,
        ).signature

    override suspend fun sendTransaction(
        to: String,
        value: BigDecimal,
        data: String?,
        idempotencyKey: String,
    ): String {
        val req = SendTransactionRequest(
            network         = network.id,
            to              = to,
            value           = "0x${value.movePointRight(18).toBigInteger().toString(16)}",
            data            = data,
            fromAddress     = account.address,
            idempotencySeed = idempotencyKey,
        )
        return client.post<TransactionResponse, SendTransactionRequest>(
            path           = "${CdpApiConfig.EVM_V1}/accounts/${account.address}/send-transaction",
            body           = req,
            idempotencyKey = idempotencyKey,
            walletSecret   = config.walletSecret,
        ).transactionHash
    }

    override suspend fun deployContract(abi: String, bytecode: String, args: List<Any>): String =
        client.post<DeployContractResponse, DeployContractRequest>(
            path           = "${CdpApiConfig.EVM_V1}/accounts/${account.address}/deploy-contract",
            body           = DeployContractRequest(
                network         = network.id,
                abi             = Json.parseToJsonElement(abi).jsonArray,
                bytecode        = bytecode,
                constructorArgs = if (args.isEmpty()) null
                                  else buildJsonArray { args.forEach { add(it.toString()) } },
            ),
            idempotencyKey = UUID.randomUUID().toString(),
            walletSecret   = config.walletSecret,
        ).transactionHash

    /**
     * Requests testnet funds from the CDP faucet.
     * @throws IllegalStateException if called on a mainnet network.
     */
    suspend fun requestFaucet(token: String = "eth"): String {
        check(!network.id.contains("mainnet")) {
            "requestFaucet() cannot be called on mainnet network '${network.id}'. " +
            "Use a testnet such as base-sepolia, or bridge funds from a CEX."
        }
        return client.post<FaucetResponse, FaucetRequest>(
            path           = "${CdpApiConfig.FAUCET_V1}/request",
            body           = FaucetRequest(account.address, network.id, token),
            idempotencyKey = idempotencyKey("faucet:${account.address}:${network.id}:$token"),
        ).transactionHash
    }
}
```

---

## 9. Phase 5 — Built-in Action Providers (Weeks 5–6)

### 9.1 — Action priority order

**Sprint A — v0.1.0 (required):** `get_wallet_address`, `get_balance`, `transfer`,
`deploy_contract`, `sign_message`, `request_faucet_funds`

**Sprint B — v0.2.0:** `swap_tokens` (Uniswap), `get_token_price` (Pyth), `wrap_eth`, `stake_eth`

**Sprint C — v0.3.0:** Social actions (Farcaster, XMTP), ENS resolution, Uniswap LP management

### 9.2 — Action definition pattern

Every action must have a complete JSON Schema `inputSchema` with a `description` on every property.
This is serialised and passed to the LLM as the tool definition — quality here directly impacts
agent reasoning quality.

```kotlin
fun walletActionProvider(walletProvider: WalletProvider): ActionProvider = object : ActionProvider {
    override val name = "wallet"
    override fun supportsNetwork(network: Network) = true

    override fun getActions() = listOf(
        AgentKitAction(
            name = "get_wallet_address",
            description = "Returns the default wallet address of this agent.",
            inputSchema = buildJsonObject {
                put("type", "object")
                putJsonObject("properties") { }
            },
            requiredFields = emptyList(),
            execute = { walletProvider.getDefaultAddress() },
        ),
        AgentKitAction(
            name = "get_balance",
            description = "Returns the balance of a specific asset in the agent wallet.",
            inputSchema = buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("assetId") {
                        put("type", "string")
                        put("description", "Asset identifier: 'eth', 'usdc', or an ERC-20 contract address")
                    }
                }
            },
            requiredFields = listOf("assetId"),
            execute = { args ->
                val assetId = args["assetId"]!!.jsonPrimitive.content
                "Balance of $assetId: ${walletProvider.getBalance(assetId)}"
            },
        ),
        AgentKitAction(
            name = "transfer",
            description = "Transfer a crypto asset from the agent wallet to a destination address.",
            inputSchema = buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("to") {
                        put("type", "string")
                        put("description", "Destination address (0x-prefixed for EVM, base58 for Solana)")
                    }
                    putJsonObject("amount") {
                        put("type", "string")
                        put("description", "Decimal amount as a string, e.g. '0.01'")
                    }
                    putJsonObject("assetId") {
                        put("type", "string")
                        put("description", "Asset to transfer: 'eth', 'usdc', or an ERC-20 contract address")
                    }
                }
            },
            requiredFields = listOf("to", "amount", "assetId"),
            execute = { args ->
                val txHash = walletProvider.sendTransaction(
                    to    = args["to"]!!.jsonPrimitive.content,
                    value = args["amount"]!!.jsonPrimitive.content.toBigDecimal(),
                )
                "Transfer sent. Transaction hash: $txHash"
            },
        ),
        AgentKitAction(
            name = "deploy_contract",
            description = "Deploy a smart contract from the agent wallet.",
            inputSchema = buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("abi")      {
                        put("type", "string")
                        put("description", "Contract ABI as a JSON string")
                    }
                    putJsonObject("bytecode") {
                        put("type", "string")
                        put("description", "Compiled bytecode as a 0x-prefixed hex string")
                    }
                    putJsonObject("args")     {
                        put("type", "string")
                        put("description", "Constructor arguments as a JSON array string, e.g. '[\"Alice\",18]'")
                    }
                }
            },
            requiredFields = listOf("abi", "bytecode"),
            execute = { args ->
                val ctorArgs = args["args"]?.jsonPrimitive?.content
                    ?.let { Json.parseToJsonElement(it).jsonArray.map { e -> e.toString() } }
                    ?: emptyList()
                val txHash = walletProvider.deployContract(
                    args["abi"]!!.jsonPrimitive.content,
                    args["bytecode"]!!.jsonPrimitive.content,
                    ctorArgs,
                )
                "Contract deployment transaction: $txHash"
            },
        ),
        AgentKitAction(
            name = "sign_message",
            description = "Sign an arbitrary message with the agent wallet's private key (EIP-191 personal_sign).",
            inputSchema = buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("message") {
                        put("type", "string")
                        put("description", "The plaintext message to sign")
                    }
                }
            },
            requiredFields = listOf("message"),
            execute = { args ->
                "Signature: ${walletProvider.signMessage(args["message"]!!.jsonPrimitive.content)}"
            },
        ),
        AgentKitAction(
            name = "request_faucet_funds",
            description = "Request testnet ETH or USDC from the CDP faucet. Only available on testnets.",
            inputSchema = buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("token") {
                        put("type", "string")
                        put("description", "Token to request: 'eth' (default) or 'usdc'")
                    }
                }
            },
            requiredFields = emptyList(),
            execute = { args ->
                val token = args["token"]?.jsonPrimitive?.content ?: "eth"
                if (walletProvider is CdpWalletProvider) {
                    "Faucet funds requested. Transaction hash: ${walletProvider.requestFaucet(token)}"
                } else {
                    "Faucet is only supported with CdpWalletProvider on testnet networks."
                }
            },
        ),
    )
}
```

---

## 10. Phase 6 — Framework Extensions (Weeks 7–8)

### 10.1 — LangChain4j (`agentkit-langchain4j`)

```kotlin
fun getLangChain4jTools(agentKit: AgentKit): List<ToolSpecification> =
    agentKit.getActions().map { action ->
        ToolSpecification.builder()
            .name(action.name)
            .description(action.description)
            .parameters(jsonSchemaToLangChain4j(action.inputSchema))
            .build()
    }

class AgentKitToolExecutor(private val agentKit: AgentKit) {
    suspend fun execute(request: ToolExecutionRequest): String =
        agentKit.executeTool(
            request.name(),
            Json.parseToJsonElement(request.arguments()).jsonObject,
        )
}

private fun jsonSchemaToLangChain4j(schema: JsonObject): ToolParameters {
    val props = schema["properties"]?.jsonObject ?: return ToolParameters.builder().build()
    return ToolParameters.builder().apply {
        props.forEach { (name, def) ->
            addParameter(
                ToolParameter.stringParameter(
                    name,
                    def.jsonObject["description"]?.jsonPrimitive?.content ?: "",
                )
            )
        }
    }.build()
}
```

### 10.2 — Spring AI (`agentkit-spring-ai`)

The `runBlocking` bridge is isolated in this adapter. Core and wallet modules remain fully
suspending.

```kotlin
fun getSpringAiTools(agentKit: AgentKit): List<FunctionCallback> =
    agentKit.getActions().map { action ->
        FunctionCallback.builder()
            .function(action.name) { argsJson: String ->
                // runBlocking bridge — Spring AI FunctionCallback is synchronous.
                // The coroutine boundary is contained here, not in AgentKit core.
                runBlocking {
                    agentKit.executeTool(
                        action.name,
                        Json.parseToJsonElement(argsJson).jsonObject,
                    )
                }
            }
            .description(action.description)
            .inputType(JsonNode::class.java)
            .build()
    }
```

### 10.3 — MCP Server (`agentkit-mcp`)

Implements the Model Context Protocol specification strictly. Unknown tool names return an error
`TextContent` rather than throwing, so the MCP client receives a well-formed response it can relay
to the LLM.

```kotlin
class AgentKitMcpServer(
    private val agentKit: AgentKit,
    private val transport: Transport,
) {
    private val log = LoggerFactory.getLogger(AgentKitMcpServer::class.java)

    fun build(): Server = Server(
        serverInfo = Implementation(name = "agentkit-kotlin", version = BuildConfig.VERSION),
        options    = ServerOptions(
            capabilities = ServerCapabilities(
                tools = ServerCapabilities.Tools(listChanged = true),
            )
        ),
    ).apply {
        addHandler(ListToolsRequestSchema) {
            log.debug("MCP list_tools — {} actions", agentKit.getActions().size)
            ListToolsResult(
                tools = agentKit.getActions().map { action ->
                    Tool(
                        name        = action.name,
                        description = action.description,
                        inputSchema = Tool.Input(
                            properties = action.inputSchema,
                            required   = action.requiredFields,
                        ),
                    )
                },
            )
        }
        addHandler(CallToolRequestSchema) { req ->
            log.info("MCP call_tool: {}", req.params.name)
            val result = agentKit.executeTool(
                req.params.name,
                req.params.arguments ?: buildJsonObject {},
            )
            CallToolResult(content = listOf(TextContent(result)))
        }
    }

    suspend fun start() = build().connect(transport)
}

// Entry point for stdio mode (Claude Desktop, Cursor, etc.)
fun main() = runBlocking {
    val agentKit = AgentKit.from(AgentKitConfig())
    AgentKitMcpServer(agentKit, StdioServerTransport()).start()
}
```

---

## 11. Phase 7 — Testing Strategy (Weeks 7–9)

### 11.1 — Coverage target

80% line coverage enforced by JaCoCo at the subproject level on every module. Codecov reports
uploaded on every push. The build fails if any module falls below the threshold — the violation
rule is never suppressed.

### 11.2 — Test layout

```
src/test/kotlin/
├── unit/
│   ├── CdpJwtSignerTest.kt           # Ed25519 + ECDSA, both PEM formats, claims structure
│   ├── EcdsaPemFormatTest.kt         # PKCS#8 branch, SEC1 branch, unknown header throws
│   ├── ExceptionHierarchyTest.kt     # CdpErrorBody → exception type and field values
│   ├── ActionProviderTest.kt         # Schema completeness, execute contract, network filtering
│   ├── AgentKitConfigTest.kt         # Validation messages, env var defaults
│   ├── NetworksTest.kt               # fromId known, fromId unknown throws, custom() guards
│   └── SerializationContractTest.kt  # @Transient fields absent from JSON (all models)
├── integration/
│   ├── CdpEvmApiWireMockTest.kt      # Every endpoint: 200, 400, 401, 429, 500, 503
│   ├── RetryBehaviourTest.kt         # 5xx retry, 429 back-off, 401 no-retry, exhaustion
│   ├── IdempotencyTest.kt            # Duplicate key returns same response; randomUUID unique
│   └── WalletSecretTest.kt           # X-Wallet-Auth present on wallet-authenticated ops, absent on reads
├── framework/
│   ├── LangChain4jToolsTest.kt       # Schema → ToolSpecification round-trip
│   ├── SpringAiToolsTest.kt
│   └── McpToolsTest.kt               # list_tools, call_tool, unknown tool name → error TextContent
└── performance/
    └── JwtGenerationBenchmark.kt     # JMH: Ed25519 p99 < 5ms target
```

### 11.3 — JWT and PEM format tests

```kotlin
class CdpJwtSignerTest {
    @Test fun `Ed25519 JWT contains correct iss, aud, and uris claims`() {
        val key    = CdpApiKey.Ed25519Key("test-key-id", TEST_ED25519_BASE64)
        val jwt    = CdpJwtSigner.buildJwt(key, "POST", "api.coinbase.com", "/evm/v1/accounts")
        val claims = SignedJWT.parse(jwt).jwtClaimsSet
        assertEquals("test-key-id", claims.subject)
        assertEquals("cdp", claims.issuer)
        assertEquals(listOf("cdp_service"), claims.audience)
        assertEquals(
            listOf("POST api.coinbase.com/evm/v1/accounts"),
            claims.getStringListClaim("uris"),
        )
    }

    @Test fun `JWT TTL is 120 seconds`() {
        val key    = CdpApiKey.Ed25519Key("id", TEST_ED25519_BASE64)
        val jwt    = CdpJwtSigner.buildJwt(key, "GET", "api.coinbase.com", "/evm/v1/accounts")
        val claims = SignedJWT.parse(jwt).jwtClaimsSet
        val ttlMs  = claims.expirationTime.time - claims.notBeforeTime.time
        assertTrue(ttlMs <= 120_000L, "JWT TTL should be ≤ 120s but was ${ttlMs}ms")
    }
}

class EcdsaPemFormatTest {
    @Test fun `PKCS8 PEM header parsed without BouncyCastle PEMParser`() {
        val pk = CdpJwtSigner.loadEcPrivateKey(TEST_PKCS8_PEM)
        assertEquals("EC", pk.algorithm)
    }

    @Test fun `SEC1 PEM header parsed via BouncyCastle PEMParser`() {
        val pk = CdpJwtSigner.loadEcPrivateKey(TEST_SEC1_PEM)
        assertEquals("EC", pk.algorithm)
    }

    @Test fun `unknown PEM header throws IllegalArgumentException with actionable message`() {
        val ex = assertThrows<IllegalArgumentException> {
            CdpJwtSigner.loadEcPrivateKey(
                "-----BEGIN RSA PRIVATE KEY-----\nABCD\n-----END RSA PRIVATE KEY-----"
            )
        }
        assertTrue("Unrecognised PEM format" in ex.message!!)
        assertTrue("BEGIN PRIVATE KEY" in ex.message!!)   // message tells user the expected formats
    }
}
```

### 11.4 — WireMock error coverage and `walletSecret` contract

```kotlin
@WireMockTest(httpPort = 8089)
class RetryBehaviourTest {

    @Test fun `401 throws CdpAuthException without retrying`() {
        stubFor(post(urlMatching("/evm/v1/accounts")).willReturn(
            aResponse().withStatus(401).withHeader("Content-Type", "application/json")
                .withBody("""{"errorType":"unauthorized","errorMessage":"Invalid JWT","correlationId":"abc123","errorLink":"https://docs.cdp.coinbase.com/..."}""")
        ))
        val ex = assertThrows<CdpAuthException> { runBlocking { api.createAccount() } }
        assertEquals("abc123", ex.correlationId)
        verify(exactly(1), postRequestedFor(urlMatching("/evm/v1/accounts")))  // no retry
    }

    @Test fun `429 retries after Retry-After header`() {
        stubFor(post(urlMatching("/evm/v1/accounts"))
            .inScenario("rate-limit").whenScenarioStateIs(STARTED)
            .willReturn(aResponse().withStatus(429).withHeader("Retry-After", "1")
                .withBody("""{"errorType":"rate_limit_exceeded","errorMessage":"Too many requests","correlationId":"xyz"}"""))
            .willSetStateTo("ok"))
        stubFor(post(urlMatching("/evm/v1/accounts"))
            .inScenario("rate-limit").whenScenarioStateIs("ok")
            .willReturn(okJson("""{"address":"0xABC","name":"test","network":"base-sepolia"}""")))

        val account = runBlocking { api.createAccount() }
        assertEquals("0xABC", account.address)
        verify(exactly(2), postRequestedFor(urlMatching("/evm/v1/accounts")))
    }

    @Test fun `500 retries with back-off then succeeds`() {
        stubFor(post(urlMatching("/evm/v1/accounts"))
            .inScenario("5xx").whenScenarioStateIs(STARTED)
            .willReturn(aResponse().withStatus(500)
                .withBody("""{"errorType":"internal_server_error","errorMessage":"Server error","correlationId":"err1"}"""))
            .willSetStateTo("ok"))
        stubFor(post(urlMatching("/evm/v1/accounts"))
            .inScenario("5xx").whenScenarioStateIs("ok")
            .willReturn(okJson("""{"address":"0xDEF","name":"test2","network":"base-sepolia"}""")))

        assertEquals("0xDEF", runBlocking { api.createAccount() }.address)
    }

    @Test fun `X-Wallet-Auth header present on send-transaction`() {
        stubFor(post(urlMatching("/evm/v1/accounts/.*/send-transaction"))
            .willReturn(okJson("""{"transactionHash":"0xTX","status":"pending","network":"base-sepolia"}""")))

        runBlocking { provider.sendTransaction("0xDEST", BigDecimal("0.01")) }

        verify(postRequestedFor(urlMatching("/evm/v1/accounts/.*/send-transaction"))
            .withHeader("X-Wallet-Auth", matching(".+")))   // non-empty wallet auth JWT
    }

    @Test fun `X-Wallet-Auth header present on create-account`() {
        stubFor(post(urlMatching("/evm/v1/accounts"))
            .willReturn(okJson("""{"address":"0xNEW","name":"test","network":"base-sepolia"}""")))

        runBlocking { api.createAccount() }

        verify(postRequestedFor(urlMatching("/evm/v1/accounts"))
            .withHeader("X-Wallet-Auth", matching(".+")))
    }

    @Test fun `X-Wallet-Auth header absent on get-balance`() {
        stubFor(get(urlMatching("/evm/v1/accounts/.*/balances"))
            .willReturn(okJson("""{"balances":[]}""")))

        runBlocking { api.getBalances("0xABC") }

        verify(getRequestedFor(urlMatching("/evm/v1/accounts/.*/balances"))
            .withoutHeader("X-Wallet-Auth"))
    }
}
```

### 11.5 — Network validation tests

```kotlin
class NetworksTest {
    @Test fun `fromId returns correct network for all known IDs`() {
        assertEquals(Networks.BASE_MAINNET,     Networks.fromId("base-mainnet"))
        assertEquals(Networks.BASE_SEPOLIA,     Networks.fromId("base-sepolia"))
        assertEquals(Networks.ETHEREUM,         Networks.fromId("ethereum"))
        assertEquals(Networks.ETHEREUM_SEPOLIA, Networks.fromId("ethereum-sepolia"))
        assertEquals(Networks.SOLANA_MAINNET,   Networks.fromId("solana-mainnet"))
        assertEquals(Networks.SOLANA_DEVNET,    Networks.fromId("solana-devnet"))
    }

    @Test fun `fromId throws for unknown network with actionable message`() {
        val ex = assertThrows<IllegalArgumentException> { Networks.fromId("polygon-mainnet") }
        assertTrue("polygon-mainnet" in ex.message!!)
        assertTrue("Networks.custom" in ex.message!!)   // message directs user to solution
    }

    @Test fun `custom() throws for chainId of 0`() {
        val ex = assertThrows<IllegalArgumentException> {
            Networks.custom("my-chain", 0, "My Chain")
        }
        assertTrue("positive integer" in ex.message!!)
    }

    @Test fun `custom() throws for negative chainId`() {
        assertThrows<IllegalArgumentException> { Networks.custom("my-chain", -5, "My Chain") }
    }

    @Test fun `custom() succeeds for valid positive chainId`() {
        val net = Networks.custom("polygon-mainnet", 137, "Polygon Mainnet")
        assertEquals(137, net.chainId)
        assertTrue(net.isEvm)
    }

    @Test fun `Solana networks carry chainId sentinel -1 and isEvm false`() {
        assertEquals(-1, Networks.SOLANA_MAINNET.chainId)
        assertFalse(Networks.SOLANA_MAINNET.isEvm)
        assertEquals(-1, Networks.SOLANA_DEVNET.chainId)
        assertFalse(Networks.SOLANA_DEVNET.isEvm)
    }
}
```

### 11.6 — JMH performance benchmark

```kotlin
@BenchmarkMode(Mode.Throughput)
@OutputTimeUnit(TimeUnit.MILLISECONDS)
@Warmup(iterations = 3, time = 1)
@Measurement(iterations = 5, time = 2)
@State(Scope.Thread)
open class JwtGenerationBenchmark {
    private val key = CdpApiKey.Ed25519Key("test-id", TEST_ED25519_BASE64)

    @Benchmark
    fun generateEd25519Jwt(): String =
        CdpJwtSigner.buildJwt(key, "POST", "api.coinbase.com", "/evm/v1/accounts")
}
// Target: throughput > 200 JWT/ms → p99 < 5ms
```

---

## 12. Phase 8 — Examples (Week 9)

Three examples, each with a `README.md` (prerequisites, `.env.example`, run steps, "what this
demonstrates"). All config read exclusively from environment variables.

### Example 1 — LangChain4j chatbot (`examples/chatbot-langchain4j/`)

Interactive REPL. Demonstrates all Sprint A wallet actions through natural language.

```kotlin
fun main() = runBlocking {
    val agentKit = AgentKit.from(AgentKitConfig())
    val tools    = getLangChain4jTools(agentKit)
    val executor = AgentKitToolExecutor(agentKit)

    val model = OpenAiChatModel.builder()
        .apiKey(System.getenv("OPENAI_API_KEY"))
        .modelName("gpt-4o")
        .build()

    val agent = AiServices.builder(OnchainAgent::class.java)
        .chatLanguageModel(model)
        .tools(tools, executor)
        .build()

    val scanner = Scanner(System.`in`)
    println("Agent ready on ${System.getenv("NETWORK_ID") ?: "base-sepolia"}. Ctrl+C to exit.")
    while (true) {
        print("> ")
        println(agent.chat(scanner.nextLine() ?: break))
    }
}

interface OnchainAgent { fun chat(userMessage: String): String }
```

### Example 2 — Autonomous DeFi executor (`examples/defi-executor/`)

No human in the loop. Polls Pyth for ETH/USD and executes a swap below a threshold.

```kotlin
const val BUY_THRESHOLD = 2000.0   // USD

fun main() = runBlocking {
    val agentKit = AgentKit.from(AgentKitConfig(
        actionProviders = listOf(
            walletActionProvider(CdpWalletProvider.create(cdpConfig())),
            defiActionProvider(),
        )
    ))
    println("Monitoring ETH/USD every 60s on base-sepolia...")
    while (true) {
        val priceJson = agentKit.executeTool("get_token_price", buildJsonObject { put("symbol", "ETH/USD") })
        val price     = Json.parseToJsonElement(priceJson).jsonObject["price"]?.jsonPrimitive?.double
        if (price != null && price < BUY_THRESHOLD) {
            println("ETH at $$price — below threshold, executing buy")
            println(agentKit.executeTool("swap_tokens", buildJsonObject {
                put("fromAsset", "usdc"); put("toAsset", "eth"); put("amount", "10.00")
            }))
        }
        delay(60_000)
    }
}
```

### Example 3 — Mass payout (`examples/mass-payout/`)

Reads a CSV of `rowId,address,amount` rows and sends USDC. Uses `idempotencyKey(seed)` derived
from `rowId` so the script is safe to re-run after a partial failure without double-paying.

```kotlin
fun main() = runBlocking {
    val agentKit = AgentKit.from(AgentKitConfig())
    File("payouts.csv").readLines().drop(1).forEach { line ->
        val (rowId, address, amount) = line.split(",")
        println("[$rowId] Sending $amount USDC to ${address.trim()}")
        try {
            // Stable key from rowId — safe to re-run after crash without double-paying
            val txHash = (agentKit.walletProvider as CdpWalletProvider).sendTransaction(
                to             = address.trim(),
                value          = amount.trim().toBigDecimal(),
                idempotencyKey = idempotencyKey("payout:${rowId.trim()}"),
            )
            println("[$rowId] Done: $txHash")
        } catch (e: CdpApiException) {
            System.err.println("[$rowId] Failed (${e.errorType}): ${e.errorMessage} — correlationId=${e.correlationId}")
        }
    }
}
```

---

## 13. Phase 9 — Publishing & CI/CD (Week 10)

### 13.1 — Maven group ID and `gradle.properties`

This is a community passion project, not an official Coinbase release. Do **not** use
`com.coinbase` or `io.coinbase` — those are Coinbase's registered namespaces.

Use `io.github.{your-github-username}`, which Maven Central auto-trusts for accounts that own
the corresponding GitHub repository. All coordinates are defined once in `gradle.properties` at
the repo root; module build files reference properties rather than hardcoding strings.

```properties
# gradle.properties — single source of truth for Maven coordinates
GROUP=io.github.wolf
VERSION_NAME=0.1.0
POM_SCM_URL=https://github.com/wolf/agentkit-kotlin
POM_SCM_CONNECTION=scm:git:git://github.com/wolf/agentkit-kotlin.git
POM_SCM_DEV_CONNECTION=scm:git:ssh://git@github.com/wolf/agentkit-kotlin.git
POM_DEVELOPER_NAME=Your Name
POM_DEVELOPER_EMAIL=you@example.com
```

Each module's `build.gradle.kts`:

```kotlin
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.mavenPublish)
    alias(libs.plugins.dokka)
}

mavenPublishing {
    coordinates(
        project.property("GROUP").toString(),
        project.name,
        project.property("VERSION_NAME").toString(),
    )
    pom {
        name.set("AgentKit Kotlin — ${project.name}")
        description.set("Kotlin SDK for Coinbase AgentKit")
        url.set(project.property("POM_SCM_URL").toString())
        licenses {
            license {
                name.set("Apache-2.0")
                url.set("https://www.apache.org/licenses/LICENSE-2.0")
            }
        }
        developers {
            developer {
                name.set(project.property("POM_DEVELOPER_NAME").toString())
                email.set(project.property("POM_DEVELOPER_EMAIL").toString())
            }
        }
        scm {
            url.set(project.property("POM_SCM_URL").toString())
            connection.set(project.property("POM_SCM_CONNECTION").toString())
            developerConnection.set(project.property("POM_SCM_DEV_CONNECTION").toString())
        }
    }
}
```

**Module coordinates**:

| Module | Maven coordinate |
|---|---|
| `agentkit-core` | `io.github.wolf:agentkit-core:0.1.0` |
| `agentkit-cdp-client` | `io.github.wolf:agentkit-cdp-client:0.1.0` |
| `agentkit-wallet-cdp` | `io.github.wolf:agentkit-wallet-cdp:0.1.0` |
| `agentkit-actions-wallet` | `io.github.wolf:agentkit-actions-wallet:0.1.0` |
| `agentkit-actions-defi` | `io.github.wolf:agentkit-actions-defi:0.1.0` |
| `agentkit-langchain4j` | `io.github.wolf:agentkit-langchain4j:0.1.0` |
| `agentkit-spring-ai` | `io.github.wolf:agentkit-spring-ai:0.1.0` |
| `agentkit-mcp` | `io.github.wolf:agentkit-mcp:0.1.0` |

### 13.2 — Release process (step-by-step)

1. Ensure all changes are merged to `main` and CI is fully green (tests, coverage ≥ 80%, KtLint, Detekt).
2. Update `CHANGELOG.md` — add a dated section in Keep-a-Changelog format.
3. Bump `VERSION_NAME` in `gradle.properties`.
4. Create an annotated tag: `git tag -a v0.1.0 -m "Release 0.1.0"`.
5. Push the tag: `git push origin v0.1.0` — triggers the publish GitHub Actions job.
6. GitHub Actions signs all modules and uploads to Maven Central staging via OSSRH.
7. Promote the staging repository in Sonatype Nexus (or use `vanniktech` auto-release mode).
8. Create a GitHub Release from the tag, pasting the relevant `CHANGELOG.md` section as release notes.

### 13.3 — GitHub Actions CI/CD workflow

```yaml
name: CI

on:
  push:
    branches: [main]
    tags: ["v*"]
  pull_request:
    branches: [main]

jobs:
  build:
    strategy:
      matrix:
        jvm: [17, 21]
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
      - uses: actions/setup-java@v4
        with:
          java-version: ${{ matrix.jvm }}
          distribution: temurin
      - uses: gradle/actions/setup-gradle@v3

      - name: Lint (KtLint)
        run: ./gradlew ktlintCheck

      - name: Static analysis (Detekt)
        run: ./gradlew detekt

      - name: Test + coverage enforcement
        run: ./gradlew test jacocoTestCoverageVerification

      - name: Upload coverage to Codecov
        uses: codecov/codecov-action@v4
        with:
          files: "**/build/reports/jacoco/test/jacocoTestReport.xml"

      - name: Build API docs (Dokka)
        run: ./gradlew dokkaHtmlMultiModule

      - name: Deploy docs to GitHub Pages
        if: github.ref == 'refs/heads/main' && matrix.jvm == '17'
        uses: peaceiris/actions-gh-pages@v4
        with:
          github_token: ${{ secrets.GITHUB_TOKEN }}
          publish_dir: ./build/dokka/htmlMultiModule

  publish:
    needs: build
    if: startsWith(github.ref, 'refs/tags/v')
    runs-on: ubuntu-latest
    environment: maven-central
    steps:
      - uses: actions/checkout@v4
      - uses: actions/setup-java@v4
        with:
          java-version: "17"
          distribution: temurin
      - uses: gradle/actions/setup-gradle@v3
      - name: Publish to Maven Central
        run: ./gradlew publishToMavenCentral --no-configuration-cache
        env:
          ORG_GRADLE_PROJECT_mavenCentralUsername: ${{ secrets.OSSRH_USERNAME }}
          ORG_GRADLE_PROJECT_mavenCentralPassword: ${{ secrets.OSSRH_PASSWORD }}
          ORG_GRADLE_PROJECT_signingInMemoryKey: ${{ secrets.SIGNING_KEY }}
          ORG_GRADLE_PROJECT_signingInMemoryKeyPassword: ${{ secrets.SIGNING_KEY_PASSWORD }}
```

### 13.4 — Documentation site

Use **Dokka** for API reference and **Docusaurus 3** for narrative guides. Both deploy to GitHub
Pages from the CI workflow above.

```
docs-site/
├── docusaurus.config.js
├── docs/
│   ├── getting-started.md
│   ├── authentication.md           # Ed25519 vs ECDSA, PKCS#8 vs SEC1 PEM formats
│   ├── wallet-providers.md         # CdpWalletProvider security model + walletSecret
│   ├── action-providers.md
│   ├── framework-extensions/
│   │   ├── langchain4j.md
│   │   ├── spring-ai.md
│   │   └── mcp.md
│   └── examples/
│       ├── chatbot.md
│       ├── defi-executor.md
│       └── mass-payout.md          # Documents idempotency key pattern for batch ops
└── static/api/                     # Dokka HTML output symlinked here
```

---

## 14. Full Project Roadmap

| Phase | Weeks | Deliverable | Quality gate |
|---|---|---|---|
| 0 | Day 1 | LICENSE, CONTRIBUTING, CODE_OF_CONDUCT, CHANGELOG, issue templates, PR template, `gradle.properties` | — |
| 1 | 1–2 | Gradle multi-module, version catalog, root build (KtLint + Detekt + JaCoCo per subproject) | `./gradlew build` green on JVM 17 + 21 |
| 2 | 2–3 | CDP v2 HTTP client: Ed25519/ECDSA JWT (PKCS#8 + SEC1 PEM), exception hierarchy, retry, `UUID.randomUUID()` idempotency default, `walletSecret` parameter, SLF4J logging | WireMock tests ≥ 80%; `@Transient` serialisation test passes |
| 3 | 3–4 | Core interfaces, `Networks` (strict `fromId`, `custom()` chainId guard, Solana `-1` sentinel), `AgentKit` class, typed config with actionable validation messages | Unit tests; `fromId("unknown")` throws with solution hint |
| 4 | 4–5 | `CdpWalletProvider` (v2 `walletSecret` threaded as Wallet JWT in `X-Wallet-Auth`, TEE model in KDoc, mainnet faucet guard, idempotency on all writes) | WireMock: `X-Wallet-Auth` present on wallet-authenticated ops, absent on reads |
| 5 | 5–6 | Sprint A: 6 wallet actions with complete JSON Schema `inputSchema` | Schema round-trip; `supportsNetwork` filters by EVM/Solana |
| 6 | 7 | Sprint B: 4 DeFi actions | DeFi action tests |
| 7 | 7–8 | LangChain4j, Spring AI, MCP extensions | Framework adapter tests; unknown MCP tool → error TextContent |
| 8 | 8–9 | Full test pass: WireMock stubs for every CDP `errorType`, retry/back-off/no-retry, JMH benchmark, Networks edge cases | ≥ 80% coverage all modules; JMH p99 < 5ms |
| 9 | 9 | 3 examples (chatbot, DeFi executor, mass payout) each with README + `.env.example` | Manual smoke test on `base-sepolia` |
| 10 | 10 | Dokka + Docusaurus docs, `gradle.properties` verified, Maven Central v0.1.0 publish | CI green JVM 17 + 21; artifacts on Central within 30 min of promotion |

---

## 15. Key References

Study these sources throughout development to stay in sync with upstream design and API changes:

- **TypeScript AgentKit source:** `github.com/coinbase/agentkit/tree/main/typescript/agentkit/src` — `action-providers/` contains 50+ actions to port; `wallet-providers/cdp/` is the reference implementation
- **Python AgentKit source:** `github.com/coinbase/agentkit/tree/main/python/coinbase-agentkit/coinbase_agentkit/` — often simpler to read for understanding design patterns
- **CDP API v2 reference:** `docs.cdp.coinbase.com/api-reference/v2/introduction` — authoritative for endpoint shapes, JWT format, error codes, idempotency, and rate limits
- **CDP JWT authentication:** `docs.cdp.coinbase.com/get-started/authentication/jwt-authentication` — Ed25519 and ECDSA key formats (PKCS#8 vs SEC1), claim structure, expiry rules
- **CDP error codes:** `docs.cdp.coinbase.com/api-reference/v2/errors` — complete list of `errorType` values with resolution guidance; every value needs a WireMock stub
- **CDP Server Wallets v2:** `docs.cdp.coinbase.com/server-wallets/v2/introduction/welcome` — TEE architecture; confirm `walletSecret` exact mechanism (header name, JWT claim, etc.) before Phase 4 signing implementation
- **AgentKit MCP extension:** `docs.cdp.coinbase.com/agent-kit/core-concepts/model-context-protocol` — canonical MCP integration reference
- **MCP Kotlin SDK:** `github.com/modelcontextprotocol/kotlin-sdk` — transport implementations and protocol types
- **CDP changelog:** `docs.cdp.coinbase.com/get-started/changelog` — monitor for API changes that require SDK updates
