import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinJvmCompile
import org.gradle.process.CommandLineArgumentProvider
import java.io.FileOutputStream
import java.io.OutputStream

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
    id("info.solidsoft.pitest") version "1.19.0"
    id("org.jetbrains.kotlinx.kover") version "0.9.11" apply false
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
    source.from("src/loadtestData/kotlin", "src/measurement/kotlin")
}

dockerTestSourceSet.compileClasspath += loadtestDataSourceSet.output
dockerTestSourceSet.runtimeClasspath += loadtestDataSourceSet.output

configurations["dockerTestImplementation"].extendsFrom(configurations.testImplementation.get())

// Measurement-only support shared by the test and dockerTest source sets: it puts the in-memory state of
// cached Spring contexts back between test classes in a PIT or Kover run (MeasurementContextRegistry)
// and does nothing in a regular run. Its own source set lets both suites use one copy.
val measurementSourceSet = sourceSets.create("measurement") {
    compileClasspath += sourceSets.main.get().output
    runtimeClasspath += sourceSets.main.get().output
}
configurations["measurementImplementation"].extendsFrom(configurations.implementation.get())
listOf(sourceSets.test.get(), dockerTestSourceSet).forEach { sourceSet ->
    sourceSet.compileClasspath += measurementSourceSet.output
    sourceSet.runtimeClasspath += measurementSourceSet.output
}
configurations["dockerTestRuntimeOnly"].extendsFrom(configurations.testRuntimeOnly.get())

tasks.register<Test>("dockerTest") {
    group = LifecycleBasePlugin.VERIFICATION_GROUP
    description = "Runs tests that require a Docker daemon (Testcontainers)"
    testClassesDirs = dockerTestSourceSet.output.classesDirs
    classpath = dockerTestSourceSet.runtimeClasspath
    addTestOutputListener { _, event -> if ("KEYWORD_TIMING" in event.message) logger.lifecycle(event.message) }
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

// Mutation testing (PIT) measures whether the tests catch injected defects, which pass/fail alone
// cannot show. It is an analysis tool run by hand (docs/testing/test-quality-audit.md); nothing in
// build or check depends on it, because a full run takes hours.
//   ./gradlew pitest                              -> src/test against main
//   ./gradlew pitest -PpitestSourceSet=dockerTest -> src/dockerTest (needs Docker) against main + loadtestData
//   ./gradlew pitest -PpitestSourceSet=gatlingTest -> src/gatlingTest against the Gatling tooling
//   add -PpitestEngine=descartes to remove whole method bodies instead (pseudo-tested methods)
val pitestSourceSetName = providers.gradleProperty("pitestSourceSet").getOrElse("test")
val pitestEngine = providers.gradleProperty("pitestEngine").getOrElse("gregor")
// Narrows a run to one package (e.g. -PpitestTargets=com.dogGetDrunk.meetjyou.version.*) for a quick look.
val pitestTargets = providers.gradleProperty("pitestTargets").getOrElse("com.dogGetDrunk.meetjyou.*")
// Keeps one report per narrowed run apart (e.g. -PpitestReportSuffix=-party).
val pitestReportSuffix = providers.gradleProperty("pitestReportSuffix").getOrElse("")
// The control rehearsal runs VOID_METHOD_CALLS alone: it still makes every Kotlin null-check removal
// (the control mutants that cannot change behaviour) at about 40% of the full run's mutants.
// Descartes brings its own operators (method body removals), so it gets none unless asked.
val pitestMutators = providers.gradleProperty("pitestMutators").orNull
    ?: if (pitestEngine == "descartes") null else "DEFAULTS"

// Spring context start-up inside PIT's minion JVM exceeds PIT's default timeout (factor 1.25,
// 4 s), and PIT scores a timeout as a kill: on the version package 55 of 98 mutants "timed out"
// with the defaults and none with these values.
// dockerTest needs more: PIT starts a new Kotest spec instance for every test it runs against a mutant,
// and specs that build their MySQL database in the spec body or in the test (PlaceDb) run all Flyway
// migrations again each time. The coverage run pays that once per spec, outside any test's time, so a
// test PIT measured at a few milliseconds gets 30 s. With four workers migrating on one MySQL a
// migration took a median of 10.6 s and up to 28 s (2.7 s in the coverage run), and a test may migrate
// twice, so 30 s timed out mutants that change nothing (place: 220 of 382 timed out). 120 s is about
// twice the worst case seen.
// The test source set needs 120 s too, for a different reason: a mutant that stops what a test waits for
// (a submitted job, a WebSocket connection, an import reaching SUCCEEDED) makes the test wait out its own
// limits (5 to 10 s each, summed over the tests PIT runs against it) and then fail. At 30 s PIT cut those
// off first and scored them TIMED_OUT, not KILLED: chat had 27 of 317 at 30 s and none at 120 s, where all
// 27 became KILLED and nothing else changed. -PpitestTimeoutConst=<ms> overrides it.
val defaultPitestTimeoutConstMillis = 120_000
val pitestTimeoutConstMillis =
    providers.gradleProperty("pitestTimeoutConst").map { it.toInt() }.getOrElse(defaultPitestTimeoutConstMillis)
val pitestTimeoutFactor = "2.0"

// Measurement-only settings. They reach PIT's worker JVM and a test task run with -Pkover, never a
// regular test run, so the suite CI runs stays exactly as it is.
//   -PtestContextCacheMax=<n>  Spring test context cache cap (0 = Spring's default of 32, no override)
//   -PpitestHeap=<size>        worker heap (also the test heap under -Pkover)
//   -PpitestThreads=<n>        PIT worker count; each worker holds its own contexts, so heap x threads
//                              has to fit in memory next to Docker's MySQL for dockerTest
// No cap by default: the H2 suite needs about 31 distinct contexts, and a smaller LRU cache evicts on
// every full-matrix pass, so PIT spent about half of its time restarting contexts (auth package, cap 8).
// The 3g worker heap holds all of them; a rise in PIT MEMORY_ERROR results is the signal to cap again.
// Never evicting also means never recreating the shared H2 tables, which the per-class reset below covers.
val defaultTestContextCacheMax = "0"
val defaultMeasurementHeap = "3g"
val defaultPitestThreads = "4"
val testContextCacheMax = providers.gradleProperty("testContextCacheMax").getOrElse(defaultTestContextCacheMax).toInt()
val measurementHeap = providers.gradleProperty("pitestHeap").getOrElse(defaultMeasurementHeap)
val pitestThreadCount = providers.gradleProperty("pitestThreads").getOrElse(defaultPitestThreads).toInt()

// A spec that reads a server-wide counter cannot share the measurement server with other workers. The run
// script measures it in a pass of its own (one worker, -PpitestTests) and leaves it out of the shared pass
// (-PpitestExcludedTests); both take comma-separated class names or globs.
val defaultPitestTests = "com.dogGetDrunk.meetjyou.*"
val pitestTests = providers.gradleProperty("pitestTests").getOrElse(defaultPitestTests).split(",")
val pitestExcludedTests = providers.gradleProperty("pitestExcludedTests").orNull?.split(",").orEmpty()

val measurementProperty = "meetjyou.measurement"

// -PmeasurementReset=off turns the per-class state reset below off, for the diagnostic run that shows
// what the reset is for (the audit compares control-mutant kills with and without it).
val measurementResetOn = providers.gradleProperty("measurementReset").getOrElse("on") != "off"

// dockerTest measurement runs share one MySQL server that the run script starts, instead of one
// Testcontainers container per worker JVM: PIT restarts a worker after every timeout, and each restart
// started a new container and Ryuk (233 containers in one package, and Ryuk start-up timeouts).
val measurementMysql = listOf("url", "user", "password").associateWith { key ->
    providers.gradleProperty("measurementMysql${key.replaceFirstChar(Char::uppercase)}").orNull
}

fun measurementSystemProperties(sourceSetName: String): Map<String, String> {
    // Cache statistics (size, hits, misses) are how the audit counts the contexts a run creates.
    val properties = mutableMapOf("logging.level.org.springframework.test.context.cache" to "DEBUG")
    // RANDOM_PORT contexts bind Tomcat on the dual-stack wildcard, and the OS may hand out a port that
    // another local process already holds on 127.0.0.1. Requests to localhost then reach that process
    // (404), so a long measurement run records false failures and false kills. Binding loopback makes
    // the OS refuse such a port.
    properties["server.address"] = "127.0.0.1"
    // Marks a measurement run for the support code (failure lines, Spring context registry).
    properties[measurementProperty] = if (measurementResetOn) "reset" else "noreset"
    // Without eviction no context restarts, so nothing recreates the shared H2 tables between mutants and
    // rows left by one test make another fail on a later pass. MeasurementH2ResetListener (test support)
    // empties them whenever a new test class starts. The database name must match application-test.yml;
    // the URL carries no options because PIT splits its JVM arguments at commas.
    if (sourceSetName == "test" && measurementResetOn) {
        properties["meetjyou.measurement.h2ResetUrl"] = "jdbc:h2:mem:testdb"
    }
    if (sourceSetName == "dockerTest") {
        measurementMysql.forEach { (key, value) -> if (value != null) properties["meetjyou.measurement.mysql.$key"] = value }
    }
    if (testContextCacheMax > 0) {
        properties["spring.test.context.cache.maxSize"] = testContextCacheMax.toString()
        // H2 tests share one in-memory database, and create-drop drops its tables when an evicted
        // context closes, breaking every context still alive. create rebuilds them on start-up as
        // today and leaves them on close, which is what a run that never evicts already sees.
        // dockerTest runs Flyway on MySQL with ddl-auto=none, so it gets the cap alone.
        // -PtestContextCacheDdl=keep leaves create-drop in place, for the diagnostic run that lists
        // the tests a cap alone breaks.
        val keepDdl = providers.gradleProperty("testContextCacheDdl").orNull == "keep"
        if (sourceSetName == "test" && !keepDdl) {
            properties["spring.jpa.hibernate.ddl-auto"] = "create"
        }
    }
    return properties
}

pitest {
    pitestVersion.set("1.30.2")
    // A test that fails without any mutation is skipped instead of aborting the run; the audit's
    // run script then fails the run unless every skipped test is on its allowlist of known causes.
    skipFailingTests.set(true)
    mutationEngine.set(pitestEngine)
    // Per-package runs (analysis/run_pitest.sh) may hit a package with nothing to mutate.
    failWhenNoMutations.set(false)
    pitestMutators?.let { mutators.set(listOf(it)) }
    targetClasses.set(listOf(pitestTargets))
    targetTests.set(pitestTests)
    excludedTestClasses.set(pitestExcludedTests)
    junit5PluginVersion.set("1.2.3")
    // The plugin would add its own junit-platform-launcher (1.13.x via kotest's junit-bom) next to
    // Spring Boot's 1.11 engine, and the regular test task then dies with NoClassDefFoundError.
    // The launcher the test classpath already has is enough.
    addJUnitPlatformLauncher.set(false)
    testSourceSets.set(listOf(sourceSets[pitestSourceSetName]))
    mainSourceSets.set(
        when (pitestSourceSetName) {
            "gatlingTest" -> listOf(sourceSets["gatling"])
            "dockerTest" -> listOf(sourceSets.main.get(), loadtestDataSourceSet)
            else -> listOf(sourceSets.main.get())
        },
    )
    // avoidCallsTo is left at PIT's default (logging only). Listing kotlin.jvm.internal there skips every
    // line that calls Intrinsics, which in Kotlin includes each object == / != (Intrinsics.areEqual), so
    // real conditions went unmutated. The inserted null-check calls are filtered in the analysis instead.
    timeoutConstInMillis.set(pitestTimeoutConstMillis)
    timeoutFactor.set(pitestTimeoutFactor.toBigDecimal())
    threads.set(pitestThreadCount)
    jvmArgs.set(
        listOf("-Xmx$measurementHeap") +
            measurementSystemProperties(pitestSourceSetName).map { (key, value) -> "-D$key=$value" },
    )
    outputFormats.set(listOf("XML", "HTML"))
    timestampedReports.set(false)
    exportLineCoverage.set(true)
    // The full matrix (every covering test run against every mutant) is what shows redundant tests;
    // Descartes only needs to know whether a method is pseudo-tested, so it stops at the first kill.
    fullMutationMatrix.set(pitestEngine != "descartes")
    verbose.set(providers.gradleProperty("pitestVerbose").isPresent)
    reportDir.set(layout.buildDirectory.dir("reports/pitest/$pitestSourceSetName-$pitestEngine$pitestReportSuffix"))
}

// Repeat check before a dockerTest measurement: every spec twice in one JVM with the measurement settings
// (MeasurementRepeatRun in dockerTest support); it fails when the second run's failures differ.
tasks.register<JavaExec>("measurementRepeat") {
    group = "verification"
    description = "Runs every dockerTest spec twice in one JVM with measurement settings and compares the failures"
    classpath = dockerTestSourceSet.runtimeClasspath
    mainClass.set("com.dogGetDrunk.meetjyou.support.MeasurementRepeatRun")
    argumentProviders.add(CommandLineArgumentProvider { dockerTestSourceSet.output.classesDirs.files.map { it.absolutePath } })
    systemProperties(measurementSystemProperties("dockerTest"))
    maxHeapSize = measurementHeap
}

// -PpitestUnitSize=<n> caps the mutants one worker JVM gets at a time. PIT's default puts all mutants of a
// class in one unit, so a small sample can start a single worker and miss the contention of four. The
// Gradle plugin has no setting for it and replaces the task's args at execution, so it rides on an
// argument provider, which JavaExec appends after them.
providers.gradleProperty("pitestUnitSize").orNull?.let { unitSize ->
    tasks.named<JavaExec>("pitest") {
        argumentProviders.add(CommandLineArgumentProvider { listOf("--mutationUnitSize=$unitSize") })
    }
}

// -PpitestOutput=<path> sends PIT's own output (verbose: up to 1 GB a package) straight to that file or pipe
// instead of through Gradle's logging. Gradle forks a single-use daemon for these runs, and that daemon
// copied everything it logged into ~/.gradle/daemon/*/daemon-*.out.log, which is how the previous run filled
// the disk; the measurement script reads the pipe and keeps only the lines it needs.
providers.gradleProperty("pitestOutput").orNull?.let { outputPath ->
    tasks.named<JavaExec>("pitest") {
        var output: OutputStream? = null
        doFirst {
            val stream = FileOutputStream(outputPath)
            output = stream
            standardOutput = stream
            errorOutput = stream
        }
        doLast { output?.close() }
    }
}

// Kover adds koverVerify to check and instruments every test task once applied, so it is applied only
// on request: ./gradlew test koverXmlReport -Pkover -x dockerTest -x gatlingTest (one test task per run
// keeps each source set's coverage apart).
// -PmeasurementSettings=off leaves the measurement settings out, for the diagnostic run that sets the
// suite's coverage without them beside the coverage with them.
val measurementSettingsOn = providers.gradleProperty("measurementSettings").getOrElse("on") != "off"
if (providers.gradleProperty("kover").isPresent) {
    apply(plugin = "org.jetbrains.kotlinx.kover")
    tasks.withType<Test>().configureEach {
        if (measurementSettingsOn) systemProperties(measurementSystemProperties(name))
        maxHeapSize = measurementHeap
        // One known-flaky failure would otherwise fail the task and force a re-run; the run script
        // checks the failed tests in the result XML against the same allowlist PIT's skipped tests use.
        ignoreFailures = true
    }
}

dependencies {
    // src/gatlingTest has JUnit 5 tests only and no Kotest on its classpath; with the Kotest plugin there
    // PIT's coverage worker dies on NoClassDefFoundError io/kotest/core/spec/Spec before any test runs.
    if (pitestSourceSetName != "gatlingTest") "pitest"("io.kotest:kotest-extensions-pitest:6.0.3")
    "pitest"("eu.stamp-project:descartes:1.3.4")
}
