package com.dogGetDrunk.meetjyou.loadtest.realistic;

import com.dogGetDrunk.meetjyou.loadtest.realistic.judge.ExpectedOutcomes;
import com.dogGetDrunk.meetjyou.loadtest.realistic.judge.RequestSpec;

import java.util.List;
import java.util.Map;

/**
 * Every request name the scenario issues, one per API (not per screen), so the judgment is per API
 * as the protocol requires. The user behavior model document lists the same names.
 */
public final class Catalog {

    public static final RequestSpec GET_POSTS = RequestSpec.of("GET /posts");
    public static final RequestSpec GET_POST = RequestSpec.of("GET /posts/{uuid}");
    public static final RequestSpec GET_POSTS_BY_AUTHOR = RequestSpec.of("GET /posts/author/{uuid}");
    public static final RequestSpec MY_PARTIES = RequestSpec.of("GET /users/me/parties");
    public static final RequestSpec BASIC_INFO = RequestSpec.of("GET /users/{uuid}/basic-info");
    public static final RequestSpec POST_THUMB_PAR = RequestSpec.of("POST /posts/img/thumbnail/par/download");
    public static final RequestSpec POST_ORIGINAL_PAR = RequestSpec.of("POST /posts/{uuid}/img/original/par/download");
    public static final RequestSpec PROFILE_THUMB_PAR = RequestSpec.of("POST /users/img/profile/thumbnail/par/download");
    public static final RequestSpec NOTICES = RequestSpec.of("GET /notification-center/notices");
    public static final RequestSpec RECEIVED = RequestSpec.of("GET /notification-center/received-applications");
    public static final RequestSpec SENT = RequestSpec.of("GET /notification-center/sent-applications");
    public static final RequestSpec NOTICES_READ = RequestSpec.of("POST /notification-center/notices/read");
    public static final RequestSpec RECEIVED_READ = RequestSpec.of("POST /notification-center/received-applications/read");
    public static final RequestSpec SENT_READ = RequestSpec.of("POST /notification-center/sent-applications/read");
    public static final RequestSpec APPLY = RequestSpec.withExpected("POST /parties/{uuid}/join-requests",
            ExpectedOutcomes.CONFLICT, ExpectedOutcomes.APPLY_CONFLICT_CODES);
    public static final RequestSpec APPROVE = new RequestSpec("POST /parties/{uuid}/join-requests/{applicant}/approve",
            Map.of(ExpectedOutcomes.CONFLICT, ExpectedOutcomes.APPROVE_CONFLICT_CODES,
                    ExpectedOutcomes.NOT_FOUND, ExpectedOutcomes.APPROVE_NOT_FOUND_CODES));
    public static final RequestSpec CREATE_PARTY = RequestSpec.of("POST /parties");
    public static final RequestSpec CREATE_POST = RequestSpec.withExpected("POST /posts",
            ExpectedOutcomes.CONFLICT, ExpectedOutcomes.POST_CONFLICT_CODES);
    public static final RequestSpec CHAT_MESSAGES = RequestSpec.of("GET /chat/rooms/{uuid}/messages");
    public static final RequestSpec CHAT_READ = RequestSpec.of("POST /chat/rooms/{uuid}/read");
    public static final RequestSpec WS_OPEN = RequestSpec.of("WS open /ws-chat");
    public static final RequestSpec STOMP_CONNECT = RequestSpec.of("STOMP CONNECT");
    public static final RequestSpec STOMP_SEND_ECHO = RequestSpec.of("STOMP SEND echo");

    public static final List<RequestSpec> ALL = List.of(
            GET_POSTS, GET_POST, GET_POSTS_BY_AUTHOR, MY_PARTIES, BASIC_INFO, POST_THUMB_PAR,
            POST_ORIGINAL_PAR, PROFILE_THUMB_PAR, NOTICES, RECEIVED, SENT, NOTICES_READ, RECEIVED_READ,
            SENT_READ, APPLY, APPROVE, CREATE_PARTY, CREATE_POST, CHAT_MESSAGES, CHAT_READ, WS_OPEN,
            STOMP_CONNECT, STOMP_SEND_ECHO);

    private Catalog() {
    }

    public static List<String> names() {
        return ALL.stream().map(RequestSpec::name).toList();
    }
}
