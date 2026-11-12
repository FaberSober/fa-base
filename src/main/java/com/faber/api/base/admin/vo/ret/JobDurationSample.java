package com.faber.api.base.admin.vo.ret;

import lombok.Data;
import java.time.LocalDateTime;

@Data
public class JobDurationSample {
    private LocalDateTime endTime;
    private Long durationMs;
}
