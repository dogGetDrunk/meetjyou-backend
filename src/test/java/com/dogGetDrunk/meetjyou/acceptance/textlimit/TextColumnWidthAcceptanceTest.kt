package com.dogGetDrunk.meetjyou.acceptance.textlimit

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.shouldBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.ActiveProfiles

/**
 * AC19: the width each entity declares. H2 builds its tables from the entities, so a column without a
 * declared length shows up as 255. EntityColumnWidthDockerTest compares the same mapping with MySQL.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class TextColumnWidthAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var jdbc: JdbcTemplate

    init {
        extensions(SpringExtension())

        given("AC19 엔티티가 선언한 글자 칸의 너비") {
            WIDTHS.forEach { (column, width) ->
                then("AC19 $column 은 ${width}자다") { declaredWidths(column) shouldBe listOf(width) }
            }
        }
    }

    private fun declaredWidths(column: String): List<Long> {
        val (table, name) = column.split('.')
        return jdbc.query(
            """SELECT CHARACTER_MAXIMUM_LENGTH FROM INFORMATION_SCHEMA.COLUMNS
               WHERE LOWER(TABLE_NAME) = ? AND LOWER(COLUMN_NAME) = ?""",
            { rs, _ -> rs.getLong(1) },
            table, name,
        )
    }

    private companion object {
        val WIDTHS = mapOf(
            "post.title" to 50L,
            "post.destination" to 50L,
            "post.content" to 500L,
            "plan.title" to 20L,
            "plan.destination" to 50L,
            "plan.memo" to 500L,
            "companion_plan.title" to 20L,
            "companion_plan.destination" to 50L,
            "marker.place" to 100L,
            "marker.memo" to 500L,
            "companion_plan_marker.place" to 100L,
            "companion_application.note" to 500L,
        )
    }
}
