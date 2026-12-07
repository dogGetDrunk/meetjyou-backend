package com.dogGetDrunk.meetjyou.loadtest.realistic;

/** Gatling session attribute names. */
final class Keys {

    static final String ACCOUNT = "account";
    static final String NO_ACCOUNT = "noAccount";
    static final String CAPPED = "capped";
    static final String SESSION_START = "sessionStart";
    static final String PAR = "parSession";

    static final String FLOW_NAME = "flowName";
    static final String FLOW_PHASE = "flowPhase";
    static final String FLOW_FAILED = "flowFailed";

    static final String STATUS = "capturedStatus";
    static final String LATENCY = "capturedLatency";
    static final String ERROR_CODE = "capturedErrorCode";
    static final String BODY = "capturedBody";
    static final String LAST_FAILED = "lastFailed";
    static final String LAST_LATENCY = "lastLatency";
    static final String ATTEMPT = "attempt";

    static final String LIST_PAGE = "listPage";
    static final String LIST_ITEMS = "listItems";
    static final String NEW_ITEMS = "newItems";
    static final String THUMB_CACHE = "thumbCache";
    static final String PROFILE_CACHE = "profileCache";
    static final String PAR_UUIDS = "parUuids";

    static final String TARGET_POST = "targetPost";
    static final String TARGET_PARTY = "targetParty";
    static final String TARGET_USER = "targetUser";
    static final String TARGET_ROOM = "targetRoom";
    static final String TARGET_APPLICANT = "targetApplicant";
    static final String DETAIL_AUTHOR_IMAGE = "detailAuthorImage";
    static final String DETAIL_APPLIED = "detailApplied";
    static final String RECEIVED_ROWS = "receivedRows";
    static final String FANOUT_POSTS = "fanoutPosts";
    static final String FANOUT_POST = "fanoutPost";
    static final String CREATED_PARTY = "createdParty";
    static final String CREATED_ROOM = "createdRoom";

    static final String STOMP_STARTED = "stompStarted";
    static final String STOMP_ACK = "stompAck";
    static final String MESSAGE_TEXT = "messageText";

    private Keys() {
    }
}
