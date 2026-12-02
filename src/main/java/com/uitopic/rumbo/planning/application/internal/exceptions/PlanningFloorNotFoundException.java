package com.uitopic.rumbo.planning.application.internal.exceptions;

public final class PlanningFloorNotFoundException extends RuntimeException {
  public PlanningFloorNotFoundException() { super("Floor not found in this site"); }
}
