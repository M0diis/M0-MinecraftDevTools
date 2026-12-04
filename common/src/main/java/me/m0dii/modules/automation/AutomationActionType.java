package me.m0dii.modules.automation;

public enum AutomationActionType {
    RUN_MACRO,
    RUN_SCRIPT,
    SEND_CLIENT_COMMAND,
    TOGGLE_MODULE,
    /** Shows text only to you (chat or action bar), optionally with a ping sound. */
    SHOW_MESSAGE,
    /** Pauses the actions below it for N game ticks (target = ticks, 20 = one second). */
    WAIT_TICKS,
    /** Sets a user variable (target = name, argument = value, +=N, -=N, toggle or delete). */
    SET_VARIABLE,
    /** Plays a sound locally (target = sound id, argument = volume and pitch, e.g. "1 1.2"). */
    PLAY_SOUND,
    /** Shows a title on screen (target = title, argument = subtitle). */
    SHOW_TITLE,
    /** Runs another rule's actions by id (target = rule id). */
    RUN_RULE,
    /** Posts a message to a Discord or generic webhook (target = URL, argument = text). */
    WEBHOOK,
    /** Appends a line to a file in the automation log folder (target = file name, argument = text). */
    LOG_FILE
}
