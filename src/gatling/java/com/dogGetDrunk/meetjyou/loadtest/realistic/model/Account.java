package com.dogGetDrunk.meetjyou.loadtest.realistic.model;

import java.time.Instant;

/** One fake account of the account file: who the session acts as and until when its token works. */
public record Account(String userUuid, String accessToken, Instant expiresAt) {
}
