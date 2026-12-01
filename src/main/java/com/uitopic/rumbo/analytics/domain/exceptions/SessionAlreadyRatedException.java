package com.uitopic.rumbo.analytics.domain.exceptions;

/** A session is rated once. The API answers 409 SESSION_ALREADY_RATED. */
public class SessionAlreadyRatedException extends RuntimeException {
  public static final String CODE = "SESSION_ALREADY_RATED";

  public SessionAlreadyRatedException() {
    super("The session was already rated");
  }
}
