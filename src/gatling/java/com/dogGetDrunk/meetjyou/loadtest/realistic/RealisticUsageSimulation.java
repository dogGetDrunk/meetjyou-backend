package com.dogGetDrunk.meetjyou.loadtest.realistic;

import com.dogGetDrunk.meetjyou.loadtest.realistic.LoadTestConfig.TokenMode;
import com.dogGetDrunk.meetjyou.loadtest.realistic.model.Account;
import com.dogGetDrunk.meetjyou.loadtest.realistic.model.AccountFile;
import com.dogGetDrunk.meetjyou.loadtest.realistic.model.FakeDataGuard;
import com.dogGetDrunk.meetjyou.loadtest.realistic.model.FixtureManifest;
import io.gatling.javaapi.core.ChainBuilder;
import io.gatling.javaapi.core.ScenarioBuilder;
import io.gatling.javaapi.core.Simulation;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

import static io.gatling.javaapi.core.CoreDsl.constantUsersPerSec;
import static io.gatling.javaapi.core.CoreDsl.exec;
import static io.gatling.javaapi.core.CoreDsl.percent;
import static io.gatling.javaapi.core.CoreDsl.randomSwitch;
import static io.gatling.javaapi.core.CoreDsl.repeat;
import static io.gatling.javaapi.core.CoreDsl.scenario;
import static io.gatling.javaapi.http.HttpDsl.http;

/**
 * One load stage of the realistic usage model: app sessions arrive at {@code RATE} per second for
 * warmup + hold; each session takes a fake account, opens the app and runs one user type's screens.
 * The stage runner (scripts/loadtest/run-stages.sh) runs this once per stage and judges the result.
 *
 * <p>{@code ./gradlew gatlingRun --simulation com.dogGetDrunk.meetjyou.loadtest.realistic.RealisticUsageSimulation
 * -DRATE=0.2 -DACCOUNT_FILE=... -DFIXTURE_FILE=...}; every setting is in {@link LoadTestConfig}.
 */
public class RealisticUsageSimulation extends Simulation {

    /** Tokens must outlive the stage plus this margin; production tokens are never refreshed mid-run. */
    private static final Duration TOKEN_MARGIN = Duration.ofMinutes(5);
    private static final Duration END_MARGIN = Duration.ofMinutes(1);

    private final LoadTestConfig config = LoadTestConfig.fromSystemProperties();
    private final LoadTestContext context;

    {
        List<Account> accounts = loadAccounts();
        FixtureManifest fixture = FixtureManifest.read(config.fixtureFile());
        context = new LoadTestContext(config, accounts, new FakeDataGuard(fakeUsers(accounts), fixture), fixture);
        LoadTestContext.install(context);

        Duration injection = config.warmup().plus(config.hold());
        setUp(session().injectOpen(constantUsersPerSec(config.rate()).during(injection)))
                .protocols(http.baseUrl(config.baseUrl()).wsBaseUrl(config.wsBaseUrl()).acceptHeader("application/json"))
                .maxDuration(injection.plus(config.sessionCap()).plus(END_MARGIN));
    }

    @Override
    public void before() {
        context.startClock();
    }

    @Override
    public void after() {
        context.writeResult(false);
    }

    private ScenarioBuilder session() {
        return scenario("realistic app session")
                .exec(s -> LoadTestContext.get().startSession(s))
                .exitHereIf(s -> s.contains(Keys.NO_ACCOUNT))
                .exec(Flows.appOpen())
                .exec(randomSwitch().on(
                        percent(BehaviorModel.BROWSER_PERCENT).then(browser()),
                        percent(BehaviorModel.APPLICANT_PERCENT).then(applicant()),
                        percent(BehaviorModel.HOST_PERCENT).then(host()),
                        percent(BehaviorModel.CHATTER_PERCENT).then(chatter())))
                .exec(s -> LoadTestContext.get().endSession(s));
    }

    private static ChainBuilder browser() {
        return exec(
                Flows.maybe(BehaviorModel.BROWSER_SCROLL_PROBABILITY,
                        repeat(s -> between(BehaviorModel.SCROLL_PAGES_MIN, BehaviorModel.SCROLL_PAGES_MAX)).on(Flows.scroll())),
                repeat(s -> between(BehaviorModel.DETAILS_MIN, BehaviorModel.DETAILS_MAX)).on(
                        Flows.screenThink(),
                        Flows.postDetail(),
                        Flows.maybe(BehaviorModel.PROFILE_PROBABILITY, exec(Flows.screenThink(), Flows.profile()))),
                Flows.maybe(BehaviorModel.BROWSER_ALERTS_PROBABILITY, exec(Flows.screenThink(), Flows.alerts(false))),
                Flows.maybe(BehaviorModel.MY_PAGE_PROBABILITY, exec(Flows.screenThink(), Flows.myPage())));
    }

    private static ChainBuilder applicant() {
        return exec(
                Flows.screenThink(),
                Flows.apply(),
                Flows.maybe(BehaviorModel.APPLICANT_ALERTS_PROBABILITY, exec(Flows.screenThink(), Flows.alerts(false))));
    }

    private static ChainBuilder host() {
        return exec(
                Flows.screenThink(),
                Flows.alerts(true),
                Flows.maybe(BehaviorModel.HOST_CREATE_PROBABILITY, exec(Flows.screenThink(), Flows.createPartyPost())));
    }

    private static ChainBuilder chatter() {
        return exec(
                Flows.screenThink(),
                Flows.chat(),
                Flows.maybe(BehaviorModel.CHATTER_ALERTS_PROBABILITY, exec(Flows.screenThink(), Flows.alerts(false))));
    }

    private static int between(int min, int max) {
        return ThreadLocalRandom.current().nextInt(min, max + 1);
    }

    /** Dev mode refreshes every token locally; both modes then check expiry against the whole stage. */
    private List<Account> loadAccounts() {
        List<Account> accounts = AccountFile.read(config.accountFile());
        if (config.tokenMode() == TokenMode.DEV) {
            SetupClient client = new SetupClient(config.baseUrl());
            accounts = accounts.stream().map(account -> client.devToken(account.userUuid())).toList();
        }
        Duration stage = config.warmup().plus(config.hold()).plus(config.sessionCap()).plus(TOKEN_MARGIN);
        AccountFile.requireValidUntil(accounts, Instant.now().plus(stage));
        return accounts;
    }

    private Set<String> fakeUsers(List<Account> accounts) {
        Set<String> users = new HashSet<>();
        accounts.forEach(account -> users.add(account.userUuid()));
        config.fakeAuthorsFile().ifPresent(file -> users.addAll(readFakeAuthors(file)));
        return users;
    }

    /** One uuid per line, {@code #} starts a comment. */
    static List<String> readFakeAuthors(Path file) {
        try {
            return Files.readAllLines(file).stream()
                    .map(String::strip)
                    .filter(line -> !line.isEmpty() && !line.startsWith("#"))
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
