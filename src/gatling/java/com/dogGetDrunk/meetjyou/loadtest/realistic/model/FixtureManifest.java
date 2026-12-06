package com.dogGetDrunk.meetjyou.loadtest.realistic.model;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The fake parties prepared before a stage: each account hosts one party (with its post and chat
 * room) and is a member of the next account's party, so every session has rooms to chat in and
 * posts to open that belong to fake accounts only.
 */
public record FixtureManifest(String runId, List<FixtureParty> parties) {

    private static final ObjectMapper MAPPER = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);

    public FixtureManifest {
        parties = List.copyOf(parties);
    }

    public record FixtureParty(
            String partyUuid,
            String postUuid,
            String roomUuid,
            String hostUuid,
            List<String> memberUuids) {

        public FixtureParty {
            memberUuids = List.copyOf(memberUuids);
        }
    }

    /** One application of the ring: account {@code applicant} applies to the party of {@code host}. */
    public record RingApplication(int applicant, int host) {
    }

    /**
     * Account i applies to the party of account i + 1 (the last to the first). A single account has
     * no other party to join, so it gets no member room.
     */
    public static List<RingApplication> ring(int accounts) {
        List<RingApplication> applications = new ArrayList<>();
        if (accounts < 2) {
            return applications;
        }
        for (int i = 0; i < accounts; i++) {
            applications.add(new RingApplication(i, (i + 1) % accounts));
        }
        return applications;
    }

    /** Rooms the user is in, as host or member. */
    public List<FixtureParty> partiesOf(String userUuid) {
        return parties.stream()
                .filter(party -> party.hostUuid().equals(userUuid) || party.memberUuids().contains(userUuid))
                .toList();
    }

    public Optional<FixtureParty> hostedBy(String userUuid) {
        return parties.stream().filter(party -> party.hostUuid().equals(userUuid)).findFirst();
    }

    public static FixtureManifest read(Path file) {
        try {
            return MAPPER.readValue(file.toFile(), FixtureManifest.class);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public void write(Path file) {
        try {
            Files.createDirectories(file.toAbsolutePath().getParent());
            MAPPER.writeValue(file.toFile(), this);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
