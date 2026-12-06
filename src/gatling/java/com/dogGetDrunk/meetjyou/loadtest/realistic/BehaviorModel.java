package com.dogGetDrunk.meetjyou.loadtest.realistic;

import java.time.Duration;

/**
 * Numbers of the user behavior model. Every value here is also in
 * docs/loadtest/user-behavior-model.md with whether it comes from the app (확인) or is assumed (가정);
 * the service has no real traffic yet, so the user-type mix and think times are assumptions.
 */
final class BehaviorModel {

    // User-type mix of sessions, in percent.
    static final double BROWSER_PERCENT = 55.0;
    static final double APPLICANT_PERCENT = 15.0;
    static final double HOST_PERCENT = 10.0;
    static final double CHATTER_PERCENT = 20.0;

    // Browser session.
    static final double BROWSER_SCROLL_PROBABILITY = 0.6;
    static final int SCROLL_PAGES_MIN = 1;
    static final int SCROLL_PAGES_MAX = 2;
    static final int DETAILS_MIN = 1;
    static final int DETAILS_MAX = 3;
    static final double PROFILE_PROBABILITY = 0.3;
    static final double BROWSER_ALERTS_PROBABILITY = 0.3;
    static final double MY_PAGE_PROBABILITY = 0.1;
    static final double MY_POSTS_PROBABILITY = 0.5;

    // Applicant, host and chatter sessions.
    static final double APPLICANT_ALERTS_PROBABILITY = 0.5;
    static final double HOST_CREATE_PROBABILITY = 0.3;
    static final double CHATTER_ALERTS_PROBABILITY = 0.2;
    static final int MESSAGES_MIN = 1;
    static final int MESSAGES_MAX = 3;

    // App behavior (확인, iOS main 772aa14).
    static final int PAGE_SIZE = 10;
    static final long HEDGE_AFTER_MILLIS = 2500;
    static final int LIST_ATTEMPTS = 3;
    static final Duration FIRST_RETRY_DELAY = Duration.ofMillis(500);
    static final Duration SECOND_RETRY_DELAY = Duration.ofSeconds(1);
    static final int ALERT_FANOUT_MAX = 10;
    static final int CHAT_PAGE_SIZE = 30;

    // Think times (가정).
    static final Duration SCREEN_THINK_MIN = Duration.ofSeconds(3);
    static final Duration SCREEN_THINK_MAX = Duration.ofSeconds(8);
    static final Duration READ_THINK_MIN = Duration.ofSeconds(5);
    static final Duration READ_THINK_MAX = Duration.ofSeconds(15);
    static final Duration APPLY_FORM_MIN = Duration.ofSeconds(10);
    static final Duration APPLY_FORM_MAX = Duration.ofSeconds(20);
    static final Duration WRITE_FORM_MIN = Duration.ofSeconds(20);
    static final Duration WRITE_FORM_MAX = Duration.ofSeconds(40);
    static final Duration CHAT_THINK_MIN = Duration.ofSeconds(3);
    static final Duration CHAT_THINK_MAX = Duration.ofSeconds(10);

    // Request timeouts of the scenario itself (STOMP awaits).
    static final Duration STOMP_AWAIT = Duration.ofSeconds(5);

    private BehaviorModel() {
    }
}
