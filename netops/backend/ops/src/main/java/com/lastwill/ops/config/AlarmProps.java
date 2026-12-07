package com.lastwill.ops.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

/** 告警接入的三个可调项：对接口令、去重窗口、按级别算的处置时限。 */
@Component
@ConfigurationProperties(prefix = "app.alarm")
public class AlarmProps {

    private String ingestToken;

    private int dedupeMinutes = 5;

    private Map<String, Integer> slaHours = new LinkedHashMap<>();

    public String getIngestToken() {
        return ingestToken;
    }

    public void setIngestToken(String ingestToken) {
        this.ingestToken = ingestToken;
    }

    public int getDedupeMinutes() {
        return dedupeMinutes;
    }

    public void setDedupeMinutes(int dedupeMinutes) {
        this.dedupeMinutes = dedupeMinutes;
    }

    public Map<String, Integer> getSlaHours() {
        return slaHours;
    }

    public void setSlaHours(Map<String, Integer> slaHours) {
        this.slaHours = slaHours;
    }
}