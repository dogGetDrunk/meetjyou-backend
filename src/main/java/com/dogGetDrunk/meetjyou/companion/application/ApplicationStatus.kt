package com.dogGetDrunk.meetjyou.companion.application

enum class ApplicationStatus {
    PENDING,
    ACCEPTED,
    REJECTED,

    /** Withdrawn by the applicant. Read only to decide a re-application; everything else treats it as absent. */
    CANCELLED,
}
