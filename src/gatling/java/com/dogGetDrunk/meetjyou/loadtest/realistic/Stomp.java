package com.dogGetDrunk.meetjyou.loadtest.realistic;

import com.dogGetDrunk.meetjyou.loadtest.realistic.judge.Outcome;
import com.dogGetDrunk.meetjyou.loadtest.realistic.judge.RequestSpec;
import com.dogGetDrunk.meetjyou.loadtest.realistic.model.FakeTarget;
import com.dogGetDrunk.meetjyou.loadtest.realistic.model.FakeTarget.Kind;
import io.gatling.javaapi.core.ChainBuilder;
import io.gatling.javaapi.core.Session;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static io.gatling.javaapi.core.CoreDsl.doIf;
import static io.gatling.javaapi.core.CoreDsl.exec;
import static io.gatling.javaapi.core.CoreDsl.pause;
import static io.gatling.javaapi.core.CoreDsl.regex;
import static io.gatling.javaapi.core.CoreDsl.substring;
import static io.gatling.javaapi.http.HttpDsl.http;
import static io.gatling.javaapi.http.HttpDsl.ws;

/**
 * The chat room screen's STOMP connection, as the iOS app opens it: one CONNECT per connection with
 * the room in a native header and heart-beats off, subscriptions to the error queue and the room,
 * then messages, each awaited until its own broadcast comes back. The connection lives only while
 * the room screen is open.
 */
final class Stomp {

    private static final String ENDPOINT = "/ws-chat";
    private static final String NUL = "\u0000";
    private static final String ERROR_QUEUE = "/user/queue/errors";
    private static final String MESSAGE_DESTINATION = "/pub/chat/message";

    private Stomp() {
    }

    static ChainBuilder roomSession() {
        return exec(session -> session.markAsSucceeded().set(Keys.STOMP_STARTED, System.currentTimeMillis()))
                .exec(ws(Catalog.WS_OPEN.name()).connect(ENDPOINT))
                .exec(Stomp::captureOpen)
                .doIf(session -> !Api.lastFailed(session)).then(connected());
    }

    private static ChainBuilder connected() {
        return exec(session -> session.set(Keys.STOMP_STARTED, System.currentTimeMillis()))
                .exec(ws(Catalog.STOMP_CONNECT.name())
                        .sendText(Stomp::connectFrame)
                        .await(BehaviorModel.STOMP_AWAIT)
                        .on(ws.checkTextMessage(Catalog.STOMP_CONNECT.name())
                                .check(regex("^(CONNECTED)").saveAs(Keys.STOMP_ACK))))
                .exec(session -> captureAck(Catalog.STOMP_CONNECT, session))
                .doIf(session -> !Api.lastFailed(session)).then(chatting())
                .exec(ws("WS close").close());
    }

    private static ChainBuilder chatting() {
        return exec(ws("SUBSCRIBE errors").sendText(session -> subscribeFrame("sub-0", ERROR_QUEUE)))
                .exec(ws("SUBSCRIBE room").sendText(session -> subscribeFrame("sub-1", "/sub/chat/room/" + room(session))))
                .exec(Api.call(Catalog.CHAT_READ, http(Catalog.CHAT_READ.name())
                        .post(Api.path("/chat/rooms/%s/read", Keys.TARGET_ROOM, Kind.ROOM))))
                .repeat(session -> ThreadLocalRandom.current().nextInt(
                        BehaviorModel.MESSAGES_MIN, BehaviorModel.MESSAGES_MAX + 1)).on(
                        pause(BehaviorModel.CHAT_THINK_MIN, BehaviorModel.CHAT_THINK_MAX),
                        doIf(session -> !Api.lastFailed(session)).then(sendAndAwaitEcho()));
    }

    private static ChainBuilder sendAndAwaitEcho() {
        return exec(session -> session
                .set(Keys.MESSAGE_TEXT, "lt-" + UUID.randomUUID())
                .set(Keys.STOMP_STARTED, System.currentTimeMillis()))
                .exec(ws(Catalog.STOMP_SEND_ECHO.name())
                        .sendText(Stomp::sendFrame)
                        .await(BehaviorModel.STOMP_AWAIT)
                        .on(ws.checkTextMessage(Catalog.STOMP_SEND_ECHO.name())
                                .matching(substring(session -> session.getString(Keys.MESSAGE_TEXT)))
                                .check(regex("^(MESSAGE)").saveAs(Keys.STOMP_ACK))))
                .exec(session -> captureAck(Catalog.STOMP_SEND_ECHO, session));
    }

    /** A failed upgrade leaves the Gatling session failed; it was reset right before the connect. */
    private static Session captureOpen(Session session) {
        boolean failed = session.isFailed();
        Long latency = failed ? null : System.currentTimeMillis() - session.getLong(Keys.STOMP_STARTED);
        return LoadTestContext.get().record(Catalog.WS_OPEN, session,
                failed ? Outcome.NO_RESPONSE : Outcome.OK, latency, null);
    }

    /** No ack within the await (timeout) or an ERROR frame instead: Gatling marks both KO. */
    private static Session captureAck(RequestSpec spec, Session session) {
        boolean acked = session.contains(Keys.STOMP_ACK);
        Long latency = acked ? System.currentTimeMillis() - session.getLong(Keys.STOMP_STARTED) : null;
        return LoadTestContext.get().record(spec, session.remove(Keys.STOMP_ACK),
                acked ? Outcome.OK : Outcome.REJECTED, latency, null);
    }

    private static String room(Session session) {
        return ((FakeTarget) session.get(Keys.TARGET_ROOM)).uuidOf(Kind.ROOM);
    }

    private static String connectFrame(Session session) {
        return "CONNECT\naccept-version:1.2\nhost:meetjyou\nheart-beat:0,0\n"
                + "Authorization:Bearer " + Api.account(session).accessToken() + "\n"
                + "roomUuid:" + room(session) + "\n\n" + NUL;
    }

    private static String subscribeFrame(String id, String destination) {
        return "SUBSCRIBE\nid:" + id + "\ndestination:" + destination + "\n\n" + NUL;
    }

    private static String sendFrame(Session session) {
        String body = Json.write(Map.of(
                "roomUuid", room(session),
                "message", session.getString(Keys.MESSAGE_TEXT),
                "clientMessageId", UUID.randomUUID().toString()));
        return "SEND\ndestination:" + MESSAGE_DESTINATION + "\ncontent-type:application/json\n\n" + body + NUL;
    }
}
