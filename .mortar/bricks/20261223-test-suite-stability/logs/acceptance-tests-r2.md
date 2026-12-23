### X-1 test-defect

- The dispute is right. `build/reports/detekt/detekt.txt` holds exactly one finding, `UtilityClassWithPublicConstructor` on `BrokenApp` in `TestApps.kt`.
- The project rules in `CLAUDE.md` require new code to pass detekt without additions to `baseline.xml`. The acceptance tests must run under the gate commands, so the defect is in the test file, not the product.
- `BrokenApp` had only an `init` block and a companion object, which detekt reads as a utility class. It cannot become an `object`, because the test needs Spring to instantiate it and fail during the context refresh.
- Fix: the failure moves from the `init` block to the initializer of an instance property. The constructor still throws the same `IllegalStateException` with the same message at the same moment.
- No assertion, case or other test file changes. The other locked files stay as they are.
- Not verified by a run: this round is read-only, so neither detekt nor the tests were executed on the new version.

## Technique tables

The tables of `acceptance-tests-r1.md` still hold in full. Only the fixture behind the failed-start rows of AC13 changes, so those rows are repeated here.

### Equivalence partitioning

| Input, state or setting | Partition | Valid? | Expected | Case | Test |
|---|---|---|---|---|---|
| How the owner of a named DB fails to start | while its beans are created (`BrokenApp`) | invalid | the start fails with the fixture's reason, the name is released | AC13 | `NamedDatabaseAcceptanceTest` |
| How the owner of a named DB fails to start | before the context refresh (`BrokenInitializer`) | invalid | the start fails with the fixture's reason, the name is released | AC13 | `NamedDatabaseAcceptanceTest` |

### Boundary value analysis

No ordered value is touched by this change.

### Decision table: named DB ownership after a failed start (AC13)

| Same name | Holder state | Second start |
|---|---|---|
| yes | failed during refresh | starts |
| yes | failed before refresh | starts |

### State transitions: a DB name (AC13)

| From | Event | To |
|---|---|---|
| owned | the owner fails while its beans are created | free |
| owned | the owner fails before the refresh | free |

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
    // Evaluated by the constructor, so Spring fails when it instantiates this class.
    val neverAssigned: String = error(REASON)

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

## Questions

None.
