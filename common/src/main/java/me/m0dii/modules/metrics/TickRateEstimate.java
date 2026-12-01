package me.m0dii.modules.metrics;

import java.util.ArrayDeque;
import java.util.Deque;

/** Ticks per second, worked out from how fast the server's game time advances. */
final class TickRateEstimate {
    private static final int SAMPLES = 10;

    private record Sample(long gameTime, long millis) {
    }

    private final Deque<Sample> samples = new ArrayDeque<>();

    void add(long gameTime, long millis) {
        Sample last = samples.peekLast();
        if (last != null && gameTime < last.gameTime()) {
            samples.clear();
        }
        samples.addLast(new Sample(gameTime, millis));
        while (samples.size() > SAMPLES) {
            samples.removeFirst();
        }
    }

    void clear() {
        samples.clear();
    }

    /** Or a negative number while there is not enough to go on. */
    double ticksPerSecond() {
        Sample first = samples.peekFirst();
        Sample last = samples.peekLast();
        if (first == null || last == null || last.millis() <= first.millis()) {
            return -1;
        }
        return (last.gameTime() - first.gameTime()) * 1000.0 / (last.millis() - first.millis());
    }
}
