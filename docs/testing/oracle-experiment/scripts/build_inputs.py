"""Build the per-defect, per-condition inputs for the oracle-separation experiment.

Run from the repository root: python3 -I docs/testing/oracle-experiment/scripts/build_inputs.py

The buggy variant is HEAD with the defect's annotation line removed (same change as the
past-defect diffs of brick 20261213-test-quality-reaudit). Comments are stripped from every
source shown to an agent, because the current comments explain the fix and would hand the
answer to the code-visible conditions.
"""
import pathlib
import re

ROOT = pathlib.Path(".")
EXP = ROOT / "docs/testing/oracle-experiment"
MAIN = ROOT / "src/main/java/com/dogGetDrunk/meetjyou"

DEFECTS = {
    "a1": {
        "unit": "CreatePlanRequest",
        "package": "com.dogGetDrunk.meetjyou.plan.dto",
        "files": ["plan/dto/CreatePlanRequest.kt"],
        "remove": ("plan/dto/CreatePlanRequest.kt", "    @JsonIgnore\n    fun isItinFinishAfterItinStart", "    fun isItinFinishAfterItinStart"),
        "usage": (
            "CreatePlanRequest is the JSON body of `POST /plans`. The controller validates it with "
            "Bean Validation (`@Valid`). `PlanService.createPlan(request, idempotencyKey)` computes "
            "`IdempotencyKeyService.hashRequest(request)` (SHA-256 of the Spring ObjectMapper "
            "serialization of the request) and stores it with the Idempotency-Key header; a retry with "
            "the same key and a different hash is rejected with 409 (`IdempotencyKeyConflictException`), "
            "the same key and the same hash returns the plan created the first time."
        ),
        "context_files": ["common/idempotency/IdempotencyKeyService.kt"],
    },
    "a2": {
        "unit": "CreatePartyRequest",
        "package": "com.dogGetDrunk.meetjyou.party.dto",
        "files": ["party/dto/CreatePartyRequest.kt"],
        "remove": ("party/dto/CreatePartyRequest.kt", "    @JsonIgnore\n    fun isItinStartAfterNow", "    fun isItinStartAfterNow"),
        "usage": (
            "CreatePartyRequest is the JSON body of `POST /parties`. The controller validates it with "
            "Bean Validation (`@Valid`). `PartyInfoService` computes "
            "`IdempotencyKeyService.hashRequest(request)` (SHA-256 of the Spring ObjectMapper "
            "serialization of the request) and stores it with the Idempotency-Key header; a retry with "
            "the same key and a different hash is rejected with 409 (`IdempotencyKeyConflictException`), "
            "the same key and the same hash returns the party created the first time. Mobile clients "
            "retry a failed request with the same body and the same key, possibly minutes later."
        ),
        "context_files": ["common/idempotency/IdempotencyKeyService.kt"],
    },
    "b": {
        "unit": "IdempotencyKey persistence (IdempotencyKey, IdempotencyKeyRepository, IdempotencyKeyService)",
        "package": "com.dogGetDrunk.meetjyou.common.idempotency",
        "files": [
            "common/idempotency/IdempotencyKey.kt",
            "common/idempotency/IdempotencyKeyRepository.kt",
            "common/idempotency/IdempotencyKeyService.kt",
        ],
        "remove": ("common/idempotency/IdempotencyKey.kt", "    @JdbcTypeCode(Types.VARCHAR)\n", ""),
        "usage": (
            "Post, plan and party creation accept an optional Idempotency-Key header. The service "
            "records (scope, user, key, created resource uuid, request hash) in the same transaction as "
            "the resource, and on a retry looks the row up by (scope, user id, key) and returns the "
            "stored resource uuid so the client gets the resource it created the first time. "
            "Production runs MySQL 8 with the schema from Flyway migrations; the migration for this "
            "table is shown below."
        ),
        "context_files": ["common/idempotency/IdempotencyScope.kt"],
        "context_sql": "src/main/resources/db/migration/V31__create_idempotency_key.sql",
    },
}

SIGNATURES = {
    "a1": """package com.dogGetDrunk.meetjyou.plan.dto

data class CreatePlanRequest(
    val title: String,
    val itinStart: java.time.Instant,
    val itinFinish: java.time.Instant,
    val location: String,
    val centerLat: Double,
    val centerLng: Double,
    val memo: String?,
    val markers: List<CreateMarkerRequest> = emptyList(),
    val regionCode: String? = null,
    val placeId: Long? = null,
    val tourContentId: String? = null,
) {
    fun isItinFinishAfterItinStart(): Boolean
}
""",
    "a2": """package com.dogGetDrunk.meetjyou.party.dto

data class CreatePartyRequest(
    val name: String,
    val capacity: Int,
    val itinStart: java.time.Instant,
    val itinFinish: java.time.Instant,
    val location: String,
    val regionCode: String? = null,
    val placeId: Long? = null,
    val tourContentId: String? = null,
    val planUuid: java.util.UUID? = null,
) {
    fun isItinStartAfterNow(): Boolean
    fun isItinFinishAfterItinStart(): Boolean
}

object PartyInfoLimits {
    const val MAX_CAPACITY = 10L
    fun isStartInPast(itinStart: java.time.Instant): Boolean
}
""",
    "b": """package com.dogGetDrunk.meetjyou.common.idempotency

// JPA entity, table idempotency_key
class IdempotencyKey(
    val scope: IdempotencyScope,
    val user: com.dogGetDrunk.meetjyou.user.User,
    val idempotencyKey: String,
    val resourceUuid: java.util.UUID,
    val requestHash: String,
) {
    val id: Long
    val createdAt: java.time.Instant
}

// Spring Data JPA repository
interface IdempotencyKeyRepository : JpaRepository<IdempotencyKey, Long> {
    fun findByScopeAndUser_IdAndIdempotencyKey(scope: IdempotencyScope, userId: Long, idempotencyKey: String): IdempotencyKey?
    fun deleteAllByUserIdIn(userIds: Collection<Long>): Int
}

// Spring @Service
class IdempotencyKeyService(idempotencyKeyRepository: IdempotencyKeyRepository, objectMapper: ObjectMapper) {
    fun validateKeyLength(key: String?)            // throws InvalidInputException when longer than MAX_KEY_LENGTH
    fun hashRequest(request: Any): String          // 64 hex chars
    fun resolveExisting(scope: IdempotencyScope, user: User, key: String, requestHash: String): java.util.UUID?
    fun record(scope: IdempotencyScope, user: User, key: String, resourceUuid: java.util.UUID, requestHash: String)
    companion object { const val MAX_KEY_LENGTH = 255 }
}
""",
}


def strip_comments(source: str) -> str:
    source = re.sub(r"/\*.*?\*/\n?", "", source, flags=re.S)
    lines = [line for line in source.splitlines() if not line.strip().startswith("//")]
    lines = [re.sub(r"\s+//.*$", "", line) for line in lines]
    return re.sub(r"\n{3,}", "\n\n", "\n".join(lines)).strip() + "\n"


def drop_unused_imports(source: str) -> str:
    """Removing the annotation leaves its import unused; an unused import would point at the defect."""
    lines = source.splitlines()
    body = "\n".join(line for line in lines if not line.startswith("import "))
    kept = []
    for line in lines:
        if line.startswith("import "):
            simple = line.split(".")[-1].strip()
            if not re.search(rf"\b{re.escape(simple)}\b", body):
                continue
        kept.append(line)
    return "\n".join(kept) + "\n"


def buggy_source(defect: dict, rel: str) -> str:
    text = (MAIN / rel).read_text()
    target_file, needle, replacement = defect["remove"]
    if rel == target_file:
        if text.count(needle) != 1:
            raise SystemExit(f"defect needle must occur once in {rel}")
        text = text.replace(needle, replacement)
        return drop_unused_imports(strip_comments(text))
    return strip_comments(text)


def fenced(title: str, body: str, lang: str = "kotlin") -> str:
    return f"### {title}\n\n```{lang}\n{body.rstrip()}\n```\n"


def build(key: str, defect: dict) -> None:
    out = EXP / "inputs" / key
    out.mkdir(parents=True, exist_ok=True)
    code = "".join(fenced(rel, buggy_source(defect, rel)) for rel in defect["files"])
    (out / "code.md").write_text(code)
    (out / "signatures.md").write_text(fenced("signatures (bodies and annotations omitted)", SIGNATURES[key]))
    context = [f"## How the unit is used\n\n{defect['usage']}\n"]
    for rel in defect["context_files"]:
        context.append(fenced(rel, strip_comments((MAIN / rel).read_text())))
    if "context_sql" in defect:
        context.append(fenced(defect["context_sql"], (ROOT / defect["context_sql"]).read_text(), "sql"))
    (out / "context.md").write_text("\n".join(context))
    (out / "unit.txt").write_text(f"{defect['unit']}\n{defect['package']}\n")


for name, spec in DEFECTS.items():
    build(name, spec)
    print(f"built inputs/{name}")
