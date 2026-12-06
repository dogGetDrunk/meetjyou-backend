package com.dogGetDrunk.meetjyou.loadtest.realistic.judge;

/**
 * Measurements of one request name over the hold window.
 *
 * @param samples   responses counted, failures without a response included
 * @param failures  responses that count as failures
 * @param expected  expected non-failure responses (normal 409s), already excluded from failures
 * @param p95Millis nearest-rank 95th percentile of every response that has a latency, or null
 *                  when none has one
 */
public record ApiStats(String name, long samples, long failures, long expected, Long p95Millis) {
}
