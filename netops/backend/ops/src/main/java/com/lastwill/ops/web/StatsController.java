package com.lastwill.ops.web;

import com.lastwill.ops.common.Result;
import com.lastwill.ops.dto.FaultCauseStat;
import com.lastwill.ops.dto.Overview;
import com.lastwill.ops.dto.TeamStat;
import com.lastwill.ops.dto.TrendPoint;
import com.lastwill.ops.security.Perms;
import com.lastwill.ops.security.RequirePerm;
import com.lastwill.ops.service.StatsService;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

/** 统计与导出统一要 stat:view：班组长、部门负责人、系统管理员。 */
@RestController
@RequestMapping("/api/stats")
@RequirePerm(Perms.STAT_VIEW)
public class StatsController {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final StatsService statsService;

    public StatsController(StatsService statsService) {
        this.statsService = statsService;
    }

    @GetMapping("/overview")
    public Result<Overview> overview(@RequestParam(defaultValue = "30") int days) {
        return Result.ok(statsService.overview(days));
    }

    @GetMapping("/fault-causes")
    public Result<List<FaultCauseStat>> faultCauses(@RequestParam(defaultValue = "30") int days) {
        return Result.ok(statsService.faultCauses(days));
    }

    @GetMapping("/teams")
    public Result<List<TeamStat>> teams(@RequestParam(defaultValue = "30") int days) {
        return Result.ok(statsService.teamStats(days));
    }

    @GetMapping("/trend")
    public Result<List<TrendPoint>> trend(@RequestParam(defaultValue = "14") int days) {
        return Result.ok(statsService.trend(days));
    }

    @GetMapping("/export")
    public ResponseEntity<byte[]> export(@RequestParam(defaultValue = "30") int days) {
        byte[] bytes = statsService.export(days);
        String filename = "运维统计_" + LocalDate.now().format(DAY) + ".xlsx";
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(filename, StandardCharsets.UTF_8).build().toString())
                .contentType(MediaType.parseMediaType(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(bytes);
    }
}