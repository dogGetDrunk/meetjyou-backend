package com.dogGetDrunk.meetjyou.loadtest.realistic.model;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The account file: the only interface between the scenario and the tool that issues fake accounts.
 *
 * <p>Format (fixed in the measurement protocol): UTF-8 CSV, header {@code userUuid,accessToken,expiresAt},
 * one account per line, {@code expiresAt} an ISO-8601 instant. Tokens in the file are never refreshed
 * by the scenario in production, so a run checks up front that every token outlives the whole stage.
 */
public final class AccountFile {

    public static final String HEADER = "userUuid,accessToken,expiresAt";
    private static final String SEPARATOR = ",";
    private static final int COLUMNS = 3;

    private AccountFile() {
    }

    public static List<Account> read(Path file) {
        try {
            return parse(Files.readAllLines(file, StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static List<Account> parse(List<String> lines) {
        if (lines.isEmpty() || !HEADER.equals(lines.get(0).strip())) {
            throw new IllegalArgumentException("account file must start with the header " + HEADER);
        }
        List<Account> accounts = new ArrayList<>();
        for (int i = 1; i < lines.size(); i++) {
            String line = lines.get(i).strip();
            if (!line.isEmpty()) {
                accounts.add(parseLine(line, i + 1));
            }
        }
        if (accounts.isEmpty()) {
            throw new IllegalArgumentException("account file has no accounts");
        }
        return accounts;
    }

    public static void write(Path file, List<Account> accounts) {
        List<String> lines = new ArrayList<>();
        lines.add(HEADER);
        accounts.forEach(account -> lines.add(String.join(SEPARATOR,
                account.userUuid(), account.accessToken(), account.expiresAt().toString())));
        try {
            Files.createDirectories(file.toAbsolutePath().getParent());
            Files.write(file, lines, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Fails when a token expires before {@code requiredUntil}; expiring exactly then is accepted. */
    public static void requireValidUntil(List<Account> accounts, Instant requiredUntil) {
        List<String> expiring = accounts.stream()
                .filter(account -> account.expiresAt().isBefore(requiredUntil))
                .map(Account::userUuid)
                .toList();
        if (!expiring.isEmpty()) {
            throw new IllegalStateException("%d tokens expire before %s (first: %s); issue a new account file"
                    .formatted(expiring.size(), requiredUntil, expiring.get(0)));
        }
    }

    private static Account parseLine(String line, int lineNumber) {
        String[] columns = line.split(SEPARATOR, -1);
        if (columns.length != COLUMNS) {
            throw new IllegalArgumentException("line %d: expected %d columns, got %d"
                    .formatted(lineNumber, COLUMNS, columns.length));
        }
        try {
            UUID.fromString(columns[0]);
            if (columns[1].isBlank()) {
                throw new IllegalArgumentException("line %d: empty accessToken".formatted(lineNumber));
            }
            return new Account(columns[0], columns[1], Instant.parse(columns[2]));
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("line %d: expiresAt is not an ISO-8601 instant".formatted(lineNumber), e);
        }
    }
}
