package com.dogGetDrunk.meetjyou.terms

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import jakarta.persistence.UniqueConstraint
import org.hibernate.annotations.JdbcTypeCode
import java.sql.Types
import java.time.Instant
import java.util.UUID

@Entity
@Table(
    name = "terms",
    uniqueConstraints = [UniqueConstraint(name = Terms.UNIQUE_TYPE_VERSION, columnNames = ["type", "version"])],
)
class Terms(
    @Enumerated(EnumType.STRING)
    val type: TermsType,
    @Column(length = 20)
    val version: String,
    @Column(name = "display_text")
    val displayText: String,
    val required: Boolean,
    @Column(name = "content_object_key")
    val contentObjectKey: String,
    @Column(name = "content_hash", length = 64)
    val contentHash: String,
    @Enumerated(EnumType.STRING)
    var status: TermsStatus = TermsStatus.ACTIVE,
    @Column(name = "effective_at")
    var effectiveAt: Instant = Instant.now(),
) {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long = 0L

    @JdbcTypeCode(Types.VARCHAR)
    val uuid: UUID = UUID.randomUUID()

    @Column(name = "created_at", insertable = false, updatable = false)
    var createdAt: Instant? = null
        protected set

    @Column(name = "updated_at", insertable = false, updatable = false)
    var updatedAt: Instant? = null
        protected set

    companion object {
        const val UNIQUE_TYPE_VERSION = "uk_terms_type_version"

        // MySQL-only (V54): unique over a generated column that holds `type` while the row is ACTIVE
        // and NULL otherwise, so each type has at most one ACTIVE row. H2 builds the schema from this
        // entity and lacks it; src/dockerTest pins it.
        const val UNIQUE_ACTIVE_TYPE = "uk_terms_active_type"
    }
}
