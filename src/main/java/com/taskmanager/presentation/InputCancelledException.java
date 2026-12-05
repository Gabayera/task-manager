package com.taskmanager.presentation;

/**
 * Thrown by a {@link Terminal} when the user cancels the current input with
 * Esc or Ctrl+C. {@link ConsoleUI} catches it and returns to the menu.
 */
public final class InputCancelledException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /** Creates the exception. */
    public InputCancelledException() {
        super("cancelled");
    }
}
