package com.dogGetDrunk.meetjyou.loadtest.realistic;

import com.dogGetDrunk.meetjyou.loadtest.realistic.model.Account;
import com.dogGetDrunk.meetjyou.loadtest.realistic.model.AccountFile;
import com.dogGetDrunk.meetjyou.loadtest.realistic.model.FixtureManifest;
import com.dogGetDrunk.meetjyou.loadtest.realistic.model.FixtureManifest.FixtureParty;
import com.dogGetDrunk.meetjyou.loadtest.realistic.model.FixtureManifest.RingApplication;
import com.fasterxml.jackson.databind.JsonNode;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Prepares the fake data a stage acts on, outside the measured load (run by {@code ./gradlew
 * loadtestFixture}). Each account hosts one party with its post and chat room and joins the next
 * account's party (applied and approved), so every session has a room to chat in. In dev mode it
 * first registers the accounts through the local dev API and writes the account file.
 *
 * <p>Settings (system properties): {@code BASE_URL}, {@code TOKEN_MODE} ({@code dev} | {@code file}),
 * {@code ACCOUNT_FILE}, {@code FIXTURE_FILE}, and in dev mode {@code ACCOUNT_COUNT}.
 */
public final class FixturePreparer {

    private static final Duration ITINERARY_START = Duration.ofDays(30);
    private static final Duration ITINERARY_LENGTH = Duration.ofDays(3);
    private static final Duration TOKEN_MARGIN = Duration.ofMinutes(10);
    private static final int PARTY_CAPACITY = 10;
    private static final int NICKNAME_LENGTH = 8;
    private static final int RUN_ID_LENGTH = 6;
    private static final int RADIX = 36;

    private final SetupClient client;
    // Low-order digits of the clock: unique per run, so nicknames (unique on the server) never collide.
    private final String runId = lastChars(Long.toString(System.currentTimeMillis(), RADIX), RUN_ID_LENGTH);

    private FixturePreparer(String baseUrl) {
        this.client = new SetupClient(baseUrl);
    }

    public static void main(String[] args) {
        String baseUrl = System.getProperty("BASE_URL", "http://localhost:8080");
        Path accountFile = Path.of(LoadTestConfig.required("ACCOUNT_FILE"));
        Path fixtureFile = Path.of(LoadTestConfig.required("FIXTURE_FILE"));
        boolean dev = "dev".equalsIgnoreCase(System.getProperty("TOKEN_MODE", "file"));
        FixturePreparer preparer = new FixturePreparer(baseUrl);

        List<Account> accounts = dev
                ? preparer.register(Integer.parseInt(LoadTestConfig.required("ACCOUNT_COUNT")))
                : AccountFile.read(accountFile);
        if (dev) {
            AccountFile.write(accountFile, accounts);
        }
        AccountFile.requireValidUntil(accounts, Instant.now().plus(TOKEN_MARGIN));
        FixtureManifest manifest = preparer.prepare(accounts);
        manifest.write(fixtureFile);
        preparer.verify(accounts, manifest);
        System.out.printf("Prepared %d parties for %d accounts (run %s) -> %s%n",
                manifest.parties().size(), accounts.size(), preparer.runId, fixtureFile);
    }

    private List<Account> register(int count) {
        List<Account> accounts = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            String nickname = lastChars("l" + runId + Integer.toString(i, RADIX), NICKNAME_LENGTH);
            Account account = client.register("loadtest-%s-%d@local.test".formatted(runId, i), nickname);
            completeProfile(account, nickname);
            accounts.add(account);
        }
        return accounts;
    }

    /**
     * The dev register API skips the preferences a real sign-up requires, and without them every
     * profile read of the account is a 404. Same arbitrary values the production load-test token
     * path fills in (LoadTestTokenService).
     */
    private void completeProfile(Account account, String nickname) {
        client.put("/api/v1/users/me", account.accessToken(), Json.write(Map.of(
                "nickname", nickname,
                "gender", "O",
                "age", "TWENTY",
                "personalities", List.of("INTROVERTED"),
                "travelStyles", List.of(),
                "diet", List.of(),
                "etc", List.of())));
    }

    private static String lastChars(String value, int length) {
        return value.substring(Math.max(0, value.length() - length));
    }

    private FixtureManifest prepare(List<Account> accounts) {
        List<FixtureParty> created = new ArrayList<>();
        accounts.forEach(account -> created.add(createPartyAndPost(account)));
        List<List<String>> members = new ArrayList<>();
        accounts.forEach(account -> members.add(new ArrayList<>()));
        for (RingApplication application : FixtureManifest.ring(accounts.size())) {
            Account applicant = accounts.get(application.applicant());
            Account host = accounts.get(application.host());
            String party = created.get(application.host()).partyUuid();
            client.post("/api/v1/parties/" + party + "/join-requests", applicant.accessToken(),
                    Json.write(Map.of("applicationNote", "loadtest fixture")));
            client.post("/api/v1/parties/" + party + "/join-requests/" + applicant.userUuid() + "/approve",
                    host.accessToken(), null);
            members.get(application.host()).add(applicant.userUuid());
        }
        List<FixtureParty> parties = new ArrayList<>();
        for (int i = 0; i < created.size(); i++) {
            FixtureParty party = created.get(i);
            parties.add(new FixtureParty(party.partyUuid(), party.postUuid(), party.roomUuid(), party.hostUuid(), members.get(i)));
        }
        return new FixtureManifest(runId, parties);
    }

    private FixtureParty createPartyAndPost(Account account) {
        Instant start = Instant.now().plus(ITINERARY_START);
        JsonNode party = client.post("/api/v1/parties", account.accessToken(), Json.write(Map.of(
                "name", "LTF" + UUID.randomUUID().toString().substring(0, RUN_ID_LENGTH),
                "capacity", PARTY_CAPACITY,
                "itinStart", start.toString(),
                "itinFinish", start.plus(ITINERARY_LENGTH).toString(),
                "location", "제주")));
        String partyUuid = Json.text(party, "uuid");
        JsonNode post = client.post("/api/v1/posts", account.accessToken(), Json.write(Map.of(
                "partyUuid", partyUuid,
                "title", "LT 픽스처 " + runId,
                "content", "loadtest fixture post",
                "isInstant", false)));
        return new FixtureParty(partyUuid, Json.text(post, "uuid"), Json.text(party.path("chatRoom"), "uuid"),
                account.userUuid(), List.of());
    }

    /** Checks on the server, not only in the manifest, that each account hosts one fixture party and joined one. */
    private void verify(List<Account> accounts, FixtureManifest manifest) {
        int expectedMemberships = accounts.size() > 1 ? 1 : 0;
        for (Account account : accounts) {
            List<String> mine = manifest.partiesOf(account.userUuid()).stream().map(FixtureParty::partyUuid).toList();
            long hosted = 0;
            long joined = 0;
            for (JsonNode row : Json.rows(client.get("/api/v1/users/me/parties?size=50", account.accessToken()), "content")) {
                if (mine.contains(Json.text(row, "partyUuid"))) {
                    hosted += "HOST".equals(Json.text(row, "role")) ? 1 : 0;
                    joined += "HOST".equals(Json.text(row, "role")) ? 0 : 1;
                }
            }
            if (hosted != 1 || joined != expectedMemberships) {
                throw new IllegalStateException("account %s: hosts %d and joined %d fixture parties on the server"
                        .formatted(account.userUuid(), hosted, joined));
            }
        }
        System.out.printf("Verified on the server: every account hosts 1 and joined %d fixture party%n", expectedMemberships);
    }
}
