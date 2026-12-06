package com.dogGetDrunk.meetjyou.loadtest.realistic.model;

import com.dogGetDrunk.meetjyou.loadtest.realistic.model.FixtureManifest.FixtureParty;
import com.dogGetDrunk.meetjyou.loadtest.realistic.model.FixtureManifest.RingApplication;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FixtureManifestTest {

    @Test
    void singleAccountHasNoPartyToJoin() {
        assertEquals(List.of(), FixtureManifest.ring(1));
        assertEquals(List.of(), FixtureManifest.ring(0));
    }

    @Test
    void ringMakesEveryAccountAMemberOfExactlyOneOtherParty() {
        assertEquals(List.of(new RingApplication(0, 1), new RingApplication(1, 0)), FixtureManifest.ring(2));
        assertEquals(List.of(new RingApplication(0, 1), new RingApplication(1, 2), new RingApplication(2, 0)),
                FixtureManifest.ring(3));
    }

    @Test
    void roundTripsAndFindsRoomsOfAUser(@TempDir Path dir) {
        Path file = dir.resolve("fixture.json");
        FixtureManifest manifest = new FixtureManifest("run-1", List.of(
                new FixtureParty("p1", "post1", "room1", "u1", List.of("u2")),
                new FixtureParty("p2", "post2", "room2", "u2", List.of("u1"))));

        manifest.write(file);
        FixtureManifest read = FixtureManifest.read(file);

        assertEquals(manifest, read);
        assertEquals(2, read.partiesOf("u1").size());
        assertEquals("p2", read.hostedBy("u2").orElseThrow().partyUuid());
        assertTrue(read.hostedBy("u3").isEmpty());
    }
}
