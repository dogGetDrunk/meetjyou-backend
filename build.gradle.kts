import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinJvmCompile

val mysqlVersion: String by project

plugins {
    kotlin("jvm")
    kotlin("plugin.spring")
    kotlin("plugin.jpa")
    kotlin("plugin.allopen")
    kotlin("plugin.noarg")
    id("org.springframework.boot")
    id("io.spring.dependency-management")
    id("io.gatling.gradle") version "3.15.1.1"
    id("io.gitlab.arturbosch.detekt") version "1.23.8"
    kotlin("kapt")
}

group = "com.example"
version = "0.0.1-SNAPSHOT"

// Spring Boot's BOM pins Testcontainers 1.20.4, whose docker-java asks Docker Engine 29+ for an API
// version it no longer serves (400 on /info → "Could not find a valid Docker environment").
// 1.21.4 is the 1.x release that negotiates the API version; 2.x renames the artifacts.
extra["testcontainers.version"] = "1.21.4"

// The Gatling simulations under src/gatling are self-contained (java.net.http + Gatling DSL
// only) and don't reuse any main/test classes. Keeping the default includeMainOutput=true would
// pull io.spring.dependency-management's project-wide Netty version pin into the gatling
// configurations too, which conflicts with the Netty version Gatling itself needs
// (NoClassDefFoundError: io/netty/channel/IoOps) — see
// https://community.gatling.io/t/gatling-and-netty-version-conflicts/4246
gatling {
    includeMainOutput = false
    includeTestOutput = false
}

// includeMainOutput=false alone isn't enough: io.spring.dependency-management applies its BOM
// project-wide by default, so it still force-downgrades most io.netty artifacts in the gatling
// configurations to Spring Boot's managed version while leaving Netty-4.2-only artifacts (e.g.
// netty-transport-classes-io_uring, which Gatling itself pulls in) at the originally requested
// 4.2.x version. That mismatch is what throws NoClassDefFoundError: io/netty/channel/IoOps.
// Re-pin the gatling configuration's Netty artifacts back to the version Gatling actually
// requested; version filter excludes the unrelated 2.x-versioned netty-tcnative-* artifacts.
// resolutionStrategy must be applied directly to the resolvable configurations
// (gatlingCompileClasspath/gatlingRuntimeClasspath), not the declarative "gatling" one —
// extendsFrom does not propagate resolutionStrategy rules.
configurations.matching { it.name.startsWith("gatling") }.configureEach {
    resolutionStrategy.eachDependency {
        if (requested.group == "io.netty" && requested.version?.startsWith("4.") == true) {
            useVersion("4.2.14.Final")
        }
    }
}

// detekt 1.23.x embeds the Kotlin 2.0 compiler; io.spring.dependency-management would otherwise
// upgrade it to the project's Kotlin version and detekt refuses to run on a mismatched compiler.
configurations.matching { it.name == "detekt" }.configureEach {
    resolutionStrategy.eachDependency {
        if (requested.group == "org.jetbrains.kotlin") {
            useVersion(io.gitlab.arturbosch.detekt.getSupportedKotlinVersion())
        }
    }
}

detekt {
    buildUponDefaultConfig = true
    config.setFrom(files("config/detekt/detekt.yml"))
    baseline = file("config/detekt/baseline.xml")
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(21))
    }
}

allOpen {
    annotation("jakarta.persistence.Entity")
    annotation("jakarta.persistence.Embeddable")
    annotation("jakarta.persistence.MappedSuperclass")
    annotation("org.springframework.stereotype.Service")
    annotation("org.springframework.transaction.annotation.Transactional")
}

noArg {
    annotation("jakarta.persistence.Entity")
}

repositories {
    mavenCentral()
}

dependencies {
    kapt("org.springframework.boot:spring-boot-configuration-processor")

    implementation("org.springframework.boot:spring-boot-starter-data-jdbc")
    implementation("org.springframework.boot:spring-boot-starter-data-jpa")
    implementation("org.springframework.boot:spring-boot-starter-jdbc")
    implementation("org.springframework.boot:spring-boot-starter-validation")
    implementation("org.springframework.boot:spring-boot-starter-web")
    implementation("org.springframework.boot:spring-boot-starter-security")
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    runtimeOnly("io.micrometer:micrometer-registry-prometheus")
    implementation("org.springframework.security:spring-security-oauth2-jose")
    implementation("org.hibernate.common:hibernate-commons-annotations:7.0.3.Final")

    // Cache library - Caffeine
    implementation("com.github.ben-manes.caffeine:caffeine:3.2.3")

    // Rate limiting
    implementation("com.bucket4j:bucket4j-core:8.10.1")

    // CSV parsing - SBIZ store file (every field quoted)
    implementation("org.apache.commons:commons-csv:1.12.0")

    implementation("org.jetbrains.kotlin:kotlin-reflect")
    implementation("org.jetbrains.kotlin:kotlin-stdlib-jdk8")

    implementation("com.oracle.oci.sdk:oci-java-sdk-workrequests:3.38.0")
    implementation("com.oracle.oci.sdk:oci-java-sdk:3.38.0")
    implementation("com.oracle.oci.sdk:oci-java-sdk-common:3.38.0")
    implementation("com.oracle.oci.sdk:oci-java-sdk-objectstorage:3.38.0")
    implementation("com.oracle.oci.sdk:oci-java-sdk-common-httpclient:3.38.0")
    implementation("com.oracle.oci.sdk:oci-java-sdk-common-httpclient-choices:3.38.0")
    implementation("com.oracle.oci.sdk:oci-java-sdk-common-httpclient-jersey3:3.38.0")

    implementation("net.coobird:thumbnailator:0.4.20")
    implementation("org.springdoc:springdoc-openapi-starter-webmvc-ui:2.7.0")

    // firebase admin sdk
    implementation("com.google.firebase:firebase-admin:9.5.0")

    // google api
    implementation("com.google.api-client:google-api-client:2.8.1")
    implementation("com.google.http-client:google-http-client-jackson2:2.0.2")
    implementation("com.google.code.gson:gson:2.13.2")

    implementation("io.jsonwebtoken:jjwt-api:0.12.6")
    runtimeOnly("io.jsonwebtoken:jjwt-impl:0.12.6")
    runtimeOnly("io.jsonwebtoken:jjwt-jackson:0.12.6")

//    runtimeOnly("com.mysql:mysql-connector-j")
    implementation("com.mysql:mysql-connector-j")

    // Flyway
    implementation("org.flywaydb:flyway-core")
    implementation("org.flywaydb:flyway-mysql")

    implementation("org.springframework.boot:spring-boot-starter-websocket")
    implementation("com.fasterxml.jackson.module:jackson-module-kotlin")

    // Kotest
    testImplementation(platform("io.kotest:kotest-bom:6.0.3"))
    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("io.kotest:kotest-runner-junit5:6.0.3")
    testImplementation("io.kotest:kotest-assertions-core:6.0.3")
    testImplementation("io.kotest:kotest-extensions-spring:6.0.3")

    // MockK
    testImplementation("io.mockk:mockk:1.14.5")

    // Konsist - project convention tests
    testImplementation("com.lemonappdev:konsist:0.17.3")
    // Testcontainers - checks that need a real MySQL (see dockerTest task)
    testImplementation("org.testcontainers:mysql")

    testRuntimeOnly("com.h2database:h2")
    testImplementation(kotlin("test"))
}

tasks.withType<Test> {
    useJUnitPlatform()
    // Spring caches one context per distinct test configuration; at Gradle's 512m default the
    // suite ran out of heap once two more contexts were added (2026-11-26, #298/#299).
    maxHeapSize = "1g"
    // Deploy tests read these files at run time; without declaring them, editing only the
    // workflow or the script leaves the test task up to date (or restored from cache) and stale.
    inputs.files(".github/workflows/deploy.yml", ".github/scripts/write-dotenv.sh")
        .withPropertyName("deployFiles")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    // A skipped test verifies nothing but still looks green (e.g. a Kotest name starting with "!").
    addTestListener(object : TestListener {
        override fun beforeSuite(suite: TestDescriptor) = Unit
        override fun beforeTest(testDescriptor: TestDescriptor) = Unit
        override fun afterTest(testDescriptor: TestDescriptor, result: TestResult) = Unit
        override fun afterSuite(suite: TestDescriptor, result: TestResult) {
            if (suite.parent == null && result.skippedTestCount > 0) {
                throw GradleException("${result.skippedTestCount} test(s) were skipped; skipped tests are not allowed")
            }
        }
    })
}

// Tests under src/dockerTest need a Docker daemon (Testcontainers). They live in their own
// source set so the regular `test` task never sees them — a Gradle name filter doesn't work
// here because the Kotest engine fails on filtered-out specs.
val dockerTestSourceSet = sourceSets.create("dockerTest") {
    compileClasspath += sourceSets.main.get().output
    runtimeClasspath += sourceSets.main.get().output
}

// Standalone load-test data tool: seeds synthetic rows into MySQL and removes every row owned by
// synthetic accounts (docs/ops/loadtest-data.md). Plain JDBC on purpose, without Spring or the app's
// classes: it runs against the production database from an operator's machine, never inside the app.
val loadtestDataSourceSet = sourceSets.create("loadtestData")

dependencies {
    "loadtestDataImplementation"("com.mysql:mysql-connector-j")
}

tasks.register<JavaExec>("loadtestData") {
    group = "load test"
    description = "Seeds or cleans up synthetic load-test data; connection from LOADTEST_DB_* environment variables"
    classpath = loadtestDataSourceSet.runtimeClasspath
    mainClass.set("com.dogGetDrunk.meetjyou.loadtestdata.LoadtestDataCliKt")
}

// build compiles the tool even though nothing in main depends on it.
tasks.named("assemble") { dependsOn(loadtestDataSourceSet.classesTaskName) }

detekt {
    source.from("src/loadtestData/kotlin")
}

dockerTestSourceSet.compileClasspath += loadtestDataSourceSet.output
dockerTestSourceSet.runtimeClasspath += loadtestDataSourceSet.output

configurations["dockerTestImplementation"].extendsFrom(configurations.testImplementation.get())
configurations["dockerTestRuntimeOnly"].extendsFrom(configurations.testRuntimeOnly.get())

tasks.register<Test>("dockerTest") {
    group = LifecycleBasePlugin.VERIFICATION_GROUP
    description = "Runs tests that require a Docker daemon (Testcontainers)"
    testClassesDirs = dockerTestSourceSet.output.classesDirs
    classpath = dockerTestSourceSet.runtimeClasspath
}

// Pure-logic tests for the load-test tooling under src/gatling (stage judgment, account and fixture
// files, fake-data guard). `check` runs them so `./gradlew build` also compiles the Gatling sources;
// before this, a Gatling compile error surfaced only when someone ran a simulation.
val gatlingSourceSet = sourceSets["gatling"]
val gatlingTestSourceSet = sourceSets.create("gatlingTest") {
    compileClasspath += gatlingSourceSet.output + gatlingSourceSet.compileClasspath
    runtimeClasspath += gatlingSourceSet.output + gatlingSourceSet.runtimeClasspath
}

dependencies {
    "gatlingTestImplementation"("org.junit.jupiter:junit-jupiter")
    "gatlingTestRuntimeOnly"("org.junit.platform:junit-platform-launcher")
}

// The kapt plugin adds stub generation to every source set; this one is plain Java with no
// annotation processors, and the stub step only spins up a Kotlin compiler for nothing.
tasks.matching { it.name.startsWith("kapt") && it.name.endsWith("GatlingTestKotlin") }.configureEach {
    enabled = false
}

val gatlingTest = tasks.register<Test>("gatlingTest") {
    group = LifecycleBasePlugin.VERIFICATION_GROUP
    description = "Runs the unit tests of the load-test tooling under src/gatling"
    testClassesDirs = gatlingTestSourceSet.output.classesDirs
    classpath = gatlingTestSourceSet.runtimeClasspath
    // @TempDir folders go under build/ instead of the system temp folder, which some sandboxed
    // shells do not let the test JVM write to.
    systemProperty("java.io.tmpdir", temporaryDir.absolutePath)
}

tasks.named("check") {
    dependsOn(gatlingTest)
}

// Judges one finished stage: reads the stage's result JSON and the Gatling console log, writes the
// verdict back and re-renders the repetition summary. Called by scripts/loadtest/run-stages.sh.
tasks.register<JavaExec>("loadtestReport") {
    group = "loadtest"
    description = "Judges a load-test stage result (-Presult=<json> -PconsoleLog=<file>)"
    classpath = gatlingSourceSet.output + gatlingSourceSet.runtimeClasspath
    mainClass.set("com.dogGetDrunk.meetjyou.loadtest.realistic.judge.StageReport")
    args(
        providers.gradleProperty("result").getOrElse(""),
        providers.gradleProperty("consoleLog").getOrElse(""),
    )
}

// Prepares the fake parties, posts and chat memberships a stage acts on (and, in dev mode, registers
// the accounts). Settings are passed as -P properties and forwarded as system properties.
tasks.register<JavaExec>("loadtestFixture") {
    group = "loadtest"
    description = "Prepares load-test fixture data (-PTOKEN_MODE -PACCOUNT_FILE -PFIXTURE_FILE [-PACCOUNT_COUNT -PBASE_URL])"
    classpath = gatlingSourceSet.output + gatlingSourceSet.runtimeClasspath
    mainClass.set("com.dogGetDrunk.meetjyou.loadtest.realistic.FixturePreparer")
    listOf("BASE_URL", "TOKEN_MODE", "ACCOUNT_FILE", "FIXTURE_FILE", "ACCOUNT_COUNT").forEach { name ->
        providers.gradleProperty(name).orNull?.let { systemProperty(name, it) }
    }
}

tasks.withType<KotlinJvmCompile>().configureEach {
    compilerOptions {
        freeCompilerArgs.add("-Xjsr305=strict")
        jvmTarget.set(JvmTarget.JVM_21)
    }
}
