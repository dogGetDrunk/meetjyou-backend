## Technique tables

### Equivalence partitioning

| Input, state or setting | Partition | Valid? | Expected | Case | Test |
|---|---|---|---|---|---|
| Which of two default contexts closes | the one started first | valid | the other keeps its tables and row | AC1 | `ContextDatabaseAcceptanceTest` |
| Which of two default contexts closes | the one started last | valid | the other keeps its tables and row | AC1 | `ContextDatabaseAcceptanceTest` |
| Direction of a write between two live contexts | first to second, and second to first | valid | the row is not visible on the other side | AC2 | `ContextDatabaseAcceptanceTest` |
| Start of a default context | again, after an identical one closed | valid | new DB: tables, seeded regions, no old row | AC3 | `ContextDatabaseAcceptanceTest` |
| Test JVM | no `meetjyou.measurement` | valid | cap 8 | AC4 | `ContextCacheCapAcceptanceTest` |
| Test JVM | `meetjyou.measurement` set | valid | cap equals the passed `spring.test.context.cache.maxSize` | AC4 | `ContextCacheCapAcceptanceTest` (same test, other JVM) |
| Server on a random port | app server | valid | bound to `127.0.0.1` | AC7 | `LoopbackServerAcceptanceTest` |
| Server on a random port | management server | valid | bound to `127.0.0.1` | AC7 | `LoopbackServerAcceptanceTest` |
| Port held on `127.0.0.1` | requested by the app server | invalid | `PortInUseException` for that port | AC8 | `LoopbackServerAcceptanceTest` |
| Port held on `127.0.0.1` | requested by the management server | invalid | `PortInUseException` for that port | AC8 | `LoopbackServerAcceptanceTest` |
| Production config file | `application.yml` | valid | neither address property | AC9 | `ProductionServerAddressAcceptanceTest` |
| Production config file | `application-release.yml` | valid | neither address property | AC9 | `ProductionServerAddressAcceptanceTest` |
| Database URL | named H2 memory DB | valid | ownership is checked | AC13 | `NamedDatabaseAcceptanceTest` |
| Database URL | unnamed `jdbc:h2:mem:` | valid | not checked | AC13 | `NamedDatabaseAcceptanceTest` |
| Database URL | random name (default settings) | valid | not checked | AC13 | the two-context tests of AC1 and AC2 |
| Database URL | not an H2 memory URL | valid | not checked | AC13 | `NamedDatabaseAcceptanceTest` |

### Boundary value analysis

| Ordered value | Boundary | Just outside | Test |
|---|---|---|---|
| Context cache cap | exactly 8 | 7 and 9 both fail the equality check | AC4 |
| Live contexts on one named DB | 1 (starts) | 2 (second is rejected) | AC13 |
| Part of the URL that is compared | up to the first `;` | different options after `;` still count as the same name | AC13 |
| Requested port | 0 (random, starts) | a held port (fails) | AC7, AC8 |

The number of contexts beyond the cap is AC5, which a human checks.

### Decision table: named DB ownership (AC13)

| Same name | Holder state | Second start |
|---|---|---|
| yes | alive | fails, message holds `jdbc:h2:mem:<name>` |
| yes, other options after `;` | alive | fails, same message |
| yes | closed | starts |
| yes | failed during refresh | starts |
| yes | failed before refresh | starts |
| differs only in case | alive | starts |
| both unnamed | alive | starts |
| same URL, not H2 memory | alive | starts |

### Decision table: cache cap (AC4)

| `meetjyou.measurement` | Expected cap |
|---|---|
| absent | 8 |
| present | the value of `spring.test.context.cache.maxSize`; a missing value fails |

### State transitions: a DB name (AC13)

| From | Event | To | Test |
|---|---|---|---|
| free | a context starts | owned | every AC13 test |
| owned | another context starts | owned by the first, whose data stays | "두 번째 컨텍스트는 … 기동 실패" |
| owned | a rejected context, then another try | still owned by the first (must not become free) | "거절된 기동 뒤에도 …" |
| owned | the owner closes | free, also after a rejection | "첫 번째가 닫힌 뒤에는 …" |
| owned | the owner fails to start | free | "기동에 실패한 컨텍스트는 …" |

### Notes

- No case states a rule over many generated inputs, so no property-based tool is needed.
- AC3 and AC9 can pass before the implementation: they guard behavior that must stay. AC1, AC2, AC4, AC7 and the rejection tests of AC13 should be red. AC8 should be red on macOS; on Linux it may already pass, as the intent says.
- Before the implementation, the AC1 to AC3 tests close contexts that share `testdb`, so in that red run unrelated H2 tests in the same JVM can fail too.
- The hand-started app scans main classes only. Spring Boot's own test filter is active only under `@SpringBootTest`, so without this every `@TestConfiguration` on the test classpath would join the context.

## Tests

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/stability/support/TestApps.kt`
Cases: AC1, AC2, AC3, AC7, AC8, AC13

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.stability.support

import com.dogGetDrunk.meetjyou.MeetjyouApplication
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import org.mockito.Mockito
import org.springframework.boot.WebApplicationType
import org.springframework.boot.builder.SpringApplicationBuilder
import org.springframework.boot.context.TypeExcludeFilter
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.ApplicationContextInitializer
import org.springframework.context.ApplicationListener
import org.springframework.context.ConfigurableApplicationContext
import org.springframework.context.annotation.Bean
import org.springframework.core.type.classreading.MetadataReader
import org.springframework.core.type.classreading.MetadataReaderFactory
import java.nio.file.Path

/**
 * Starts applications by hand, outside Spring's test context cache, so a test decides when each one
 * starts and closes. The caller closes what it starts.
 */
object TestApps {
    const val LOOPBACK = "127.0.0.1"
    const val SERVER_PORT = "server.port"
    const val MANAGEMENT_PORT = "management.server.port"
    const val DATABASE_URL = "spring.datasource.url"

    private const val TEST_PROFILE = "test"
    private const val RANDOM_PORT = "0"

    // Overriding lets OutsideServices replace the beans that need real credentials.
    private val defaults = mapOf(
        SERVER_PORT to RANDOM_PORT,
        MANAGEMENT_PORT to RANDOM_PORT,
        "spring.main.allow-bean-definition-overriding" to "true",
    )

    /** The whole application on the `test` profile; [settings] win over every configuration file. */
    fun app(
        vararg settings: Pair<String, String>,
        listeners: List<ApplicationListener<*>> = emptyList(),
    ): ConfigurableApplicationContext {
        val arguments = (defaults + settings).map { (name, value) -> "--$name=$value" }
        return SpringApplicationBuilder(MeetjyouApplication::class.java, OutsideServices::class.java)
            .profiles(TEST_PROFILE)
            .registerShutdownHook(false)
            .initializers(ScanMainClassesOnly)
            .listeners(*listeners.toTypedArray())
            .run(*arguments.toTypedArray())
    }

    /**
     * An application with no beans of its own on the same profile. The initializers registered in
     * spring.factories apply to it as to any other, and it starts in a fraction of the time.
     */
    fun bare(
        databaseUrl: String,
        source: Class<*> = BareApp::class.java,
        initializers: List<ApplicationContextInitializer<*>> = emptyList(),
    ): ConfigurableApplicationContext =
        SpringApplicationBuilder(source)
            .web(WebApplicationType.NONE)
            .profiles(TEST_PROFILE)
            .registerShutdownHook(false)
            .initializers(*initializers.toTypedArray())
            .run("--$DATABASE_URL=$databaseUrl")
}

fun Throwable.causes(): List<Throwable> = generateSequence(this) { it.cause }.toList()

class BareApp

/** Fails while its beans are created, that is during the context refresh. */
class BrokenApp {
    init {
        error(REASON)
    }

    companion object {
        const val REASON = "acceptance: broken bean"
    }
}

/** Fails before the context refresh begins. */
object BrokenInitializer : ApplicationContextInitializer<ConfigurableApplicationContext> {
    const val REASON = "acceptance: broken initializer"

    override fun initialize(applicationContext: ConfigurableApplicationContext) {
        error(REASON)
    }
}

/** Same bean names as the production ones, so these replace them. */
@TestConfiguration(proxyBeanMethods = false)
class OutsideServices {
    @Bean
    fun firebaseApp(): FirebaseApp = Mockito.mock(FirebaseApp::class.java)

    @Bean
    fun ociAuthProvider(): AuthenticationDetailsProvider = Mockito.mock(AuthenticationDetailsProvider::class.java)

    @Bean
    fun objectStorageClient(): ObjectStorageClient = Mockito.mock(ObjectStorageClient::class.java)

    @Bean
    fun workRequestClient(): WorkRequestClient = Mockito.mock(WorkRequestClient::class.java)
}

/**
 * Component scanning also sees the test classes. `@SpringBootTest` registers a filter for them, a
 * hand-started application does not, and the `@TestConfiguration` classes of other tests would join in.
 */
private object ScanMainClassesOnly : ApplicationContextInitializer<ConfigurableApplicationContext> {
    override fun initialize(applicationContext: ConfigurableApplicationContext) {
        applicationContext.beanFactory.registerSingleton("scanMainClassesOnlyFilter", MainClassesFilter())
    }
}

private class MainClassesFilter : TypeExcludeFilter() {
    private val mainClasses =
        Path.of(MeetjyouApplication::class.java.protectionDomain.codeSource.location.toURI())

    override fun match(metadataReader: MetadataReader, metadataReaderFactory: MetadataReaderFactory): Boolean =
        !metadataReader.resource.file.toPath().startsWith(mainClasses)

    // The base class throws from both unless they are overridden.
    override fun equals(other: Any?): Boolean = other is MainClassesFilter

    override fun hashCode(): Int = MainClassesFilter::class.java.hashCode()
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/stability/support/StoredRows.kt`
Cases: AC1, AC2, AC3, AC13

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.stability.support

import com.dogGetDrunk.meetjyou.place.RegionRepository
import com.dogGetDrunk.meetjyou.preference.Preference
import com.dogGetDrunk.meetjyou.preference.PreferenceRepository
import com.dogGetDrunk.meetjyou.preference.PreferenceType
import org.springframework.context.ApplicationContext
import java.util.UUID

/** Reads and writes the database one context uses, through that context's own repositories. */
class StoredRows(context: ApplicationContext) {
    private val preferences = context.getBean(PreferenceRepository::class.java)
    private val regions = context.getBean(RegionRepository::class.java)

    /** Saves one row under a name nothing else uses and returns the name. */
    fun save(): String {
        val name = "row-${UUID.randomUUID()}"
        preferences.save(Preference(PreferenceType.ETC, name))
        return name
    }

    fun has(name: String): Boolean =
        preferences.findAllByTypeAndNameIn(PreferenceType.ETC, listOf(name)).isNotEmpty()

    fun regionCount(): Long = regions.count()

    fun regionNames(vararg codes: String): List<String> = regions.findAllById(codes.toList()).map { it.name }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/stability/support/BoundServers.kt`
Cases: AC7

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.stability.support

import org.apache.coyote.AbstractProtocol
import org.springframework.boot.web.context.WebServerInitializedEvent
import org.springframework.boot.web.embedded.tomcat.TomcatWebServer
import org.springframework.context.ApplicationListener
import java.net.InetAddress

/** Collects the web servers an application opens; the management server reports to the same listener. */
class BoundServers : ApplicationListener<WebServerInitializedEvent> {
    private val servers = mutableMapOf<String, TomcatWebServer>()

    override fun onApplicationEvent(event: WebServerInitializedEvent) {
        val name = event.applicationContext.serverNamespace ?: APP
        servers[name] = event.webServer as TomcatWebServer
    }

    fun port(name: String): Int = servers.getValue(name).port

    /** The address the server's socket is bound to; null means every address of the machine. */
    fun address(name: String): InetAddress? {
        val protocol = servers.getValue(name).tomcat.connector.protocolHandler as AbstractProtocol<*>
        return protocol.address
    }

    companion object {
        const val APP = "app"
        const val MANAGEMENT = "management"
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/stability/ContextDatabaseAcceptanceTest.kt`
Cases: AC1, AC2, AC3

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.stability

import com.dogGetDrunk.meetjyou.acceptance.stability.support.StoredRows
import com.dogGetDrunk.meetjyou.acceptance.stability.support.TestApps
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.longs.shouldBeGreaterThan
import io.kotest.matchers.shouldBe

/**
 * Contexts on the default test settings do not share a database, so closing one, which drops its
 * tables, reaches no other context (AC1, AC2, AC3).
 */
class ContextDatabaseAcceptanceTest : BehaviorSpec({

    given("AC1 기본 설정의 컨텍스트 2개") {
        listOf("먼저 뜬", "나중에 뜬").forEachIndexed { closedIndex, label ->
            then("AC1 $label 컨텍스트를 닫아도 남은 쪽의 테이블과 행이 그대로다") {
                TestApps.app().use { first ->
                    TestApps.app().use { second ->
                        val contexts = listOf(first, second)
                        val closed = contexts[closedIndex]
                        val survivor = StoredRows((contexts - closed).single())
                        val row = survivor.save()
                        val regions = survivor.regionCount()

                        closed.close()

                        survivor.has(row) shouldBe true
                        survivor.regionCount() shouldBe regions
                        survivor.has(survivor.save()) shouldBe true
                    }
                }
            }
        }
    }

    given("AC2 기본 설정의 컨텍스트 2개 중 하나에 저장한 행") {
        then("AC2 어느 쪽에서 저장해도 다른 컨텍스트에는 없다") {
            TestApps.app().use { first ->
                TestApps.app().use { second ->
                    val firstRows = StoredRows(first)
                    val secondRows = StoredRows(second)
                    val fromFirst = firstRows.save()
                    val fromSecond = secondRows.save()

                    firstRows.has(fromFirst) shouldBe true
                    secondRows.has(fromSecond) shouldBe true
                    secondRows.has(fromFirst) shouldBe false
                    firstRows.has(fromSecond) shouldBe false
                }
            }
        }
    }

    given("AC3 닫힌 컨텍스트와 같은 설정") {
        then("AC3 다시 띄우면 새 DB에 테이블과 초기 지역 데이터가 채워진다") {
            val (oldRow, seededRegions) = TestApps.app().use { context ->
                val rows = StoredRows(context)
                rows.save() to rows.regionCount()
            }

            TestApps.app().use { context ->
                val rows = StoredRows(context)

                seededRegions shouldBeGreaterThan 0L
                rows.regionCount() shouldBe seededRegions
                rows.regionNames("00", "11") shouldContainExactlyInAnyOrder listOf("미지정", "서울특별시")
                rows.has(oldRow) shouldBe false
                rows.has(rows.save()) shouldBe true
            }
        }
    }
})
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/stability/ContextCacheCapAcceptanceTest.kt`
Cases: AC4

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.stability

import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import org.springframework.test.context.cache.ContextCacheUtils

private const val MEASUREMENT_PROPERTY = "meetjyou.measurement"
private const val CAP_PROPERTY = "spring.test.context.cache.maxSize"
private const val REGULAR_CAP = "8"

/**
 * The number of contexts the test JVM keeps (AC4). A measurement run (PIT, Kover) sets its own cap and
 * runs this test too, so there it only checks that the cap the build passed is the one in force.
 */
class ContextCacheCapAcceptanceTest : BehaviorSpec({

    given("AC4 이 테스트 JVM의 컨텍스트 캐시 상한") {
        then("AC4 측정 설정이 없으면 8이고, 측정 실행이면 빌드가 넘긴 값이다") {
            val measuring = System.getProperty(MEASUREMENT_PROPERTY) != null
            val expected = if (measuring) System.getProperty(CAP_PROPERTY) else REGULAR_CAP

            ContextCacheUtils.retrieveMaxCacheSize().toString() shouldBe expected
        }
    }
})
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/stability/LoopbackServerAcceptanceTest.kt`
Cases: AC7, AC8

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.stability

import com.dogGetDrunk.meetjyou.acceptance.stability.support.BoundServers
import com.dogGetDrunk.meetjyou.acceptance.stability.support.TestApps
import com.dogGetDrunk.meetjyou.acceptance.stability.support.causes
import io.kotest.assertions.throwables.shouldThrowAny
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.ints.shouldBeLessThan
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import org.springframework.boot.web.server.PortInUseException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse

private const val SERVER_ERROR = 500

/**
 * Test servers listen on 127.0.0.1 only (AC7), so the system refuses a port another local program holds
 * there and the start fails, instead of requests silently reaching that program (AC8).
 */
class LoopbackServerAcceptanceTest : BehaviorSpec({

    given("AC7 무작위 포트로 뜬 테스트 서버") {
        listOf(
            Triple("앱 서버", BoundServers.APP, "/api/v1/notices"),
            Triple("관리 서버", BoundServers.MANAGEMENT, "/actuator/health"),
        ).forEach { (label, server, path) ->
            then("AC7 ${label}는 127.0.0.1 에만 열리고 그 주소로 응답한다") {
                val servers = BoundServers()
                TestApps.app(listeners = listOf(servers)).use {
                    servers.address(server).shouldNotBeNull().hostAddress shouldBe TestApps.LOOPBACK
                    statusOf(servers.port(server), path) shouldBeLessThan SERVER_ERROR
                }
            }
        }
    }

    given("AC8 다른 프로그램이 127.0.0.1 에서 쥔 포트") {
        listOf("앱 서버" to TestApps.SERVER_PORT, "관리 서버" to TestApps.MANAGEMENT_PORT).forEach { (label, setting) ->
            then("AC8 ${label}를 그 포트로 띄우면 포트 사용 중 오류로 기동에 실패한다") {
                ServerSocket(0, 1, InetAddress.getByName(TestApps.LOOPBACK)).use { holder ->
                    val failure = shouldThrowAny {
                        TestApps.app(setting to holder.localPort.toString()).close()
                    }

                    failure.causes().filterIsInstance<PortInUseException>().map { it.port } shouldContain
                        holder.localPort
                }
            }
        }
    }
})

private fun statusOf(port: Int, path: String): Int {
    val request = HttpRequest.newBuilder(URI.create("http://${TestApps.LOOPBACK}:$port$path")).build()
    return HttpClient.newHttpClient().use { client ->
        client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode()
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/stability/ProductionServerAddressAcceptanceTest.kt`
Cases: AC9

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.stability

import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.collections.shouldNotContain
import org.springframework.boot.env.YamlPropertySourceLoader
import org.springframework.core.env.EnumerablePropertySource
import org.springframework.core.io.FileSystemResource

private const val PRODUCTION_RESOURCES = "src/main/resources"
private val PRODUCTION_FILES = listOf("application.yml", "application-release.yml")
private val ADDRESS_PROPERTIES = listOf("server.address", "management.server.address")

/**
 * The loopback limit is for tests only (AC9): in production nginx reaches the app from another
 * container, which a server bound to 127.0.0.1 would refuse.
 */
class ProductionServerAddressAcceptanceTest : BehaviorSpec({

    given("AC9 운영 설정 파일") {
        PRODUCTION_FILES.forEach { file ->
            ADDRESS_PROPERTIES.forEach { property ->
                then("AC9 $file 에는 $property 가 없다") {
                    val names = propertyNames(file)

                    names.shouldNotBeEmpty()
                    names shouldNotContain property
                }
            }
        }
    }
})

private fun propertyNames(file: String): List<String> =
    YamlPropertySourceLoader()
        .load(file, FileSystemResource("$PRODUCTION_RESOURCES/$file"))
        .filterIsInstance<EnumerablePropertySource<*>>()
        .flatMap { it.propertyNames.toList() }
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/stability/NamedDatabaseAcceptanceTest.kt`
Cases: AC13

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.stability

import com.dogGetDrunk.meetjyou.acceptance.stability.support.BareApp
import com.dogGetDrunk.meetjyou.acceptance.stability.support.BrokenApp
import com.dogGetDrunk.meetjyou.acceptance.stability.support.BrokenInitializer
import com.dogGetDrunk.meetjyou.acceptance.stability.support.StoredRows
import com.dogGetDrunk.meetjyou.acceptance.stability.support.TestApps
import com.dogGetDrunk.meetjyou.acceptance.stability.support.causes
import io.kotest.assertions.throwables.shouldThrowAny
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.longs.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.util.UUID

private const val H2_MEMORY = "jdbc:h2:mem:"
private const val H2_OPTIONS = ";MODE=MySQL;DB_CLOSE_DELAY=-1;NON_KEYWORDS=USER,VALUE"

// Never connected to: the bare application has no data source.
private const val MYSQL_URL = "jdbc:mysql://localhost/acceptance_shared"

// Makes the second context a different configuration from the first.
private val OTHER_CONFIGURATION = "acceptance.variant" to "second"

/**
 * Two live contexts on one named H2 database would drop each other's tables on close, so the second one
 * must not start (AC13). The main path runs the whole application; the rules on names and on failed
 * starts run an empty one, to which the same start-up check applies.
 */
class NamedDatabaseAcceptanceTest : BehaviorSpec({

    given("AC13 이름을 정한 H2 DB를 쓰는 살아 있는 앱") {
        then("AC13 설정이 다른 두 번째 컨텍스트는 DB 이름을 알리며 기동에 실패하고 첫 번째의 데이터는 그대로다") {
            val name = newName()
            TestApps.app(TestApps.DATABASE_URL to urlOf(name)).use { first ->
                val rows = StoredRows(first)
                val row = rows.save()

                val failure = shouldThrowAny {
                    TestApps.app(TestApps.DATABASE_URL to urlOf(name), OTHER_CONFIGURATION).close()
                }

                conflictMessage(failure) shouldContain "$H2_MEMORY$name"
                rows.has(row) shouldBe true
            }
        }

        then("AC13 첫 번째가 닫힌 뒤에는 두 번째 컨텍스트가 뜨고 테이블을 쓴다") {
            val name = newName()
            TestApps.app(TestApps.DATABASE_URL to urlOf(name)).close()

            TestApps.app(TestApps.DATABASE_URL to urlOf(name), OTHER_CONFIGURATION).use { second ->
                val rows = StoredRows(second)

                rows.regionCount() shouldBeGreaterThan 0L
                rows.has(rows.save()) shouldBe true
            }
        }
    }

    given("AC13 거절된 기동") {
        then("AC13 거절된 기동 뒤에도 첫 번째가 이름을 쥐고 있어 다음 기동도 실패한다") {
            val name = newName()
            TestApps.bare(urlOf(name)).use {
                repeat(2) {
                    val failure = shouldThrowAny { TestApps.bare(urlOf(name)).close() }

                    conflictMessage(failure) shouldContain "$H2_MEMORY$name"
                }
            }
        }

        then("AC13 거절된 컨텍스트는 이름을 쥐지 않아 첫 번째가 닫히면 새 컨텍스트가 뜬다") {
            val name = newName()
            TestApps.bare(urlOf(name)).use {
                shouldThrowAny { TestApps.bare(urlOf(name)).close() }
            }

            TestApps.bare(urlOf(name)).use { it.isActive shouldBe true }
        }
    }

    given("AC13 DB 이름 비교") {
        then("AC13 세미콜론 뒤 옵션이 달라도 이름이 같으면 실패한다") {
            val name = newName()
            TestApps.bare(urlOf(name)).use {
                val failure = shouldThrowAny { TestApps.bare("$H2_MEMORY$name").close() }

                conflictMessage(failure) shouldContain "$H2_MEMORY$name"
            }
        }

        listOf(
            "대소문자만 다른 이름" to { newName().let { urlOf(it.lowercase()) to urlOf(it.uppercase()) } },
            "이름 없는 H2 주소" to { H2_MEMORY to H2_MEMORY },
            "H2 메모리 DB가 아닌 같은 주소" to { MYSQL_URL to MYSQL_URL },
        ).forEach { (label, urls) ->
            then("AC13 $label 는 함께 떠도 된다") {
                val (firstUrl, secondUrl) = urls()
                TestApps.bare(firstUrl).use { first ->
                    TestApps.bare(secondUrl).use { second ->
                        first.isActive shouldBe true
                        second.isActive shouldBe true
                    }
                }
            }
        }
    }

    given("AC13 이름을 정한 컨텍스트가 다른 이유로 기동에 실패함") {
        then("AC13 빈을 만들다 기동에 실패한 컨텍스트는 이름을 놓는다") {
            val name = newName()
            val failure = shouldThrowAny { TestApps.bare(urlOf(name), BrokenApp::class.java).close() }
            messagesOf(failure) shouldContain BrokenApp.REASON

            TestApps.bare(urlOf(name)).use { it.isActive shouldBe true }
        }

        then("AC13 초기화 단계에서 기동에 실패한 컨텍스트는 이름을 놓는다") {
            val name = newName()
            val failure = shouldThrowAny {
                TestApps.bare(urlOf(name), BareApp::class.java, listOf(BrokenInitializer)).close()
            }
            messagesOf(failure) shouldContain BrokenInitializer.REASON

            TestApps.bare(urlOf(name)).use { it.isActive shouldBe true }
        }
    }
})

/** A name no other test uses. The letters matter: a name of digits alone has no upper case. */
private fun newName(): String = "acceptance_${UUID.randomUUID().toString().replace("-", "")}"

private fun urlOf(name: String): String = "$H2_MEMORY$name$H2_OPTIONS"

private fun conflictMessage(failure: Throwable): String =
    failure.causes().filterIsInstance<IllegalStateException>().joinToString("\n") { it.message.orEmpty() }

private fun messagesOf(failure: Throwable): String =
    failure.causes().joinToString("\n") { it.message.orEmpty() }
```

## Questions

None.
