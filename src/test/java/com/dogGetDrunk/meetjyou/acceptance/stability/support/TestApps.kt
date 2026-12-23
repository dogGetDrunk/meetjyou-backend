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
