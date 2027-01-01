package me.m0dii.modules.datapack.ui;

import javax.swing.*;
import java.io.IOException;
import java.nio.file.Path;

/** An open file in the editor area that is not plain text: an image, a model preview, an NBT tree. */
interface FileTab {
    Path file();

    boolean dirty();

    /** Writes the file; does nothing for tabs that only look at it. */
    void save() throws IOException;

    /** What {@link #save} would write. */
    byte[] content() throws IOException;

    /** Points the tab at the file's new place; unsaved changes stay. */
    void moved(Path to);

    /** The file's time on disk when it was last read or written here. */
    long modified();

    /** Reads the file again, dropping undo history; for tabs without unsaved changes. */
    void reload() throws IOException;

    /** The file name, with a mark while there are unsaved changes. */
    default String title() {
        return file().getFileName() + (dirty() ? " ●" : "");
    }

    JComponent component();
}
