package com.uitopic.rumbo.analytics.interfaces.rest;

import com.uitopic.rumbo.analytics.domain.exceptions.FeedbackConflictException;
import com.uitopic.rumbo.analytics.domain.exceptions.IncidentReportNotFoundException;
import com.uitopic.rumbo.analytics.domain.exceptions.InvalidDateRangeException;
import com.uitopic.rumbo.analytics.domain.exceptions.InvalidFeedbackLocationException;
import com.uitopic.rumbo.analytics.domain.exceptions.MetricsUnavailableException;
import com.uitopic.rumbo.analytics.domain.exceptions.SessionAlreadyRatedException;
import com.uitopic.rumbo.analytics.domain.exceptions.SessionFeedbackNotFoundException;
import com.uitopic.rumbo.analytics.domain.exceptions.SessionNotFinishedException;
import com.uitopic.rumbo.analytics.domain.exceptions.SessionSiteMismatchException;
import com.uitopic.rumbo.shared.interfaces.rest.ProblemDetails;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.util.LinkedHashMap;
import java.util.Map;

/** Translates the errors of the Analytics endpoints into Problem Details with a stable {@code code}. */
@RestControllerAdvice(basePackages = "com.uitopic.rumbo.analytics")
@Order(Ordered.HIGHEST_PRECEDENCE)
public class AnalyticsExceptionHandler {
  @ExceptionHandler(InvalidDateRangeException.class)
  ProblemDetail invalidDateRange(InvalidDateRangeException exception) {
    return ProblemDetails.of(HttpStatus.BAD_REQUEST, InvalidDateRangeException.CODE, exception.getMessage());
  }

  @ExceptionHandler(MetricsUnavailableException.class)
  ProblemDetail metricsUnavailable(MetricsUnavailableException exception) {
    return ProblemDetails.of(HttpStatus.SERVICE_UNAVAILABLE, MetricsUnavailableException.CODE, exception.getMessage());
  }

  @ExceptionHandler(SessionFeedbackNotFoundException.class)
  ProblemDetail sessionFeedbackNotFound(SessionFeedbackNotFoundException exception) {
    return ProblemDetails.of(HttpStatus.NOT_FOUND, SessionFeedbackNotFoundException.CODE, exception.getMessage());
  }

  @ExceptionHandler(IncidentReportNotFoundException.class)
  ProblemDetail incidentReportNotFound(IncidentReportNotFoundException exception) {
    return ProblemDetails.of(HttpStatus.NOT_FOUND, IncidentReportNotFoundException.CODE, exception.getMessage());
  }

  @ExceptionHandler(FeedbackConflictException.class)
  ProblemDetail feedbackConflict(FeedbackConflictException exception) {
    return ProblemDetails.of(HttpStatus.CONFLICT, FeedbackConflictException.CODE, exception.getMessage());
  }

  @ExceptionHandler(SessionAlreadyRatedException.class)
  ProblemDetail sessionAlreadyRated(SessionAlreadyRatedException exception) {
    return ProblemDetails.of(HttpStatus.CONFLICT, SessionAlreadyRatedException.CODE, exception.getMessage());
  }

  @ExceptionHandler(SessionNotFinishedException.class)
  ProblemDetail sessionNotFinished(SessionNotFinishedException exception) {
    return ProblemDetails.of(HttpStatus.CONFLICT, SessionNotFinishedException.CODE, exception.getMessage());
  }

  @ExceptionHandler(SessionSiteMismatchException.class)
  ProblemDetail sessionSiteMismatch(SessionSiteMismatchException exception) {
    return ProblemDetails.of(HttpStatus.UNPROCESSABLE_ENTITY, SessionSiteMismatchException.CODE, exception.getMessage());
  }

  @ExceptionHandler(InvalidFeedbackLocationException.class)
  ProblemDetail invalidFeedbackLocation(InvalidFeedbackLocationException exception) {
    return ProblemDetails.of(HttpStatus.UNPROCESSABLE_ENTITY, InvalidFeedbackLocationException.CODE, exception.getMessage());
  }

  @ExceptionHandler(MethodArgumentNotValidException.class)
  ProblemDetail invalidRequest(MethodArgumentNotValidException exception) {
    Map<String, String> errors = new LinkedHashMap<>();
    for (FieldError error : exception.getBindingResult().getFieldErrors()) {
      errors.putIfAbsent(error.getField(), error.getDefaultMessage());
    }
    return ProblemDetails.withErrors(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "The request has invalid fields",
      errors);
  }

  @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class,
    MissingServletRequestParameterException.class})
  ProblemDetail unreadableRequest(Exception exception) {
    return ProblemDetails.of(HttpStatus.BAD_REQUEST, "MALFORMED_REQUEST",
      "The request has a missing value or a value of the wrong type");
  }

  @ExceptionHandler(IllegalArgumentException.class)
  ProblemDetail invalidValue(IllegalArgumentException exception) {
    return ProblemDetails.of(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", exception.getMessage());
  }
}
