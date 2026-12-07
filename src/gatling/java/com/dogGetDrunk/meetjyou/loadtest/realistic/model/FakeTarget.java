package com.dogGetDrunk.meetjyou.loadtest.realistic.model;

/**
 * A uuid the scenario may put into a request path. Only {@link FakeDataGuard} creates one, so a flow
 * cannot open a real user's post or apply to a real party by passing a uuid taken from a list
 * response straight into a path: opening a post counts a view and an apply writes to the party.
 */
public final class FakeTarget {

    public enum Kind {
        USER,
        POST,
        PARTY,
        ROOM,
    }

    private final Kind kind;
    private final String uuid;

    FakeTarget(Kind kind, String uuid) {
        this.kind = kind;
        this.uuid = uuid;
    }

    public Kind kind() {
        return kind;
    }

    public String uuid() {
        return uuid;
    }

    /** The uuid, after checking it is the kind the path needs. */
    public String uuidOf(Kind expected) {
        if (kind != expected) {
            throw new IllegalArgumentException("path needs a %s target, got %s".formatted(expected, kind));
        }
        return uuid;
    }

    @Override
    public String toString() {
        return kind + ":" + uuid;
    }
}
