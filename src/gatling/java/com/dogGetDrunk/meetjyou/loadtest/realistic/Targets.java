package com.dogGetDrunk.meetjyou.loadtest.realistic;

import com.dogGetDrunk.meetjyou.loadtest.realistic.Json.PostRow;
import com.dogGetDrunk.meetjyou.loadtest.realistic.model.FakeDataGuard;
import com.dogGetDrunk.meetjyou.loadtest.realistic.model.FakeTarget;
import com.dogGetDrunk.meetjyou.loadtest.realistic.model.FakeTarget.Kind;
import com.fasterxml.jackson.databind.JsonNode;
import io.gatling.javaapi.core.Session;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Reads response bodies into the session and picks what the next request acts on. Every uuid that
 * ends up in a path goes through {@link FakeDataGuard}; raw response fields only feed list rows and
 * PAR batches, which change no data.
 */
final class Targets {

    private static final Duration ITINERARY_START = Duration.ofDays(30);
    private static final Duration ITINERARY_LENGTH = Duration.ofDays(3);
    private static final int PARTY_CAPACITY = 10;
    private static final int NAME_SUFFIX_LENGTH = 6;
    private static final int RADIX = 36;

    private Targets() {
    }

    private static FakeDataGuard guard() {
        return LoadTestContext.get().guard();
    }

    private static String me(Session session) {
        return Api.account(session).userUuid();
    }

    private static JsonNode body(Session session) {
        return Api.lastFailed(session) ? Json.parse(null) : Json.parse(session.getString(Keys.BODY));
    }

    static Session absorbListPage(Session session) {
        List<PostRow> rows = Api.lastFailed(session) ? List.of() : Json.postRows(session.getString(Keys.BODY));
        List<PostRow> all = new ArrayList<>(session.<PostRow>getList(Keys.LIST_ITEMS));
        all.addAll(rows);
        return session.set(Keys.NEW_ITEMS, rows).set(Keys.LIST_ITEMS, all)
                .set(Keys.LIST_PAGE, session.getInt(Keys.LIST_PAGE) + 1).remove(Keys.BODY);
    }

    static Session absorbAuthorPosts(Session session) {
        List<PostRow> rows = Api.lastFailed(session) ? List.of() : Json.postRows(session.getString(Keys.BODY));
        return session.set(Keys.NEW_ITEMS, rows).remove(Keys.BODY);
    }

    /**
     * Thumbnails the app's image cache does not hold yet. A fake post has no image, so its load
     * fails and it is asked for again on every list load; another author's post is cached once
     * asked for (assumption: real posts have images).
     */
    static Session uncachedThumbs(Session session) {
        Set<String> cache = session.get(Keys.THUMB_CACHE);
        List<String> uuids = new ArrayList<>();
        for (PostRow row : session.<PostRow>getList(Keys.NEW_ITEMS)) {
            if (row.postUuid() != null && !cache.contains(row.postUuid())) {
                uuids.add(row.postUuid());
                if (row.authorUuid() == null || guard().user(row.authorUuid()).isEmpty()) {
                    cache.add(row.postUuid());
                }
            }
        }
        return session.set(Keys.PAR_UUIDS, uuids);
    }

    /** Avatars of visible authors that have a profile image and are not cached yet. */
    static Session uncachedAvatars(Session session) {
        Set<String> cache = session.get(Keys.PROFILE_CACHE);
        Set<String> uuids = new LinkedHashSet<>();
        for (PostRow row : session.<PostRow>getList(Keys.NEW_ITEMS)) {
            if (row.authorHasImage() && row.authorUuid() != null && cache.add(row.authorUuid())) {
                uuids.add(row.authorUuid());
            }
        }
        return session.set(Keys.PAR_UUIDS, List.copyOf(uuids));
    }

    static Session uncachedTargetAvatar(Session session) {
        Set<String> cache = session.get(Keys.PROFILE_CACHE);
        String user = ((FakeTarget) session.get(Keys.TARGET_USER)).uuidOf(Kind.USER);
        boolean ask = session.getBoolean(Keys.DETAIL_AUTHOR_IMAGE) && cache.add(user);
        return session.set(Keys.PAR_UUIDS, ask ? List.of(user) : List.of());
    }

    /** A fake post seen in the list, or else a fixture post; real list rows are never picked. */
    static Session pickPost(Session session) {
        List<FakeTarget> candidates = new ArrayList<>();
        for (PostRow row : session.<PostRow>getList(Keys.LIST_ITEMS)) {
            guard().listedPost(row.postUuid(), row.partyUuid(), row.authorUuid()).ifPresent(candidates::add);
        }
        if (candidates.isEmpty()) {
            LoadTestContext.get().fixture().parties()
                    .forEach(party -> guard().post(party.postUuid()).ifPresent(candidates::add));
        }
        Session cleared = session.remove(Keys.TARGET_POST).remove(Keys.TARGET_PARTY).remove(Keys.TARGET_USER);
        return candidates.isEmpty() ? cleared : cleared.set(Keys.TARGET_POST, random(candidates));
    }

    static Session absorbDetail(Session session) {
        JsonNode post = body(session);
        String author = Json.text(post, "authorUuid");
        Session next = set(session.remove(Keys.BODY), Keys.TARGET_PARTY, guard().party(Json.text(post, "partyUuid")));
        next = set(next, Keys.TARGET_USER, guard().user(author));
        boolean applied = post.path("myApplicationStatus").isTextual() || me(session).equals(author);
        return next.set(Keys.DETAIL_APPLIED, applied)
                .set(Keys.DETAIL_AUTHOR_IMAGE, post.path("author").path("hasProfileImage").asBoolean(false));
    }

    static Session absorbAuthorImage(Session session) {
        boolean image = body(session).path("hasProfileImage").asBoolean(false);
        return session.set(Keys.DETAIL_AUTHOR_IMAGE, image).remove(Keys.BODY);
    }

    static boolean canApply(Session session) {
        return session.contains(Keys.TARGET_PARTY) && !session.getBoolean(Keys.DETAIL_APPLIED);
    }

    static Session absorbReceived(Session session) {
        List<List<String>> rows = new ArrayList<>();
        Json.rows(body(session), "applications").forEach(row ->
                rows.add(List.of(String.valueOf(Json.text(row, "partyUuid")), String.valueOf(Json.text(row, "userUuid")))));
        return session.set(Keys.RECEIVED_ROWS, rows).remove(Keys.BODY);
    }

    /** {@code AlertVM.loadSentPosts}: one detail per distinct sent-application post (fake ones only). */
    static Session absorbSent(Session session) {
        Set<String> seen = new LinkedHashSet<>();
        List<FakeTarget> posts = new ArrayList<>();
        for (JsonNode row : Json.rows(body(session), "applications")) {
            String post = Json.text(row, "postUuid");
            if (post != null && seen.add(post) && posts.size() < BehaviorModel.ALERT_FANOUT_MAX) {
                guard().post(post).ifPresent(posts::add);
            }
        }
        return session.set(Keys.FANOUT_POSTS, posts).remove(Keys.BODY);
    }

    static Session fanoutThumb(Session session) {
        return session.set(Keys.PAR_UUIDS, List.of(((FakeTarget) session.get(Keys.FANOUT_POST)).uuidOf(Kind.POST)));
    }

    static Session pickApplicant(Session session) {
        Session cleared = session.remove(Keys.TARGET_APPLICANT).remove(Keys.TARGET_PARTY);
        for (List<String> row : session.<List<String>>getList(Keys.RECEIVED_ROWS)) {
            Optional<FakeTarget> party = guard().party(row.get(0));
            Optional<FakeTarget> applicant = guard().user(row.get(1));
            if (party.isPresent() && applicant.isPresent()) {
                return cleared.set(Keys.TARGET_PARTY, party.get()).set(Keys.TARGET_APPLICANT, applicant.get());
            }
        }
        return cleared;
    }

    static String approvePath(Session session) {
        String party = ((FakeTarget) session.get(Keys.TARGET_PARTY)).uuidOf(Kind.PARTY);
        String applicant = ((FakeTarget) session.get(Keys.TARGET_APPLICANT)).uuidOf(Kind.USER);
        return Api.V1 + "/parties/" + party + "/join-requests/" + applicant + "/approve";
    }

    static String newPartyBody(Session session) {
        Instant start = Instant.now().plus(ITINERARY_START);
        return Json.write(Map.of(
                "name", "LT" + randomSuffix(),
                "capacity", PARTY_CAPACITY,
                "itinStart", start.toString(),
                "itinFinish", start.plus(ITINERARY_LENGTH).toString(),
                "location", "제주"));
    }

    static Session absorbCreatedParty(Session session) {
        JsonNode party = body(session);
        String partyUuid = Json.text(party, "uuid");
        Session cleared = session.remove(Keys.BODY).remove(Keys.CREATED_PARTY);
        if (partyUuid == null) {
            return cleared;
        }
        guard().registerCreated(partyUuid, null, Json.text(party.path("chatRoom"), "uuid"));
        return set(cleared, Keys.CREATED_PARTY, guard().party(partyUuid));
    }

    static String newPostBody(Session session) {
        return Json.write(Map.of(
                "partyUuid", ((FakeTarget) session.get(Keys.CREATED_PARTY)).uuidOf(Kind.PARTY),
                "title", "LT 동행 " + randomSuffix(),
                "content", "loadtest post",
                "isInstant", false));
    }

    static Session absorbCreatedPost(Session session) {
        String post = Json.text(body(session), "uuid");
        if (post != null) {
            guard().registerCreated(null, post, null);
        }
        return session.remove(Keys.BODY);
    }

    /** A room of the chat list that belongs to fake data (fixture or created by a session). */
    static Session pickRoom(Session session) {
        List<FakeTarget> rooms = new ArrayList<>();
        Json.rows(body(session), "content").forEach(row -> guard().room(Json.text(row, "roomUuid")).ifPresent(rooms::add));
        Session cleared = session.remove(Keys.BODY).remove(Keys.TARGET_ROOM);
        return rooms.isEmpty() ? cleared : cleared.set(Keys.TARGET_ROOM, random(rooms));
    }

    static Session targetSelf(Session session) {
        return set(session, Keys.TARGET_USER, guard().user(me(session)));
    }

    private static Session set(Session session, String key, Optional<FakeTarget> target) {
        return target.map(value -> session.set(key, value)).orElseGet(() -> session.remove(key));
    }

    private static <T> T random(List<T> values) {
        return values.get(ThreadLocalRandom.current().nextInt(values.size()));
    }

    private static String randomSuffix() {
        String value = Long.toString(ThreadLocalRandom.current().nextLong(Long.MAX_VALUE), RADIX);
        return value.substring(0, Math.min(NAME_SUFFIX_LENGTH, value.length()));
    }
}
