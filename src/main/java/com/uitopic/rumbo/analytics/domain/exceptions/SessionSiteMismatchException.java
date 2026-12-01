package com.uitopic.rumbo.analytics.domain.exceptions;

/** The session has no facts on the site. The API answers 422 SESSION_SITE_MISMATCH. */
public class SessionSiteMismatchException extends RuntimeException {
  public static final String CODE = "SESSION_SITE_MISMATCH";

  public SessionSiteMismatchException() {
    super("The session does not belong to the site");
  }
}
