package com.schematicraft.lib.core;

public final class AccountSession {
    public interface Store {
        String key();
        void save(String key);
        void forgetAccountData();
    }

    private final Store store;
    private long generation;
    private long attempt;

    public AccountSession(Store store) {
        this.store = store;
    }

    public synchronized long generation() {
        return generation;
    }

    public synchronized boolean isCurrent(long candidate) {
        return candidate == generation;
    }

    public synchronized long beginAttempt() {
        return ++attempt;
    }

    public synchronized void cancelAttempt() {
        attempt++;
    }

    public synchronized boolean isActiveAttempt(long candidate) {
        return candidate == attempt;
    }

    public synchronized boolean commit(long candidate, String key) {
        if (candidate != attempt) return false;
        attempt++;
        if (!key.equals(store.key())) {
            store.save(key);
            end();
        }
        return true;
    }

    public synchronized boolean reject(long candidate) {
        if (candidate != generation) return false;
        store.save("");
        end();
        return true;
    }

    public synchronized void end() {
        generation++;
        store.forgetAccountData();
    }
}
