package com.dogGetDrunk.meetjyou.common.web

/**
 * The `sort` names a client may send to this paged parameter. Without the annotation the parameter
 * takes no client sort at all (see [SortAllowlistInterceptor]).
 */
@Target(AnnotationTarget.VALUE_PARAMETER)
@Retention(AnnotationRetention.RUNTIME)
@MustBeDocumented
annotation class SortableBy(val list: SortableList)

/** Names the old party had, which clients may still sort by. `LegacyPartySort` turns them into post paths. */
private val PARTY_NAMES = setOf(
    "name", "uuid", "id", "itinStart", "itinFinish", "destination", "joined", "capacity", "createdAt",
    "lastEditedAt", "regionCode", "tourContentId", "place.name", "recruitmentStatus", "progressStatus",
    "imageState",
)

/** The same names as a list whose rows hang below a party sends them. */
private val NESTED_PARTY_NAMES = PARTY_NAMES.map { "party.$it" }.toSet()

private val HOST_POST_NAMES = NESTED_PARTY_NAMES + setOf("createdAt", "joined", "itinStart", "status", "progressStatus")

/**
 * A name here is part of the API: adding a column to an entity does not make it sortable.
 */
enum class SortableList(val names: Set<String>) {
    /** `views` and `deadline` are the lounge's own orders, not columns. */
    LOUNGE_POSTS(HOST_POST_NAMES + setOf("views", "deadline")),
    HOST_POSTS(HOST_POST_NAMES),
    PARTIES(PARTY_NAMES),
    MEMBERSHIPS(NESTED_PARTY_NAMES + "joinedAt"),
    APPLICATIONS(NESTED_PARTY_NAMES + setOf("statusChangedAt", "joinedAt")),
    PLANS_OF_USER(setOf("itinStart")),
    MY_PLANS(setOf("updatedAt")),
    NOTICES(setOf("createdAt")),
    USERS(setOf("id")),
}
