package com.dogGetDrunk.meetjyou.acceptance

import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldMatch
import org.apache.catalina.util.ServerInfo
import org.apache.el.ExpressionFactoryImpl
import org.apache.tomcat.websocket.server.WsServerContainer
import org.springframework.boot.SpringBootVersion
import java.io.File

/**
 * Verifies AC1 runtime dependency versions without any -P override.
 * AC2 (full suite pass with unchanged expectations and zero skipped/deleted tests) is enforced by
 * running the `./gradlew test build` gate alongside the skipped-test guard in build.gradle.kts.
 */
class FrameworkUpgradeVersionAcceptanceTest : BehaviorSpec({

    given("AC1 default runtime classpath without -P overrides") {
        `when`("Spring Boot version is read at runtime") {
            then("it is 3.5.16") {
                SpringBootVersion.getVersion() shouldBe EXPECTED_SPRING_BOOT_VERSION
            }
        }

        `when`("Tomcat ServerInfo version is read at runtime") {
            then("it matches 10.1.63") {
                ServerInfo.getServerNumber() shouldMatch EXPECTED_TOMCAT_NUMBER_PATTERN
            }
        }

        TOMCAT_MODULES.forEach { (moduleName, anchorClass) ->
            `when`("the loaded jar of $moduleName is inspected") {
                then("it is $moduleName-$EXPECTED_TOMCAT_VERSION.jar") {
                    loadedJarName(anchorClass) shouldBe "$moduleName-$EXPECTED_TOMCAT_VERSION.jar"
                }
            }
        }
    }
})

private const val EXPECTED_SPRING_BOOT_VERSION = "3.5.16"
private const val EXPECTED_TOMCAT_VERSION = "10.1.63"
private val EXPECTED_TOMCAT_NUMBER_PATTERN = Regex("""^10\.1\.63(\.0)?$""")

private val TOMCAT_MODULES: List<Pair<String, Class<*>>> = listOf(
    "tomcat-embed-core" to ServerInfo::class.java,
    "tomcat-embed-el" to ExpressionFactoryImpl::class.java,
    "tomcat-embed-websocket" to WsServerContainer::class.java,
)

private fun loadedJarName(clazz: Class<*>): String =
    File(clazz.protectionDomain.codeSource.location.toURI()).name
