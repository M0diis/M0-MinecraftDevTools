package me.m0dii.modules.datapack.ui;

/** A panel shown beside the text of a JSON file, rebuilt from the text whenever it changes. */
interface FormView {
    /** Shows the document; returns false when the text does not parse. */
    boolean load(String text);
}
