package com.faber.api.base.telemetry.vo;

import java.time.LocalDate;

public record ApiActivityDay(LocalDate date, long total, long errors, long duration, long users) {}
