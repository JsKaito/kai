package com.kai.access;

/** Implemented by every sign edit screen (see SignEditScreenMixin): read and change its lines from the mod. */
public interface SignEditAccess {
    /** The four lines as typed (the array the screen sends to the server when it closes). */
    String[] kai$lines();

    /** Replaces the first line, as if it had been typed, and puts the cursor at its end. */
    void kai$setFirstLine(String value);

    /** Replaces line [index] (0-3) as if it had been typed; the cursor goes back to the end of the first line. */
    void kai$setLine(int index, String value);

    /** Closes the sign, sending its lines to the server (like the Done button). */
    void kai$done();
}
