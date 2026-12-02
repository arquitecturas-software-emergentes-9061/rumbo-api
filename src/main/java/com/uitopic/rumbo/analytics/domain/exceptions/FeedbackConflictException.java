package com.uitopic.rumbo.analytics.domain.exceptions;

/** The id was already used with other content. The API answers 409 FEEDBACK_CONFLICT. */
public class FeedbackConflictException extends RuntimeException {
  public static final String CODE = "FEEDBACK_CONFLICT";

  public FeedbackConflictException() {
    super("The id already belongs to a different submission");
  }
}
