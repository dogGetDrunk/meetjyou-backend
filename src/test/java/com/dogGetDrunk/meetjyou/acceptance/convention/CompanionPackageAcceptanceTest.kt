package com.dogGetDrunk.meetjyou.acceptance.convention

import com.lemonappdev.konsist.api.Konsist
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import jakarta.persistence.Entity
import org.springframework.data.repository.Repository

/**
 * AC4: no party entity or party repository is left in the service code, and the companion entities
 * and repositories the spec names live in the companion package.
 */
class CompanionPackageAcceptanceTest : BehaviorSpec({
    val scope = Konsist.scopeFromProduction()

    Given("AC4 서비스 코드(src/main)") {
        Then("AC4 파티 엔티티와 파티 저장소가 없다") {
            val classes = scope.classes()
            val names = classes.map { it.name } + scope.interfaces().map { it.name }
            names.shouldNotBeEmpty()

            names.filter { it in REMOVED }.shouldBeEmpty()
            classes.filter { declaration -> declaration.annotations.any { it.name == "Entity" } }
                .map { it.name }
                .filter { "Party" in it }
                .shouldBeEmpty()
            names.filter { it.endsWith("Repository") && "Party" in it }.shouldBeEmpty()
        }
        Then("AC4 동행 엔티티와 저장소가 companion 패키지에 있다") {
            ENTITIES.forEach { name ->
                val type = runCatching { Class.forName("$BASE.$name") }.getOrNull()
                withClue(name) {
                    type.shouldNotBeNull()
                    type.isAnnotationPresent(Entity::class.java) shouldBe true
                }
            }
            REPOSITORIES.forEach { name ->
                val type = runCatching { Class.forName("$BASE.$name") }.getOrNull()
                withClue(name) {
                    type.shouldNotBeNull()
                    Repository::class.java.isAssignableFrom(type) shouldBe true
                }
            }
        }
    }
}) {
    private companion object {
        const val BASE = "com.dogGetDrunk.meetjyou"
        val REMOVED = setOf(
            "Party", "PartyRepository", "PartyRowLock", "UserParty", "UserPartyRepository", "PartyApplication",
            "PartyApplicationRepository", "PartyPlan", "PartyPlanMarker", "PartyPlanRepository",
            "PartyPlanMarkerRepository",
        )
        val ENTITIES = listOf(
            "companion.member.CompanionMember",
            "companion.application.CompanionApplication",
            "companion.plan.CompanionPlan",
            "companion.plan.CompanionPlanMarker",
        )
        val REPOSITORIES = listOf(
            "companion.member.CompanionMemberRepository",
            "companion.application.CompanionApplicationRepository",
            "companion.plan.CompanionPlanRepository",
        )
    }
}
