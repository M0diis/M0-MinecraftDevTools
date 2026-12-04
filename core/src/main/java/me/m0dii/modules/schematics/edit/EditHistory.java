package me.m0dii.modules.schematics.edit;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Undo and redo for what is done to a placed schematic. Every step keeps the state before and after it, so undoing
 * is exact and a step can be replayed. A step that pasted blocks into the world also counts here, so that undo and
 * redo go through edits and pastes in the order they happened.
 *
 * @param <T> the state of a placement
 */
public final class EditHistory<T> {
    /** One step. {@code paste} marks a step that changed the world; its undo happens on the server. */
    public record Entry<T>(String label, boolean paste, T before, T after) {
    }

    private final int limit;
    private final Deque<Entry<T>> undo = new ArrayDeque<>();
    private final Deque<Entry<T>> redo = new ArrayDeque<>();

    public EditHistory(int limit) {
        this.limit = Math.max(1, limit);
    }

    /** Records a step; anything that could have been redone is gone, as in every editor. */
    public void push(Entry<T> entry) {
        redo.clear();
        undo.addLast(entry);
        while (undo.size() > limit) {
            undo.removeFirst();
        }
    }

    public boolean canUndo() {
        return !undo.isEmpty();
    }

    public boolean canRedo() {
        return !redo.isEmpty();
    }

    public @Nullable Entry<T> peekUndo() {
        return undo.peekLast();
    }

    public @Nullable Entry<T> peekRedo() {
        return redo.peekLast();
    }

    /** Takes the latest step back; it can be redone. Returns it, or null when there is nothing to undo. */
    public @Nullable Entry<T> undo() {
        Entry<T> entry = undo.pollLast();
        if (entry != null) {
            redo.addLast(entry);
        }
        return entry;
    }

    /** Replays the step that was undone last. */
    public @Nullable Entry<T> redo() {
        Entry<T> entry = redo.pollLast();
        if (entry != null) {
            undo.addLast(entry);
        }
        return entry;
    }

    public int undoSize() {
        return undo.size();
    }

    public int redoSize() {
        return redo.size();
    }

    public void clear() {
        undo.clear();
        redo.clear();
    }
}
