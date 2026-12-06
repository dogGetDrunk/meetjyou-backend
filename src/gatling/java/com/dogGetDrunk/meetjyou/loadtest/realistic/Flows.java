package com.dogGetDrunk.meetjyou.loadtest.realistic;

import com.dogGetDrunk.meetjyou.loadtest.realistic.model.FakeTarget.Kind;
import io.gatling.javaapi.core.ChainBuilder;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

import static io.gatling.javaapi.core.CoreDsl.doIf;
import static io.gatling.javaapi.core.CoreDsl.exec;
import static io.gatling.javaapi.core.CoreDsl.foreach;
import static io.gatling.javaapi.core.CoreDsl.pause;
import static io.gatling.javaapi.core.CoreDsl.StringBody;
import static io.gatling.javaapi.http.HttpDsl.http;

/**
 * The app's screens as call bundles (one flow = one screen visit). Evidence per flow (iOS file and
 * function, or "server-aligned") is in docs/loadtest/user-behavior-model.md under the same flow name.
 */
final class Flows {

    static final String APP_OPEN = "app-open";
    static final String LOUNGE_SCROLL = "lounge-scroll";
    static final String POST_DETAIL = "post-detail";
    static final String PROFILE = "profile";
    static final String APPLY = "apply";
    static final String ALERTS = "alerts";
    static final String HOST_ALERTS = "host-alerts-approve";
    static final String CREATE_PARTY_POST = "create-party-post";
    static final String CHAT = "chat";
    static final String MY_PAGE = "my-page";

    private Flows() {
    }

    /**
     * Runs the flow unless the session reached its cap, which ends the session first. A flow that
     * already started runs to its end, so a session overruns the cap by at most one flow.
     */
    static ChainBuilder flow(String name, ChainBuilder body) {
        return exec(endIfCapped())
                .exec(session -> LoadTestContext.get().startFlow(session, name))
                .exec(body)
                .exec(session -> LoadTestContext.get().endFlow(session));
    }

    /**
     * Past the cap the session returns its account and stops at once; skipping only the flows would
     * leave it idling through the pauses between them while it still holds the account, and the
     * pool size formula counts on the account coming back at the cap.
     */
    static ChainBuilder endIfCapped() {
        return doIf(session -> !LoadTestContext.get().withinCap(session)).then(
                        exec(session -> LoadTestContext.get().endSession(session).set(Keys.CAPPED, true)))
                .exitHereIf(session -> session.contains(Keys.CAPPED));
    }

    /** The pause between two screens; checks the cap before it so an ended session does not idle. */
    static ChainBuilder between() {
        return exec(endIfCapped(), screenThink());
    }

    static ChainBuilder maybe(double probability, ChainBuilder chain) {
        return doIf(session -> ThreadLocalRandom.current().nextDouble() < probability).then(chain);
    }

    static ChainBuilder think(Duration min, Duration max) {
        return pause(min, max);
    }

    static ChainBuilder screenThink() {
        return think(BehaviorModel.SCREEN_THINK_MIN, BehaviorModel.SCREEN_THINK_MAX);
    }

    /** Splash prewarm, main screen chat badge, lounge nearest party, then the first page with cards. */
    static ChainBuilder appOpen() {
        return flow(APP_OPEN, exec(
                Api.call(Catalog.GET_POSTS, http(Catalog.GET_POSTS.name()).get(Api.V1 + "/posts?page=0&size=1")),
                Api.call(Catalog.MY_PARTIES, http(Catalog.MY_PARTIES.name()).get(Api.V1 + "/users/me/parties")),
                Api.call(Catalog.MY_PARTIES, http(Catalog.MY_PARTIES.name()).get(Api.V1 + "/users/me/parties")),
                loungePage(true)));
    }

    /** One list page and its card images, as {@code PostsViewModel} loads it. */
    static ChainBuilder loungePage(boolean firstPage) {
        ChainBuilder request = Api.callWithBody(Catalog.GET_POSTS, http(Catalog.GET_POSTS.name())
                .get(session -> Api.V1 + "/posts?page=" + session.getInt(Keys.LIST_PAGE)
                        + "&size=" + BehaviorModel.PAGE_SIZE + "&sort=createdAt,DESC"));
        return exec(session -> firstPage ? session.set(Keys.LIST_PAGE, 0).set(Keys.LIST_ITEMS, List.of()) : session)
                .exec(firstPage ? Api.retriedAndHedged(request) : request)
                .exec(Targets::absorbListPage)
                .exec(cardImages());
    }

    /** {@code PostsViewModel.loadCardBacks}: thumbnails of uncached posts and authors' avatars. */
    static ChainBuilder cardImages() {
        return exec(Par.batch(Catalog.POST_THUMB_PAR, "/posts/img/thumbnail/par/download", Targets::uncachedThumbs))
                .exec(Par.batch(Catalog.PROFILE_THUMB_PAR, "/users/img/profile/thumbnail/par/download",
                        Targets::uncachedAvatars));
    }

    static ChainBuilder scroll() {
        return flow(LOUNGE_SCROLL, exec(screenThink(), loungePage(false)));
    }

    /** {@code PostDetailView.onAppear}: post, original image, author. */
    static ChainBuilder detailCalls() {
        return exec(Targets::pickPost)
                .doIf(session -> session.contains(Keys.TARGET_POST)).then(
                        Api.callWithBody(Catalog.GET_POST, http(Catalog.GET_POST.name())
                                        .get(Api.path("/posts/%s", Keys.TARGET_POST, Kind.POST)))
                                .exec(Targets::absorbDetail)
                                .exec(Par.single(Catalog.POST_ORIGINAL_PAR,
                                        Api.path("/posts/%s/img/original/par/download", Keys.TARGET_POST, Kind.POST)))
                                .doIf(session -> session.contains(Keys.TARGET_USER)).then(authorInfo()));
    }

    static ChainBuilder postDetail() {
        return flow(POST_DETAIL, exec(detailCalls(),
                think(BehaviorModel.READ_THINK_MIN, BehaviorModel.READ_THINK_MAX)));
    }

    private static ChainBuilder authorInfo() {
        return Api.callWithBody(Catalog.BASIC_INFO, http(Catalog.BASIC_INFO.name())
                        .get(Api.path("/users/%s/basic-info", Keys.TARGET_USER, Kind.USER)))
                .exec(Targets::absorbAuthorImage)
                .exec(Par.batch(Catalog.PROFILE_THUMB_PAR, "/users/img/profile/thumbnail/par/download",
                        Targets::uncachedTargetAvatar));
    }

    /** UserProfile screen opened from a post's author: info, avatar, their posts and thumbnails. */
    static ChainBuilder profile() {
        return doIf(session -> session.contains(Keys.TARGET_USER)).then(flow(PROFILE, exec(
                authorInfo(),
                Api.callWithBody(Catalog.GET_POSTS_BY_AUTHOR, http(Catalog.GET_POSTS_BY_AUTHOR.name())
                        .get(Api.path("/posts/author/%s", Keys.TARGET_USER, Kind.USER))),
                exec(Targets::absorbAuthorPosts),
                Par.batch(Catalog.POST_THUMB_PAR, "/posts/img/thumbnail/par/download", Targets::uncachedThumbs))));
    }

    /** Detail, the apply form, then the apply (server-aligned: party-first join request). */
    static ChainBuilder apply() {
        return flow(APPLY, exec(
                detailCalls(),
                think(BehaviorModel.APPLY_FORM_MIN, BehaviorModel.APPLY_FORM_MAX),
                doIf(Targets::canApply).then(Api.call(Catalog.APPLY, http(Catalog.APPLY.name())
                        .post(Api.path("/parties/%s/join-requests", Keys.TARGET_PARTY, Kind.PARTY))
                        .body(StringBody("{\"applicationNote\":\"loadtest apply\"}")).asJson()))));
    }

    /** {@code AlertScreen}: three sections, sent-post fan-out, row images, tab read marks. */
    static ChainBuilder alerts(boolean host) {
        ChainBuilder sections = exec(
                Api.call(Catalog.NOTICES, http(Catalog.NOTICES.name()).get(Api.V1 + "/notification-center/notices")),
                Api.callWithBody(Catalog.RECEIVED, http(Catalog.RECEIVED.name())
                        .get(Api.V1 + "/notification-center/received-applications")),
                exec(Targets::absorbReceived),
                Api.callWithBody(Catalog.SENT, http(Catalog.SENT.name())
                        .get(Api.V1 + "/notification-center/sent-applications")),
                exec(Targets::absorbSent),
                Api.call(Catalog.NOTICES_READ, http(Catalog.NOTICES_READ.name())
                        .post(Api.V1 + "/notification-center/notices/read")));
        ChainBuilder fanOut = foreach(session -> session.getList(Keys.FANOUT_POSTS), Keys.FANOUT_POST).on(
                Api.call(Catalog.GET_POST, http(Catalog.GET_POST.name())
                        .get(Api.path("/posts/%s", Keys.FANOUT_POST, Kind.POST))),
                Par.batch(Catalog.POST_THUMB_PAR, "/posts/img/thumbnail/par/download", Targets::fanoutThumb));
        ChainBuilder tab = host ? hostTab() : exec(Api.call(Catalog.SENT_READ, http(Catalog.SENT_READ.name())
                .post(Api.V1 + "/notification-center/sent-applications/read")));
        return flow(host ? HOST_ALERTS : ALERTS, exec(sections, fanOut, screenThink(), tab));
    }

    /** Recruitment tab: mark read, then approve one pending applicant (PartyViewModel.processJoinAction). */
    private static ChainBuilder hostTab() {
        return exec(Api.call(Catalog.RECEIVED_READ, http(Catalog.RECEIVED_READ.name())
                        .post(Api.V1 + "/notification-center/received-applications/read")))
                .exec(Targets::pickApplicant)
                .doIf(session -> session.contains(Keys.TARGET_APPLICANT)).then(
                        Api.call(Catalog.APPROVE, http(Catalog.APPROVE.name()).post(Targets::approvePath)));
    }

    /** Write screen, then party and post (server-aligned: party first, then its one post). */
    static ChainBuilder createPartyPost() {
        return flow(CREATE_PARTY_POST, exec(
                think(BehaviorModel.WRITE_FORM_MIN, BehaviorModel.WRITE_FORM_MAX),
                Api.callWithBody(Catalog.CREATE_PARTY, http(Catalog.CREATE_PARTY.name())
                        .post(Api.V1 + "/parties").body(StringBody(Targets::newPartyBody)).asJson()),
                exec(Targets::absorbCreatedParty),
                doIf(session -> session.contains(Keys.CREATED_PARTY)).then(
                        Api.callWithBody(Catalog.CREATE_POST, http(Catalog.CREATE_POST.name())
                                .post(Api.V1 + "/posts").body(StringBody(Targets::newPostBody)).asJson()),
                        exec(Targets::absorbCreatedPost)),
                Api.call(Catalog.MY_PARTIES, http(Catalog.MY_PARTIES.name()).get(Api.V1 + "/users/me/parties")),
                loungePage(true)));
    }

    /** Chat tab list, a room (history, STOMP, read mark, messages), back to the list. */
    static ChainBuilder chat() {
        return flow(CHAT, exec(
                Api.callWithBody(Catalog.MY_PARTIES, http(Catalog.MY_PARTIES.name()).get(Api.V1 + "/users/me/parties")),
                exec(Targets::pickRoom),
                doIf(session -> session.contains(Keys.TARGET_ROOM)).then(
                        Api.call(Catalog.CHAT_MESSAGES, http(Catalog.CHAT_MESSAGES.name())
                                .get(session -> Api.path("/chat/rooms/%s/messages", Keys.TARGET_ROOM, Kind.ROOM)
                                        .apply(session) + "?size=" + BehaviorModel.CHAT_PAGE_SIZE)),
                        Stomp.roomSession(),
                        Api.call(Catalog.MY_PARTIES, http(Catalog.MY_PARTIES.name())
                                .get(Api.V1 + "/users/me/parties")))));
    }

    /** My page: own basic info, sometimes the own-posts list. */
    static ChainBuilder myPage() {
        return flow(MY_PAGE, exec(
                exec(Targets::targetSelf),
                Api.call(Catalog.BASIC_INFO, http(Catalog.BASIC_INFO.name())
                        .get(Api.path("/users/%s/basic-info", Keys.TARGET_USER, Kind.USER))),
                maybe(BehaviorModel.MY_POSTS_PROBABILITY, Api.call(Catalog.GET_POSTS_BY_AUTHOR,
                        http(Catalog.GET_POSTS_BY_AUTHOR.name())
                                .get(Api.path("/posts/author/%s", Keys.TARGET_USER, Kind.USER))))));
    }
}
