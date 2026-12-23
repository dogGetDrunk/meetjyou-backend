package com.dogGetDrunk.meetjyou.support

import org.springframework.context.ApplicationContextInitializer
import org.springframework.context.ConfigurableApplicationContext
import org.springframework.core.env.ConfigurableEnvironment
import java.lang.ref.WeakReference
import java.util.concurrent.ConcurrentHashMap

/**
 * Refuses to start a context on a named in-memory H2 database that another live context already uses.
 *
 * The context cache closes contexts while tests still run, and create-drop then drops the tables of the
 * closed context's database. A second context on that database would fail later, in whichever test runs
 * next, so the mistake is reported at start-up instead. Keep the default URL of application-test.yml, or
 * give each configuration its own name.
 */
class H2DatabaseOwnership : ApplicationContextInitializer<ConfigurableApplicationContext> {

    override fun initialize(context: ConfigurableApplicationContext) {
        val database = namedDatabase(context.environment) ?: return
        // A closed context, or one that failed to start, is not active and so no longer holds the name.
        val held = owners[database]?.get()?.isActive == true
        check(!held) {
            "$database is already used by another live test context; closing one would drop the other's tables"
        }
        owners[database] = WeakReference(context)
    }

    /** The database part of the URL, or null when no other context can reach the same database. */
    private fun namedDatabase(environment: ConfigurableEnvironment): String? {
        val rawUrl = environment.propertySources.firstNotNullOfOrNull { it.getProperty(URL_PROPERTY) }?.toString()
        if (rawUrl == null || RANDOM_PLACEHOLDER in rawUrl) return null
        val database = environment.getProperty(URL_PROPERTY).orEmpty().substringBefore(OPTION_SEPARATOR)
        return database.takeIf { it.startsWith(H2_MEMORY_PREFIX) && it != H2_MEMORY_PREFIX }
    }

    private companion object {
        const val URL_PROPERTY = "spring.datasource.url"
        const val H2_MEMORY_PREFIX = "jdbc:h2:mem:"
        const val RANDOM_PLACEHOLDER = "\${random."
        const val OPTION_SEPARATOR = ';'

        // Weak, so a closed context can be collected: freeing closed contexts is what the cache cap is for.
        val owners = ConcurrentHashMap<String, WeakReference<ConfigurableApplicationContext>>()
    }
}
