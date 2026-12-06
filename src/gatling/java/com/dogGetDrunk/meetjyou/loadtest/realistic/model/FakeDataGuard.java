package com.dogGetDrunk.meetjyou.loadtest.realistic.model;

import com.dogGetDrunk.meetjyou.loadtest.realistic.model.FakeTarget.Kind;

import java.util.Collection;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Decides which uuids the scenario may act on: only data owned by fake accounts.
 *
 * <p>Fake users are the account file's users plus an optional extra list (accounts that authored
 * seeded data but are not in the pool). A post or party is fake when its author is a fake user, when
 * it is in the fixture, or when a session created it. List endpoints cannot choose their rows, so
 * their responses may include real posts; this guard is what keeps those rows from being opened.
 */
public final class FakeDataGuard {

    private final Set<String> fakeUsers;
    private final Set<String> fakePosts = ConcurrentHashMap.newKeySet();
    private final Set<String> fakeParties = ConcurrentHashMap.newKeySet();
    private final Set<String> fakeRooms = ConcurrentHashMap.newKeySet();

    public FakeDataGuard(Collection<String> fakeUsers, FixtureManifest fixture) {
        this.fakeUsers = Set.copyOf(fakeUsers);
        fixture.parties().forEach(party -> registerCreated(party.partyUuid(), party.postUuid(), party.roomUuid()));
    }

    /** A list row is opened only when its author is a fake user; it is then remembered as fake. */
    public Optional<FakeTarget> listedPost(String postUuid, String partyUuid, String authorUuid) {
        if (postUuid == null || authorUuid == null || !fakeUsers.contains(authorUuid)) {
            return Optional.empty();
        }
        fakePosts.add(postUuid);
        if (partyUuid != null) {
            fakeParties.add(partyUuid);
        }
        return Optional.of(new FakeTarget(Kind.POST, postUuid));
    }

    public Optional<FakeTarget> post(String postUuid) {
        return known(fakePosts, Kind.POST, postUuid);
    }

    public Optional<FakeTarget> party(String partyUuid) {
        return known(fakeParties, Kind.PARTY, partyUuid);
    }

    public Optional<FakeTarget> room(String roomUuid) {
        return known(fakeRooms, Kind.ROOM, roomUuid);
    }

    public Optional<FakeTarget> user(String userUuid) {
        return known(fakeUsers, Kind.USER, userUuid);
    }

    /** Data a fake account just created is fake by ownership. */
    public void registerCreated(String partyUuid, String postUuid, String roomUuid) {
        if (partyUuid != null) {
            fakeParties.add(partyUuid);
        }
        if (postUuid != null) {
            fakePosts.add(postUuid);
        }
        if (roomUuid != null) {
            fakeRooms.add(roomUuid);
        }
    }

    private static Optional<FakeTarget> known(Set<String> set, Kind kind, String uuid) {
        if (uuid == null || !set.contains(uuid)) {
            return Optional.empty();
        }
        return Optional.of(new FakeTarget(kind, uuid));
    }
}
