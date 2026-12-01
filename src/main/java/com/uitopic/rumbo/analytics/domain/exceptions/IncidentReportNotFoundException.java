package com.uitopic.rumbo.analytics.domain.exceptions;

/** The site has no such report; one of another site answers the same. The API answers 404 INCIDENT_REPORT_NOT_FOUND. */
public class IncidentReportNotFoundException extends RuntimeException {
  public static final String CODE = "INCIDENT_REPORT_NOT_FOUND";

  public IncidentReportNotFoundException() {
    super("The report was not found on this site");
  }
}
