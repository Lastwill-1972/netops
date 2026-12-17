package com.lastwill.ops.web;

import com.lastwill.ops.common.BizException;
import com.lastwill.ops.common.Result;
import com.lastwill.ops.config.AlarmProps;
import com.lastwill.ops.dto.LinkQualityVo;
import com.lastwill.ops.dto.MetricDeviceVo;
import com.lastwill.ops.dto.MetricIngestResp;
import com.lastwill.ops.dto.MetricOverviewVo;
import com.lastwill.ops.dto.MetricRuleVo;
import com.lastwill.ops.dto.MetricSampleReq;
import com.lastwill.ops.dto.MetricSeriesVo;
import com.lastwill.ops.security.Perms;
import com.lastwill.ops.security.RequirePerm;
import com.lastwill.ops.service.MetricService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/metrics")
public class MetricController {

    private final MetricService metricService;
    private final AlarmProps alarmProps;

    public MetricController(MetricService metricService, AlarmProps alarmProps) {
        this.metricService = metricService;
        this.alarmProps = alarmProps;
    }

    /** 北向指标采集入口：与告警接入共用 X-Alarm-Token 口令头，不要求登录。 */
    @PostMapping("/ingest")
    public Result<MetricIngestResp> ingest(@RequestHeader(value = "X-Alarm-Token", required = false) String token,
                                           @RequestBody List<MetricSampleReq> samples) {
        if (alarmProps.getIngestToken() == null || !alarmProps.getIngestToken().equals(token)) {
            throw new BizException(401, "采集接入口令不正确");
        }
        return Result.ok(metricService.ingest(samples));
    }

    @GetMapping("/overview")
    @RequirePerm(Perms.ALARM_VIEW)
    public Result<MetricOverviewVo> overview(@RequestParam(defaultValue = "24") int hours) {
        return Result.ok(metricService.overview(hours));
    }

    @GetMapping("/latest")
    @RequirePerm(Perms.ALARM_VIEW)
    public Result<List<MetricDeviceVo>> latest(@RequestParam(defaultValue = "24") int hours) {
        return Result.ok(metricService.latest(hours));
    }

    @GetMapping("/series")
    @RequirePerm(Perms.ALARM_VIEW)
    public Result<MetricSeriesVo> series(@RequestParam Long deviceId,
                                         @RequestParam String metricCode,
                                         @RequestParam(defaultValue = "24") int hours) {
        return Result.ok(metricService.series(deviceId, metricCode, hours));
    }

    @GetMapping("/rules")
    @RequirePerm(Perms.ALARM_VIEW)
    public Result<List<MetricRuleVo>> rules() {
        return Result.ok(metricService.rules());
    }

    @GetMapping("/link-quality")
    @RequirePerm(Perms.ALARM_VIEW)
    public Result<List<LinkQualityVo>> linkQuality() {
        return Result.ok(metricService.linkQuality());
    }
}