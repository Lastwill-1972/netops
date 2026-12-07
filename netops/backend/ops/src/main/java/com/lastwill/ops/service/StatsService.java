package com.lastwill.ops.service;

import tools.jackson.core.type.TypeReference;
import com.lastwill.ops.dto.FaultCauseStat;
import com.lastwill.ops.dto.Overview;
import com.lastwill.ops.dto.TeamStat;
import com.lastwill.ops.dto.TrendPoint;
import com.lastwill.ops.entity.SysTeam;
import com.lastwill.ops.entity.SysUser;
import com.lastwill.ops.entity.WoTicket;
import com.lastwill.ops.repository.AlAlarmRepository;
import com.lastwill.ops.repository.SysTeamRepository;
import com.lastwill.ops.repository.SysUserRepository;
import com.lastwill.ops.repository.WoTicketRepository;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 统计与导出。数据量是学校里一个系的量级（每期几百到几千单），
 * 所以直接从库里取时间窗内的工单在内存里汇总，SQL 保持简单，口径一处写死。
 */
@Service
public class StatsService {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final List<String> STATUS_ORDER = List.of(
            "PENDING_DISPATCH", "PROCESSING", "PENDING_ACCEPT", "CLOSED");
    private static final List<String> LEVEL_ORDER = List.of("CRITICAL", "MAJOR", "MINOR", "WARNING");
    private static final Map<String, String> STATUS_NAME = Map.of(
            "PENDING_DISPATCH", "待派单",
            "PROCESSING", "处理中",
            "PENDING_ACCEPT", "待验收",
            "CLOSED", "已关闭");

    private final WoTicketRepository ticketRepository;
    private final AlAlarmRepository alarmRepository;
    private final SysTeamRepository teamRepository;
    private final SysUserRepository userRepository;
    private final DictService dictService;
    private final CacheService cacheService;

    private static final String KEY = "netops:cache:overview:";
    private static final Duration TTL = Duration.ofSeconds(30);
    private static final TypeReference<Overview> TYPE = new TypeReference<>() { };

    public StatsService(WoTicketRepository ticketRepository,
                        AlAlarmRepository alarmRepository,
                        SysTeamRepository teamRepository,
                        SysUserRepository userRepository,
                        DictService dictService,
                        CacheService cacheService) {
        this.ticketRepository = ticketRepository;
        this.alarmRepository = alarmRepository;
        this.teamRepository = teamRepository;
        this.userRepository = userRepository;
        this.dictService = dictService;
        this.cacheService = cacheService;
    }

    /** 概览页首屏都要它，30 秒内重复请求直接吃缓存；工单/告警状态一变就 bump("stats") 立刻失效。 */
    public Overview overview(int days) {
        String key = cacheService.versioned(KEY, "d" + days, "stats");
        Overview cached = cacheService.get(key, TYPE).orElse(null);
        if (cached != null) {
            return cached;
        }
        Overview fresh = computeOverview(days);
        cacheService.put(key, fresh, TTL);
        return fresh;
    }

    private Overview computeOverview(int days) {
        List<WoTicket> tickets = window(days);
        LocalDateTime now = LocalDateTime.now();
        Map<String, Long> byStatus = new LinkedHashMap<>();
        STATUS_ORDER.forEach(s -> byStatus.put(s, 0L));
        Map<String, Long> byLevel = new LinkedHashMap<>();
        LEVEL_ORDER.forEach(s -> byLevel.put(s, 0L));
        long closed = 0;
        long overdueOpen = 0;
        long overdueClosed = 0;
        for (WoTicket t : tickets) {
            byStatus.merge(t.getStatus(), 1L, Long::sum);
            byLevel.merge(t.getLevel() == null ? "UNKNOWN" : t.getLevel(), 1L, Long::sum);
            if ("CLOSED".equals(t.getStatus())) {
                closed++;
                if (t.getDeadlineTime() != null && t.getCloseTime() != null
                        && t.getCloseTime().isAfter(t.getDeadlineTime())) {
                    overdueClosed++;
                }
            } else if (t.getDeadlineTime() != null && now.isAfter(t.getDeadlineTime())) {
                overdueOpen++;
            }
        }
        long alarmTotal = alarmRepository.countByCreateTimeGreaterThanEqual(since(days));
        return new Overview(days, tickets.size(), closed, tickets.size() - closed,
                overdueOpen, overdueClosed, alarmTotal, avgHandleHours(tickets), byStatus, byLevel);
    }

    public List<FaultCauseStat> faultCauses(int days) {
        List<WoTicket> closed = window(days).stream()
                .filter(t -> "CLOSED".equals(t.getStatus()))
                .toList();
        Map<String, Long> counts = new LinkedHashMap<>();
        for (WoTicket t : closed) {
            String code = t.getFaultCause() == null || t.getFaultCause().isBlank() ? "UNKNOWN" : t.getFaultCause();
            counts.merge(code, 1L, Long::sum);
        }
        long total = closed.size();
        return counts.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue().reversed())
                .map(e -> new FaultCauseStat(e.getKey(), dictService.label("fault_cause", e.getKey()), e.getValue(),
                        total == 0 ? 0 : Math.round(e.getValue() * 10000.0 / total) / 10000.0))
                .toList();
    }

    public List<TeamStat> teamStats(int days) {
        List<WoTicket> tickets = window(days);
        Map<Long, List<WoTicket>> grouped = tickets.stream()
                .collect(Collectors.groupingBy(t -> t.getTeamId() == null ? -1L : t.getTeamId()));
        Map<Long, String> names = teamRepository.findAll().stream()
                .collect(Collectors.toMap(SysTeam::getId, SysTeam::getTeamName, (a, b) -> a));
        LocalDateTime now = LocalDateTime.now();
        List<TeamStat> result = new ArrayList<>();
        grouped.forEach((teamId, list) -> {
            long closed = list.stream().filter(t -> "CLOSED".equals(t.getStatus())).count();
            long overdue = list.stream()
                    .filter(t -> !"CLOSED".equals(t.getStatus()) && t.getDeadlineTime() != null
                            && now.isAfter(t.getDeadlineTime()))
                    .count();
            result.add(new TeamStat(teamId == -1L ? null : teamId,
                    teamId == -1L ? "未派单" : names.getOrDefault(teamId, "班组" + teamId),
                    list.size(), closed, overdue, avgHandleHours(list)));
        });
        result.sort(Comparator.comparingLong(TeamStat::total).reversed());
        return result;
    }

    public List<TrendPoint> trend(int days) {
        List<WoTicket> tickets = window(days);
        Map<String, long[]> byDay = new LinkedHashMap<>();
        LocalDate from = LocalDate.now().minusDays(days - 1L);
        for (int i = 0; i < days; i++) {
            byDay.put(from.plusDays(i).format(DAY), new long[]{0, 0});
        }
        for (WoTicket t : tickets) {
            if (t.getCreateTime() != null) {
                long[] v = byDay.get(t.getCreateTime().toLocalDate().format(DAY));
                if (v != null) {
                    v[0]++;
                }
            }
            if (t.getCloseTime() != null) {
                long[] v = byDay.get(t.getCloseTime().toLocalDate().format(DAY));
                if (v != null) {
                    v[1]++;
                }
            }
        }
        List<TrendPoint> points = new ArrayList<>();
        byDay.forEach((day, v) -> points.add(new TrendPoint(day, v[0], v[1])));
        return points;
    }

    public byte[] export(int days) {
        List<WoTicket> tickets = window(days);
        Overview overview = overview(days);
        List<FaultCauseStat> causes = faultCauses(days);
        List<TeamStat> teams = teamStats(days);
        Map<Long, String> teamNames = teamRepository.findAll().stream()
                .collect(Collectors.toMap(SysTeam::getId, SysTeam::getTeamName, (a, b) -> a));
        Map<Long, String> userNames = userRepository.findAll().stream()
                .collect(Collectors.toMap(SysUser::getId, SysUser::getRealName, (a, b) -> a));

        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            CellStyle header = headerStyle(wb);
            sheetOverview(wb, header, overview, days);
            sheetFaultCauses(wb, header, causes, days);
            sheetTeams(wb, header, teams, days);
            sheetTickets(wb, header, tickets, teamNames, userNames, days);
            wb.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void sheetOverview(Workbook wb, CellStyle header, Overview o, int days) {
        Sheet sheet = wb.createSheet("概览");
        int r = 0;
        r = row(sheet, r, header, "统计区间", "近 " + days + " 天（" + since(days).format(DAY) + " 起）");
        r = row(sheet, r, header, "工单总数", o.ticketTotal());
        r = row(sheet, r, header, "已关闭", o.ticketClosed());
        r = row(sheet, r, header, "未关闭", o.ticketOpen());
        r = row(sheet, r, header, "超时未关闭", o.overdueOpen());
        r = row(sheet, r, header, "超时后关闭", o.overdueClosed());
        r = row(sheet, r, header, "告警接入数", o.alarmTotal());
        r = row(sheet, r, header, "平均处理时长（小时）", o.avgHandleHours());
        sheet.createRow(r++);
        r = row(sheet, r, header, "状态分布", "数量");
        for (Map.Entry<String, Long> e : o.byStatus().entrySet()) {
            r = row(sheet, r, null, STATUS_NAME.getOrDefault(e.getKey(), e.getKey()), e.getValue());
        }
        sheet.createRow(r++);
        r = row(sheet, r, header, "级别分布", "数量");
        for (Map.Entry<String, Long> e : o.byLevel().entrySet()) {
            r = row(sheet, r, null, dictService.label("alarm_level", e.getKey()), e.getValue());
        }
        width(sheet, 22, 40);
    }

    private void sheetFaultCauses(Workbook wb, CellStyle header, List<FaultCauseStat> causes, int days) {
        Sheet sheet = wb.createSheet("按故障类型");
        int r = row(sheet, 0, header, "故障原因分类", "数量", "占比");
        for (FaultCauseStat c : causes) {
            Row row = sheet.createRow(r++);
            cell(row, 0, c.label());
            cell(row, 1, c.count());
            cell(row, 2, c.ratio());
        }
        width(sheet, 24, 12, 12);
    }

    private void sheetTeams(Workbook wb, CellStyle header, List<TeamStat> teams, int days) {
        Sheet sheet = wb.createSheet("按班组");
        int r = row(sheet, 0, header, "班组", "工单总数", "已关闭", "超时未关闭", "平均处理时长（小时）");
        for (TeamStat t : teams) {
            Row row = sheet.createRow(r++);
            cell(row, 0, t.teamName());
            cell(row, 1, t.total());
            cell(row, 2, t.closed());
            cell(row, 3, t.overdueOpen());
            cell(row, 4, t.avgHandleHours());
        }
        width(sheet, 20, 12, 12, 14, 22);
    }

    private void sheetTickets(Workbook wb, CellStyle header, List<WoTicket> tickets,
                              Map<Long, String> teamNames, Map<Long, String> userNames, int days) {
        Sheet sheet = wb.createSheet("工单明细");
        int r = row(sheet, 0, header, "工单号", "标题", "级别", "状态", "班组", "处理人",
                "创建时间", "截止时间", "关闭时间", "故障原因", "处理描述");
        for (WoTicket t : tickets) {
            Row row = sheet.createRow(r++);
            cell(row, 0, t.getTicketNo());
            cell(row, 1, t.getTitle());
            cell(row, 2, dictService.label("alarm_level", t.getLevel()));
            cell(row, 3, STATUS_NAME.getOrDefault(t.getStatus(), t.getStatus()));
            cell(row, 4, t.getTeamId() == null ? "" : teamNames.getOrDefault(t.getTeamId(), ""));
            cell(row, 5, t.getAssigneeId() == null ? "" : userNames.getOrDefault(t.getAssigneeId(), ""));
            cell(row, 6, t.getCreateTime() == null ? "" : t.getCreateTime().format(TIME));
            cell(row, 7, t.getDeadlineTime() == null ? "" : t.getDeadlineTime().format(TIME));
            cell(row, 8, t.getCloseTime() == null ? "" : t.getCloseTime().format(TIME));
            cell(row, 9, t.getFaultCause() == null ? "" : dictService.label("fault_cause", t.getFaultCause()));
            cell(row, 10, t.getHandleDesc() == null ? "" : t.getHandleDesc());
        }
        width(sheet, 26, 30, 10, 12, 14, 12, 20, 20, 20, 16, 40);
    }

    private List<WoTicket> window(int days) {
        return ticketRepository.findByDeletedAndCreateTimeGreaterThanEqualOrderByIdAsc(0, since(days));
    }

    private LocalDateTime since(int days) {
        int d = Math.min(Math.max(days, 1), 365);
        return LocalDate.now().minusDays(d - 1L).atStartOfDay();
    }

    private double avgHandleHours(List<WoTicket> tickets) {
        List<WoTicket> closed = tickets.stream()
                .filter(t -> "CLOSED".equals(t.getStatus()) && t.getCreateTime() != null && t.getCloseTime() != null)
                .toList();
        if (closed.isEmpty()) {
            return 0;
        }
        double hours = closed.stream()
                .mapToDouble(t -> Duration.between(t.getCreateTime(), t.getCloseTime()).toMinutes() / 60.0)
                .average().orElse(0);
        return Math.round(hours * 100) / 100.0;
    }

    private CellStyle headerStyle(Workbook wb) {
        CellStyle style = wb.createCellStyle();
        Font font = wb.createFont();
        font.setBold(true);
        style.setFont(font);
        style.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
        style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        return style;
    }

    private int row(Sheet sheet, int r, CellStyle header, Object... values) {
        Row row = sheet.createRow(r);
        for (int i = 0; i < values.length; i++) {
            Cell cell = row.createCell(i);
            Object v = values[i];
            if (v instanceof Number n) {
                cell.setCellValue(n.doubleValue());
            } else {
                cell.setCellValue(v == null ? "" : v.toString());
            }
            if (header != null && i == 0) {
                cell.setCellStyle(header);
            }
        }
        return r + 1;
    }

    private void cell(Row row, int index, Object value) {
        Cell cell = row.createCell(index);
        if (value instanceof Number n) {
            cell.setCellValue(n.doubleValue());
        } else {
            cell.setCellValue(value == null ? "" : value.toString());
        }
    }

    private void width(Sheet sheet, int... widths) {
        for (int i = 0; i < widths.length; i++) {
            sheet.setColumnWidth(i, widths[i] * 256);
        }
    }
}