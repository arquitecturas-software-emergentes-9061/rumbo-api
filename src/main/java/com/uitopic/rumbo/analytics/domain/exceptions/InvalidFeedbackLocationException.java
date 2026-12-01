package com.uitopic.rumbo.analytics.domain.exceptions;

/** The location is not in the published map of the site. The API answers 422 INVALID_FEEDBACK_LOCATION. */
public class InvalidFeedbackLocationException extends RuntimeException {
  public static final String CODE = "INVALID_FEEDBACK_LOCATION";

  public InvalidFeedbackLocationException(String message) {
    super(message);
  }
}
