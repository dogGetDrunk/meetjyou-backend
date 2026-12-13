package com.dogGetDrunk.meetjyou.measurement

import com.dogGetDrunk.meetjyou.place.importer.PlaceImportService
import com.dogGetDrunk.meetjyou.place.importer.PlaceImportStatusResponse
import com.dogGetDrunk.meetjyou.place.tour.TourQuotaPause
import com.github.benmanes.caffeine.cache.AsyncCache
import com.github.benmanes.caffeine.cache.Cache
import com.zaxxer.hikari.HikariDataSource
import org.springframework.aop.framework.AopProxyUtils
import org.springframework.cache.CacheManager
import org.springframework.context.ApplicationContextInitializer
import org.springframework.context.ConfigurableApplicationContext
import java.lang.reflect.Field
import java.lang.reflect.Modifier
import java.util.concurrent.ConcurrentMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import javax.sql.DataSource

/**
 * Remembers every Spring context a measurement run (PIT, Kover) starts, so the in-memory state of
 * its beans can be put back to what a freshly started context holds; a regular test run, and a
 * diagnostic run with the reset off, registers nothing (see [RESET_ENABLED]).
 *
 * Contexts are cached and reused, and PIT runs the covering tests again for every mutant. State a
 * test leaves in a cached bean (per-IP rate-limit buckets, caches over rows the H2 reset removed, a
 * paused outside API, a place import marked as running) then makes a later run of a test fail
 * whatever the mutant does. That failure would be recorded as a kill.
 */
class MeasurementContextRegistry : ApplicationContextInitializer<ConfigurableApplicationContext> {

    override fun initialize(context: ConfigurableApplicationContext) {
        if (!RESET_ENABLED) return
        contexts.add(context)
    }

    /** What one reset cleared, for the run log. */
    data class ResetCounts(val contexts: Int, val caches: Int, val maps: Int, val pauses: Int, val imports: Int)

    companion object {
        /** Set on every measurement JVM by the build; absent in a regular test run. */
        const val MEASUREMENT_PROPERTY = "meetjyou.measurement"
        private const val RESET_MODE = "reset"

        /** A measurement run with the per-class reset on (the build passes "noreset" for the diagnostic run). */
        val RESET_ENABLED: Boolean = System.getProperty(MEASUREMENT_PROPERTY) == RESET_MODE

        /** Any measurement run, reset on or off: failure lines are printed in both. */
        val MEASUREMENT_RUN: Boolean = System.getProperty(MEASUREMENT_PROPERTY) != null

        private const val APP_PACKAGE = "com.dogGetDrunk.meetjyou."

        // TourQuotaPause keeps its pause in this field and has no way to end it early.
        private const val PAUSED_UNTIL_FIELD = "pausedUntil"

        // PlaceImportService keeps its one-at-a-time guard and last status in these fields. A mutant that
        // skips releasing the guard leaves it held in the cached bean, so every later start answers 409.
        private const val IMPORT_RUNNING_FIELD = "running"
        private const val IMPORT_STATUS_FIELD = "status"
        private const val H2_MEMORY_PREFIX = "jdbc:h2:mem:"
        private const val H2_OPTION_SEPARATOR = ';'

        private val contexts = CopyOnWriteArrayList<ConfigurableApplicationContext>()

        /**
         * Empties the Caffeine caches and concurrent maps that app singletons hold in fields, every
         * Spring cache, an outside-API pause and the place import guard, in every context that is
         * still active.
         */
        fun resetInMemoryState(): ResetCounts {
            contexts.removeIf { !it.isActive }
            val counter = Counter()
            contexts.forEach { context ->
                resetBeans(context, counter)
                context.getBeansOfType(CacheManager::class.java).values.forEach { manager ->
                    manager.cacheNames.forEach { name -> manager.getCache(name)?.clear() }
                }
            }
            return ResetCounts(contexts.size, counter.caches, counter.maps, counter.pauses, counter.imports)
        }

        /**
         * One data source per in-memory H2 database an active context uses, keyed by the database URL
         * without its options. Test classes that need their own database (`spring.datasource.url`) keep
         * it apart from the shared one, so emptying the shared database alone leaves their rows behind.
         */
        fun h2DataSources(): Map<String, DataSource> {
            contexts.removeIf { !it.isActive }
            val found = linkedMapOf<String, DataSource>()
            contexts.forEach { context ->
                context.getBeansOfType(DataSource::class.java).values.forEach { dataSource ->
                    val url = jdbcUrl(dataSource)
                    if (url != null && url.startsWith(H2_MEMORY_PREFIX)) {
                        found.putIfAbsent(url.substringBefore(H2_OPTION_SEPARATOR), dataSource)
                    }
                }
            }
            return found
        }

        private fun jdbcUrl(dataSource: DataSource): String? =
            if (dataSource.isWrapperFor(HikariDataSource::class.java)) {
                dataSource.unwrap(HikariDataSource::class.java).jdbcUrl
            } else {
                null
            }

        private fun resetBeans(context: ConfigurableApplicationContext, counter: Counter) {
            val factory = context.beanFactory
            factory.singletonNames
                .mapNotNull { name -> factory.getSingleton(name) }
                .map { bean -> AopProxyUtils.getSingletonTarget(bean) ?: bean }
                .filter { target -> target.javaClass.name.startsWith(APP_PACKAGE) }
                .forEach { target ->
                    if (target is PlaceImportService) resetImport(target).also { counter.imports++ }
                    appFields(target.javaClass).forEach { field -> resetValue(field.get(target), counter) }
                }
        }

        /** Instance fields declared by [type] and its superclasses inside the app package. */
        private fun appFields(type: Class<*>): List<Field> =
            generateSequence(type) { it.superclass }
                .takeWhile { it.name.startsWith(APP_PACKAGE) }
                .flatMap { it.declaredFields.asSequence() }
                .filter { !Modifier.isStatic(it.modifiers) && it.trySetAccessible() }
                .toList()

        private fun resetValue(value: Any?, counter: Counter) {
            when (value) {
                is Cache<*, *> -> value.invalidateAll().also { counter.caches++ }
                is AsyncCache<*, *> -> value.synchronous().invalidateAll().also { counter.caches++ }
                is ConcurrentMap<*, *> -> value.clear().also { counter.maps++ }
                is TourQuotaPause -> endPause(value).also { counter.pauses++ }
                else -> Unit
            }
        }

        private fun endPause(pause: TourQuotaPause) {
            val field = TourQuotaPause::class.java.getDeclaredField(PAUSED_UNTIL_FIELD)
            field.trySetAccessible()
            @Suppress("UNCHECKED_CAST")
            val pausedUntil = field.get(pause) as AtomicReference<Any?>
            pausedUntil.set(null)
        }

        private fun resetImport(service: PlaceImportService) {
            val running = PlaceImportService::class.java.getDeclaredField(IMPORT_RUNNING_FIELD)
            running.trySetAccessible()
            (running.get(service) as AtomicBoolean).set(false)
            val status = PlaceImportService::class.java.getDeclaredField(IMPORT_STATUS_FIELD)
            status.trySetAccessible()
            status.set(service, PlaceImportStatusResponse.IDLE)
        }
    }

    private class Counter {
        var caches = 0
        var maps = 0
        var pauses = 0
        var imports = 0
    }
}
