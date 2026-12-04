package me.m0dii.platform.event;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * An ordered listener list. Common code registers listeners; each loader subscribes to its native event once and
 * forwards it to {@link #listeners()}, so listeners run in registration order on every loader.
 */
public final class Event<T> {
    private final List<T> listeners = new CopyOnWriteArrayList<>();

    public void register(T listener) {
        listeners.add(listener);
    }

    public List<T> listeners() {
        return listeners;
    }
}
