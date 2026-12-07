package com.dogGetDrunk.meetjyou.loadtest.realistic.model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AccountFileTest {

    private static final String UUID_A = "3f1c2b6e-0000-4000-8000-000000000001";
    private static final String EXPIRY = "2026-12-08T10:15:00Z";

    @Test
    void parsesAccountsAndSkipsBlankLines() {
        List<Account> accounts = AccountFile.parse(List.of(AccountFile.HEADER, UUID_A + ",tok," + EXPIRY, ""));

        assertEquals(List.of(new Account(UUID_A, "tok", Instant.parse(EXPIRY))), accounts);
    }

    @Test
    void rejectsMissingHeaderMissingColumnBadUuidAndBadInstant() {
        assertThrows(IllegalArgumentException.class, () -> AccountFile.parse(List.of(UUID_A + ",tok," + EXPIRY)));
        assertThrows(IllegalArgumentException.class, () -> AccountFile.parse(List.of(AccountFile.HEADER, UUID_A + ",tok")));
        assertThrows(IllegalArgumentException.class, () -> AccountFile.parse(List.of(AccountFile.HEADER, "nope,tok," + EXPIRY)));
        assertThrows(IllegalArgumentException.class, () -> AccountFile.parse(List.of(AccountFile.HEADER, UUID_A + ",tok,tomorrow")));
        assertThrows(IllegalArgumentException.class, () -> AccountFile.parse(List.of(AccountFile.HEADER, UUID_A + ",," + EXPIRY)));
        assertThrows(IllegalArgumentException.class, () -> AccountFile.parse(List.of(AccountFile.HEADER)));
    }

    @Test
    void expiryGuardAcceptsATokenExpiringExactlyAtTheRequiredInstant() {
        Instant required = Instant.parse(EXPIRY);
        List<Account> exact = List.of(new Account(UUID_A, "tok", required));
        List<Account> early = List.of(new Account(UUID_A, "tok", required.minusMillis(1)));

        assertDoesNotThrow(() -> AccountFile.requireValidUntil(exact, required));
        assertThrows(IllegalStateException.class, () -> AccountFile.requireValidUntil(early, required));
    }

    @Test
    void writtenFileReadsBack(@TempDir Path dir) {
        Path file = dir.resolve("accounts.csv");
        List<Account> accounts = List.of(new Account(UUID_A, "tok", Instant.parse(EXPIRY)));

        AccountFile.write(file, accounts);

        assertEquals(accounts, AccountFile.read(file));
    }

    @Test
    void poolLendsEachAccountOnceAndCountsStarvedSessions() {
        AccountPool pool = new AccountPool(List.of(new Account(UUID_A, "tok", Instant.parse(EXPIRY))));

        Account lent = pool.take().orElseThrow();
        assertEquals(true, pool.take().isEmpty());
        pool.release(lent);

        assertEquals(lent, pool.take().orElseThrow());
        assertEquals(1, pool.starved());
    }
}
