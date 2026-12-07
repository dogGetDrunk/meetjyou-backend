package com.dogGetDrunk.meetjyou.loadtest.realistic.model;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Lends each concurrent session its own account, so no two sessions act as the same user at once
 * (two app sessions of one user would share chat connections and read marks unrealistically).
 * A session that finds the pool empty is counted, and the stage is then invalid: the pool was sized
 * below the protocol's formula and the injected load did not happen.
 */
public final class AccountPool {

    private final ConcurrentLinkedQueue<Account> free;
    private final AtomicLong starved = new AtomicLong();

    public AccountPool(List<Account> accounts) {
        this.free = new ConcurrentLinkedQueue<>(accounts);
    }

    public Optional<Account> take() {
        Account account = free.poll();
        if (account == null) {
            starved.incrementAndGet();
        }
        return Optional.ofNullable(account);
    }

    public void release(Account account) {
        free.add(account);
    }

    public long starved() {
        return starved.get();
    }
}
