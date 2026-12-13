package me.m0dii.modules.datapack;

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;

import java.util.ArrayList;
import java.util.List;

/** Collects warnings and errors from every logger between {@link #start()} and {@link #finish()}. */
final class LogCapture extends AbstractAppender {
    private static final int LIMIT = 200;

    private final List<String> messages = new ArrayList<>();

    private LogCapture() {
        super("m0dev-datapack-reload", null, null, true, Property.EMPTY_ARRAY);
    }

    static LogCapture begin() {
        LogCapture capture = new LogCapture();
        capture.attach();
        return capture;
    }

    private void attach() {
        start();
        ((Logger) LogManager.getRootLogger()).addAppender(this);
    }

    @Override
    public synchronized void append(LogEvent event) {
        if (!event.getLevel().isMoreSpecificThan(Level.WARN) || messages.size() >= LIMIT) {
            return;
        }
        StringBuilder message = new StringBuilder(event.getMessage().getFormattedMessage());
        // The useful part of a failed function or recipe is usually the deepest cause.
        Throwable cause = event.getThrown();
        while (cause != null && cause.getCause() != null && cause.getCause() != cause) {
            cause = cause.getCause();
        }
        if (cause != null && cause.getMessage() != null) {
            message.append(": ").append(cause.getMessage());
        }
        messages.addAll(LogProblems.tidy(message.toString()));
    }

    synchronized List<String> finish() {
        ((Logger) LogManager.getRootLogger()).removeAppender(this);
        stop();
        return List.copyOf(messages);
    }
}
