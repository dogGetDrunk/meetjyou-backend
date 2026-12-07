package com.dogGetDrunk.meetjyou.loadtest.realistic.judge;

import java.util.Set;

/**
 * Responses that are a normal answer to concurrent fake users, not a server failure.
 *
 * <p>Many sessions apply to the same few fake parties, so "party full", "already a member" and the
 * like are the server rejecting a request for the current state, which the app shows as a message.
 * {@code CONCURRENT_REQUEST_CONFLICT} is not on the list: it is a lock conflict the server resolved by
 * rolling back, and the protocol counts it as a failure.
 */
public final class ExpectedOutcomes {

    public static final int CONFLICT = 409;
    public static final int NOT_FOUND = 404;

    /** Rejections of an apply because of the party's current state. */
    public static final Set<String> APPLY_CONFLICT_CODES = Set.of(
            "PARTY_FULL",
            "PARTY_RECRUITMENT_CLOSED",
            "PARTY_JOIN_NOT_ALLOWED",
            "PARTY_JOIN_ALREADY_MEMBER",
            "PARTY_JOIN_REJECTED_COOLDOWN");

    /** Another session approved the same applicant first, or the party filled up meanwhile. */
    public static final Set<String> APPROVE_CONFLICT_CODES = Set.of(
            "PARTY_FULL",
            "PARTY_JOIN_ALREADY_MEMBER");
    public static final Set<String> APPROVE_NOT_FOUND_CODES = Set.of("PARTY_JOIN_REQUEST_NOT_FOUND");

    /** A host's party already has its post (the post write raced with another session). */
    public static final Set<String> POST_CONFLICT_CODES = Set.of("PARTY_POST_ALREADY_EXISTS");

    public static final String CONCURRENT_REQUEST_CONFLICT = "CONCURRENT_REQUEST_CONFLICT";

    private ExpectedOutcomes() {
    }
}
