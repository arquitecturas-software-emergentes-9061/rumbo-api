package com.uitopic.rumbo.analytics.domain.exceptions;

/** The session has not finished on the site. The API answers 409 SESSION_NOT_FINISHED. */
public class SessionNotFinishedException extends RuntimeException {
  public static final String CODE = "SESSION_NOT_FINISHED";

  public SessionNotFinishedException() {
    super("Only a finished session of the site can be rated");
  }
}
