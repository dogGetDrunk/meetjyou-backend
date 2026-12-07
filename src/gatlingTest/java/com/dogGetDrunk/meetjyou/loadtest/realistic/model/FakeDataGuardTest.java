package com.dogGetDrunk.meetjyou.loadtest.realistic.model;

import com.dogGetDrunk.meetjyou.loadtest.realistic.model.FakeTarget.Kind;
import com.dogGetDrunk.meetjyou.loadtest.realistic.model.FixtureManifest.FixtureParty;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FakeDataGuardTest {

    private static final String FAKE_USER = "fake-user";
    private static final String REAL_USER = "real-user";
    private static final FixtureManifest FIXTURE = new FixtureManifest("run", List.of(
            new FixtureParty("fixture-party", "fixture-post", "fixture-room", FAKE_USER, List.of())));

    private final FakeDataGuard guard = new FakeDataGuard(List.of(FAKE_USER), FIXTURE);

    @Test
    void listedPostOfARealAuthorIsNeverOpened() {
        assertTrue(guard.listedPost("real-post", "real-party", REAL_USER).isEmpty());
        assertTrue(guard.post("real-post").isEmpty());
        assertTrue(guard.party("real-party").isEmpty());
    }

    @Test
    void listedPostWithoutAuthorIsNeverOpened() {
        // A completed party whose host left has no author in the list response.
        assertTrue(guard.listedPost("orphan-post", "orphan-party", null).isEmpty());
    }

    @Test
    void listedPostOfAFakeAuthorIsKeptAndRemembered() {
        assertEquals("fake-post", guard.listedPost("fake-post", "fake-party", FAKE_USER).orElseThrow().uuid());
        assertTrue(guard.post("fake-post").isPresent());
        assertTrue(guard.party("fake-party").isPresent());
    }

    @Test
    void fixtureAndCreatedDataAreFake() {
        guard.registerCreated("new-party", "new-post", "new-room");

        assertTrue(guard.post("fixture-post").isPresent());
        assertTrue(guard.room("fixture-room").isPresent());
        assertTrue(guard.party("new-party").isPresent());
        assertTrue(guard.room("new-room").isPresent());
    }

    @Test
    void onlyFakeUsersAreTargets() {
        assertTrue(guard.user(FAKE_USER).isPresent());
        assertTrue(guard.user(REAL_USER).isEmpty());
    }

    @Test
    void emptyFakeSetPicksNothing() {
        FakeDataGuard empty = new FakeDataGuard(List.of(), new FixtureManifest("run", List.of()));

        assertTrue(empty.listedPost("p", "q", FAKE_USER).isEmpty());
        assertTrue(empty.user(FAKE_USER).isEmpty());
    }

    @Test
    void targetOfTheWrongKindCannotFillAPath() {
        Optional<FakeTarget> post = guard.post("fixture-post");

        assertThrows(IllegalArgumentException.class, () -> post.orElseThrow().uuidOf(Kind.PARTY));
        assertEquals("fixture-post", post.orElseThrow().uuidOf(Kind.POST));
    }
}
