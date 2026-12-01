package com.uitopic.rumbo.analytics.application.queryhandlers;

import com.uitopic.rumbo.analytics.domain.exceptions.IncidentReportNotFoundException;
import com.uitopic.rumbo.analytics.domain.model.aggregates.IncidentReport;
import com.uitopic.rumbo.analytics.domain.model.queries.FeedbackQueries.GetIncidentReportQuery;
import com.uitopic.rumbo.analytics.domain.repositories.IncidentReportRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Detail of an incident report, with the comment the consolidated reads do not have (TS-31). */
@Service
public class GetIncidentReportQueryHandler {
  private final IncidentReportRepository reports;

  public GetIncidentReportQueryHandler(IncidentReportRepository reports) {
    this.reports = reports;
  }

  @Transactional(readOnly = true)
  public IncidentReport handle(GetIncidentReportQuery query) {
    return reports.findById(query.reportId()).filter(report -> report.siteId().equals(query.siteId()))
      .orElseThrow(IncidentReportNotFoundException::new);
  }
}
