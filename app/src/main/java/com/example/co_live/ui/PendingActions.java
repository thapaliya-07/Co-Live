package com.example.co_live.ui;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Actions that wait a moment before they happen, so "Undo" can drop them. A swiped chore is only
 * written to Firestore once its snackbar goes away, or when the screen closes.
 */
public final class PendingActions<K> {
    private final Map<K, Runnable> actions = new LinkedHashMap<>();

    /** Queues an action; false if one is already waiting for this key. */
    public boolean add(K key, Runnable action) {
        if (actions.containsKey(key)) return false;
        actions.put(key, action);
        return true;
    }

    public boolean isPending(K key) {
        return actions.containsKey(key);
    }

    public boolean isEmpty() {
        return actions.isEmpty();
    }

    /** Undo: forgets the action without running it. */
    public boolean cancel(K key) {
        return actions.remove(key) != null;
    }

    public boolean commit(K key) {
        Runnable action = actions.remove(key);
        if (action == null) return false;
        action.run();
        return true;
    }

    public void flushAll() {
        while (!actions.isEmpty()) commit(actions.keySet().iterator().next());
    }
}
