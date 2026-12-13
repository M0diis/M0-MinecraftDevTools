package me.m0dii.modules.datapack.ui;

/** An editor tab whose changes can be taken back and redone from the Edit menu. */
interface Undoable {
    void undoEdit();

    void redoEdit();
}
