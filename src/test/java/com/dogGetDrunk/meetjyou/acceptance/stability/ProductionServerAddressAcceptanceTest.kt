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
