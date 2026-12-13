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

    /** The file name, with a mark while there are unsaved changes. */
    default String title() {
        return file().getFileName() + (dirty() ? " ●" : "");
    }

    JComponent component();
}
