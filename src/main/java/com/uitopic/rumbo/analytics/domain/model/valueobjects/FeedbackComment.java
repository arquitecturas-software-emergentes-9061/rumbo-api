package com.uitopic.rumbo.analytics.domain.model.valueobjects;

/** Free text of a visitor. It stays in the rating or report: it never travels in events, notifications or logs. */
public final class FeedbackComment {
  public static final int MAX_LENGTH = 500;

  private FeedbackComment() { }

  /** @return the trimmed comment, or {@code null} if it is blank */
  public static String normalize(String comment) {
    if (comment == null || comment.isBlank()) return null;
    if (comment.indexOf('\0') >= 0) throw new IllegalArgumentException("comment has an invalid character");
    String text = comment.trim();
    if (text.length() > MAX_LENGTH) {
      throw new IllegalArgumentException("comment has at most " + MAX_LENGTH + " characters");
    }
    return text;
  }
}
