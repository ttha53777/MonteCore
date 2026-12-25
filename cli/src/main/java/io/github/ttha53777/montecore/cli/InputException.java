package io.github.ttha53777.montecore.cli;

/** A mistake in what the user supplied. The message is shown to them, so it says what to fix. */
final class InputException extends Exception {

  private static final long serialVersionUID = 1L;

  InputException(String message) {
    super(message);
  }

  InputException(String message, Throwable cause) {
    super(message, cause);
  }
}
