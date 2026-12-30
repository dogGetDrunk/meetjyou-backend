package com.dogGetDrunk.meetjyou.convention

import org.jetbrains.kotlin.cli.common.messages.MessageCollector
import org.jetbrains.kotlin.cli.jvm.compiler.EnvironmentConfigFiles
import org.jetbrains.kotlin.cli.jvm.compiler.KotlinCoreEnvironment
import org.jetbrains.kotlin.com.intellij.openapi.util.Disposer
import org.jetbrains.kotlin.config.CommonConfigurationKeys
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.KtPsiFactory

/** Syntax trees without type resolution: enough to see nesting and comments, and fast over the whole project. */
internal object KotlinSource {
    private val factory: KtPsiFactory by lazy {
        val configuration = CompilerConfiguration().apply {
            put(CommonConfigurationKeys.MESSAGE_COLLECTOR_KEY, MessageCollector.NONE)
        }
        // Lives as long as the test JVM.
        val environment = KotlinCoreEnvironment.createForProduction(
            Disposer.newDisposable("convention scans"),
            configuration,
            EnvironmentConfigFiles.JVM_CONFIG_FILES,
        )
        KtPsiFactory(environment.project, markGenerated = false)
    }

    // The parser accepts "\n" only.
    fun parse(source: SourceText): KtFile =
        factory.createFile(source.path.substringAfterLast('/'), source.text.replace("\r\n", "\n"))

    fun lineOf(file: KtFile, offset: Int): Int = file.text.substring(0, offset).count { it == '\n' } + 1
}
