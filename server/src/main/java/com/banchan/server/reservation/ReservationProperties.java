package com.banchan.server.reservation;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties(prefix = "app.reservation")
public record ReservationProperties(
        @DefaultValue("30") int slotMinutes,
        @DefaultValue("30") int leadMinutes,
        @DefaultValue("30") int lastSlotBeforeCloseMinutes,
        @DefaultValue("10") int delayAlertMinutes,
        @DefaultValue("30") int expireAfterMinutes,
        @DefaultValue("15") int expireBeforePickupMinutes,
        @DefaultValue("2") int maxActivePerPhone,
        @DefaultValue("90") int phoneRetentionDays
) {
}
