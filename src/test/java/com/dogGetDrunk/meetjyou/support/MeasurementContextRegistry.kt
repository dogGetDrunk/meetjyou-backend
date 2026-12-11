package com.dogGetDrunk.meetjyou.support

import com.dogGetDrunk.meetjyou.place.tour.TourQuotaPause
import com.github.benmanes.caffeine.cache.AsyncCache
import com.github.benmanes.caffeine.cache.Cache
import org.springframework.aop.framework.AopProxyUtils
import org.springframework.cache.CacheManager
import org.springframework.context.ApplicationContextInitializer
import org.springframework.context.ConfigurableApplicationContext
import java.lang.reflect.Field
import java.lang.reflect.Modifier
import java.util.concurrent.ConcurrentMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicReference

/**
 * Remembers every Spring context a measurement run (PIT, Kover) starts, so the in-memory state of
 * its beans can be put back to what a freshly started context holds; a regular test run registers
 * nothing (see [MeasurementH2ResetListener.RESET_URL_PROPERTY]).
 *
 * Contexts are cached and reused, and PIT runs the covering tests again for every mutant. State a
 * test leaves in a cached bean (per-IP rate-limit buckets, caches over rows the H2 reset removed, a
 * paused outside API) then makes a later run of a test fail whatever the mutant does. That failure
 * would be recorded as a kill.
 */
class MeasurementContextRegistry : ApplicationContextInitializer<ConfigurableApplicationContext> {

    override fun initialize(context: ConfigurableApplicationContext) {
        if (System.getProperty(MeasurementH2ResetListener.RESET_URL_PROPERTY) == null) return
        contexts.add(context)
    }

    /** What one reset cleared, for the run log. */
    data class ResetCounts(val contexts: Int, val caches: Int, val maps: Int, val pauses: Int)

    companion object {
        private const val APP_PACKAGE = "com.dogGetDrunk.meetjyou."

        // TourQuotaPause keeps its pause in this field and has no way to end it early.
        private const val PAUSED_UNTIL_FIELD = "pausedUntil"

        private val contexts = CopyOnWriteArrayList<ConfigurableApplicationContext>()

        /**
         * Empties the Caffeine caches and concurrent maps that app singletons hold in fields, every
         * Spring cache, and an outside-API pause, in every context that is still active.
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
            return ResetCounts(contexts.size, counter.caches, counter.maps, counter.pauses)
        }

        private fun resetBeans(context: ConfigurableApplicationContext, counter: Counter) {
            val factory = context.beanFactory
            factory.singletonNames
                .mapNotNull { name -> factory.getSingleton(name) }
                .map { bean -> AopProxyUtils.getSingletonTarget(bean) ?: bean }
                .filter { target -> target.javaClass.name.startsWith(APP_PACKAGE) }
                .forEach { target ->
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
    }

    private class Counter {
        var caches = 0
        var maps = 0
        var pauses = 0
    }
}
