package com.faber.api.base.telemetry.vo;

public record ApiActivityRank(String id, String name, long total, long errors, long duration) {}
