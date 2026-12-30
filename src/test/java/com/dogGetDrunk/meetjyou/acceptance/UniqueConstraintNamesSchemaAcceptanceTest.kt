package com.dogGetDrunk.meetjyou.acceptance

import com.dogGetDrunk.meetjyou.common.exception.UniqueConstraintConflicts
import com.dogGetDrunk.meetjyou.convention.UniqueConstraintNames
import com.dogGetDrunk.meetjyou.terms.Terms
import com.dogGetDrunk.meetjyou.user.UserUniqueConstraints
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.collections.shouldNotBeEmpty
import jakarta.persistence.EntityManagerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.test.context.ActiveProfiles

@SpringBootTest
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class,
    AuthenticationDetailsProvider::class,
    ObjectStorageClient::class,
    WorkRequestClient::class,
)
class UniqueConstraintNamesSchemaAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var entityManagerFactory: EntityManagerFactory

    init {
        extensions(SpringExtension())

        given("AC4 all production JPA entities and 409-mapped unique constraints") {
            `when`("UniqueConstraintNames scans the metamodel") {
                then("AC4 finds no unnamed @Table unique constraint") {
                    val entityClasses = entityManagerFactory.metamodel.entities.map { it.javaType }
                    entityClasses.shouldNotBeEmpty()

                    UniqueConstraintNames.unnamed(entityClasses).shouldBeEmpty()
                }

                then("AC4 exposes the four newly named constraints in UniqueConstraintConflicts.constraintNames") {
                    UniqueConstraintConflicts.constraintNames.shouldContainAll(
                        "uq_user_preference",
                        "uk_unp_user_type",
                        "uk_version_platform",
                        "uk_terms_type_version",
                    )
                }

                then("AC4 finds every mapped constraint name declared on an entity or exempted as MySQL-only") {
                    val entityClasses = entityManagerFactory.metamodel.entities.map { it.javaType }
                    val mapped = UniqueConstraintConflicts.constraintNames + setOf(
                        UserUniqueConstraints.NICKNAME,
                        UserUniqueConstraints.SOCIAL_IDENTITY,
                    )

                    UniqueConstraintNames.undeclared(
                        names = mapped,
                        entities = entityClasses,
                        mySqlOnly = setOf(Terms.UNIQUE_ACTIVE_TYPE),
                    ).shouldBeEmpty()
                }
            }
        }
    }
}
