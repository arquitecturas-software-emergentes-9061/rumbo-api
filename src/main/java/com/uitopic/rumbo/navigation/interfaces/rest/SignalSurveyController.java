package com.uitopic.rumbo.navigation.interfaces.rest;

import com.uitopic.rumbo.navigation.application.internal.SignalSurveyService;
import com.uitopic.rumbo.navigation.domain.model.aggregates.SignalSurvey;
import com.uitopic.rumbo.navigation.domain.model.valueobjects.BeaconIdentity;
import com.uitopic.rumbo.navigation.domain.model.valueobjects.SurveySignal;
import com.uitopic.rumbo.shared.interfaces.rest.ProblemDetails;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@Profile("postgres")
@PreAuthorize("hasRole('CLINIC_ADMIN') and @siteOwnerGuard.isOwner(authentication, #siteId)")
@RequestMapping("/api/v1/navigation/sites/{siteId}/signal-surveys")
public class SignalSurveyController {
  private final SignalSurveyService surveys;

  public SignalSurveyController(SignalSurveyService surveys) { this.surveys = surveys; }

  @PostMapping
  public ResponseEntity<SurveyResponse> create(@PathVariable UUID siteId, @Valid @RequestBody SurveyRequest request) {
    var survey = surveys.register(siteId, request.modelVersionId(), request.floorId(), request.nodeId(),
        request.capturedAt(), request.signals().stream().map(SignalInput::toDomain).toList());
    return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore()).body(SurveyResponse.from(survey));
  }

  @GetMapping
  public ResponseEntity<List<SurveyResponse>> list(@PathVariable UUID siteId) {
    return ResponseEntity.ok().cacheControl(CacheControl.noStore())
        .body(surveys.history(siteId).stream().map(SurveyResponse::from).toList());
  }

  @ExceptionHandler(SignalSurveyService.MapChanged.class)
  public ResponseEntity<ProblemDetail> mapChanged() {
    return ResponseEntity.status(HttpStatus.CONFLICT).body(
        ProblemDetails.of(HttpStatus.CONFLICT, "PUBLISHED_MAP_CHANGED", "Load the current map before saving the survey"));
  }

  @ExceptionHandler(IllegalArgumentException.class)
  public ResponseEntity<ProblemDetail> invalid(IllegalArgumentException error) {
    return ResponseEntity.unprocessableEntity().body(
        ProblemDetails.of(HttpStatus.UNPROCESSABLE_ENTITY, "INVALID_SIGNAL_SURVEY", error.getMessage()));
  }

  public record SurveyRequest(@NotNull UUID modelVersionId, @NotNull UUID floorId, @NotNull UUID nodeId,
                              @NotNull Instant capturedAt,
                              @NotNull @Size(min = 2, max = 200) List<@NotNull @Valid SignalInput> signals) {}

  public record SignalInput(@NotNull UUID uuid, @NotNull Integer major, @NotNull Integer minor,
                            @NotNull Double rssiDbm, @NotNull Integer sampleCount, @NotNull Double dispersionDb) {
    SurveySignal toDomain() {
      return new SurveySignal(new BeaconIdentity(uuid, major, minor), rssiDbm, sampleCount, dispersionDb);
    }
  }

  public record SurveyResponse(UUID id, UUID siteId, UUID modelVersionId, UUID floorId, UUID nodeId,
                               Instant capturedAt, boolean active, List<SignalInput> signals) {
    static SurveyResponse from(SignalSurvey survey) {
      return new SurveyResponse(survey.id(), survey.siteId(), survey.modelVersionId(), survey.floorId(),
          survey.nodeId(), survey.capturedAt(), survey.active(), survey.signals().stream().map(calibration -> {
            var signal = calibration.signal();
            var id = signal.identity();
            return new SignalInput(id.uuid(), id.major(), id.minor(), signal.rssiDbm(), signal.sampleCount(), signal.dispersionDb());
          }).toList());
    }
  }
}
