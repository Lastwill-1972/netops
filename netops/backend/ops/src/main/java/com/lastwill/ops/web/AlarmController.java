package com.lastwill.ops.web;

import com.lastwill.ops.common.BizException;
import com.lastwill.ops.common.PageResult;
import com.lastwill.ops.common.Result;
import com.lastwill.ops.config.AlarmProps;
import com.lastwill.ops.dto.AlarmIngestReq;
import com.lastwill.ops.dto.AlarmIngestResp;
import com.lastwill.ops.dto.RcaSuggestionResp;
import com.lastwill.ops.entity.AlAlarm;
import com.lastwill.ops.entity.WoTicket;
import com.lastwill.ops.security.Perms;
import com.lastwill.ops.security.RequirePerm;
import com.lastwill.ops.service.AiService;
import com.lastwill.ops.service.AlarmService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/alarms")
public class AlarmController {

    private final AlarmService alarmService;
    private final AlarmProps alarmProps;
    private final AiService aiService;

    public AlarmController(AlarmService alarmService, AlarmProps alarmProps, AiService aiService) {
        this.alarmService = alarmService;
        this.alarmProps = alarmProps;
        this.aiService = aiService;
    }

    /**
     * 北向系统推告警的入口：没有 JWT，用固定口令头。
     * 这个路径在 WebConfig 里排除登录拦截，鉴权在下面这几行里。
     */
    @PostMapping("/ingest")
    public Result<AlarmIngestResp> ingest(@RequestHeader(value = "X-Alarm-Token", required = false) String token,
                                          @Valid @RequestBody AlarmIngestReq req) {
        if (alarmProps.getIngestToken() == null || !alarmProps.getIngestToken().equals(token)) {
            throw new BizException(401, "告警接入口令不正确");
        }
        return Result.ok(alarmService.ingest(req));
    }

    @GetMapping
    @RequirePerm(Perms.ALARM_VIEW)
    public Result<PageResult<AlAlarm>> page(@RequestParam(defaultValue = "") String status,
                                            @RequestParam(defaultValue = "") String level,
                                            @RequestParam(required = false) Long deviceId,
                                            @RequestParam(defaultValue = "") String alarmNo,
                                            @RequestParam(defaultValue = "1") int page,
                                            @RequestParam(defaultValue = "10") int size) {
        return Result.ok(alarmService.page(status, level, deviceId, alarmNo, page, size));
    }

    @GetMapping("/{id}")
    @RequirePerm(Perms.ALARM_VIEW)
    public Result<AlAlarm> detail(@PathVariable Long id) {
        return Result.ok(alarmService.detail(id));
    }

    @PostMapping("/{id}/confirm")
    @RequirePerm(Perms.ALARM_CONFIRM)
    public Result<WoTicket> confirm(@PathVariable Long id) {
        return Result.ok(alarmService.confirm(id));
    }

    /** 根因建议：同一个时间窗内的告警 + 它们之间的连接关系交给模型，只出建议，采纳与否由人点。 */
    @PostMapping("/{id}/rca")
    @RequirePerm(Perms.AI_ASK)
    public Result<RcaSuggestionResp> rootCause(@PathVariable Long id) {
        return Result.ok(aiService.suggestRootCause(id));
    }
}