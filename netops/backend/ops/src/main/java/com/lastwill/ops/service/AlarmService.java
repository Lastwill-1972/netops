package com.lastwill.ops.service;

import com.lastwill.ops.common.BizException;
import com.lastwill.ops.common.PageResult;
import com.lastwill.ops.config.AlarmProps;
import com.lastwill.ops.dto.AlarmIngestReq;
import com.lastwill.ops.dto.AlarmIngestResp;
import com.lastwill.ops.entity.AlAlarm;
import com.lastwill.ops.entity.CmDevice;
import com.lastwill.ops.entity.WoTicket;
import com.lastwill.ops.repository.AlAlarmRepository;
import com.lastwill.ops.repository.CmDeviceRepository;
import com.lastwill.ops.repository.WoTicketRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 告警接入：去重 → 落库 → 按级别决定要不要自动建单。
 * 去重先看 Redis（快、带过期），Redis 不可用时退回数据库同一去重键 + 时间窗判断。
 */
@Service
public class AlarmService {

    private static final Logger log = LoggerFactory.getLogger(AlarmService.class);
    private static final DateTimeFormatter MINUTE = DateTimeFormatter.ofPattern("yyyyMMddHHmm");
    private static final DateTimeFormatter SECOND = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");
    private static final String REDIS_PREFIX = "netops:alarm:dedupe:";

    private final AlAlarmRepository alarmRepository;
    private final CmDeviceRepository deviceRepository;
    private final WoTicketRepository ticketRepository;
    private final DictService dictService;
    private final OpLogService opLogService;
    private final StringRedisTemplate redisTemplate;
    private final AlarmProps props;
    private final CacheService cacheService;

    public AlarmService(AlAlarmRepository alarmRepository,
                        CmDeviceRepository deviceRepository,
                        WoTicketRepository ticketRepository,
                        DictService dictService,
                        OpLogService opLogService,
                        StringRedisTemplate redisTemplate,
                        AlarmProps props,
                        CacheService cacheService) {
        this.alarmRepository = alarmRepository;
        this.deviceRepository = deviceRepository;
        this.ticketRepository = ticketRepository;
        this.dictService = dictService;
        this.opLogService = opLogService;
        this.redisTemplate = redisTemplate;
        this.props = props;
        this.cacheService = cacheService;
    }

    @Transactional
    public AlarmIngestResp ingest(AlarmIngestReq req) {
        // 源系统会重发：同一个告警编号第二次进来直接回执，不再新增一行
        if (alarmRepository.existsByAlarmNo(req.alarmNo())) {
            AlAlarm old = alarmRepository.findByAlarmNo(req.alarmNo()).orElse(null);
            if (old != null) {
                return new AlarmIngestResp(old.getId(), old.getAlarmNo(), true, old.getStatus(),
                        old.getTicketId(), null, "告警编号已接入过，按重复处理");
            }
            return new AlarmIngestResp(null, req.alarmNo(), true, null, null, null, "告警编号已接入过，按重复处理");
        }
        CmDevice device = deviceRepository.findByDeviceCodeAndDeleted(req.deviceCode(), 0)
                .orElseThrow(() -> new BizException("设备不存在：" + req.deviceCode()));
        if (!dictService.has("alarm_type", req.alarmType())) {
            throw new BizException("告警类型不在字典里：" + req.alarmType());
        }
        if (!dictService.has("alarm_level", req.alarmLevel())) {
            throw new BizException("告警级别不在字典里：" + req.alarmLevel());
        }
        LocalDateTime occurTime = req.occurTime() == null ? LocalDateTime.now() : req.occurTime();
        String dedupeKey = device.getId() + ":" + req.alarmType() + ":" + LocalDateTime.now().format(MINUTE);

        Boolean firstInWindow = markInRedis(dedupeKey);
        boolean duplicate;
        if (firstInWindow == null) {
            // Redis 不可用：用「同去重键 + 时间窗内是否已有记录」兜底，功能不降级到失效
            duplicate = withinWindow(alarmRepository.findFirstByDedupeKeyOrderByIdDesc(dedupeKey));
        } else {
            duplicate = !firstInWindow;
        }
        if (duplicate) {
            AlAlarm old = alarmRepository.findFirstByDedupeKeyOrderByIdDesc(dedupeKey)
                    .orElseThrow(() -> new BizException("判定为重复告警，但找不到原记录"));
            opLogService.record("alarm", "ingest", old.getId(),
                    "重复告警丢弃 " + req.alarmNo() + "（去重键 " + dedupeKey + "）");
            return new AlarmIngestResp(old.getId(), old.getAlarmNo(), true, old.getStatus(),
                    old.getTicketId(), null, "同一设备同一类型在去重窗口内已报过，按重复处理");
        }

        AlAlarm alarm = new AlAlarm();
        alarm.setAlarmNo(req.alarmNo());
        alarm.setDeviceId(device.getId());
        alarm.setAlarmType(req.alarmType());
        alarm.setAlarmLevel(req.alarmLevel());
        alarm.setContent(req.content());
        alarm.setOccurTime(occurTime);
        alarm.setSource(req.source());
        alarm.setDedupeKey(dedupeKey);
        boolean maintenance = "MAINTENANCE".equals(device.getRunState());
        alarm.setStatus(maintenance ? "IGNORED" : "NEW");
        alarm = alarmRepository.save(alarm);

        if (maintenance) {
            opLogService.record("alarm", "ingest", alarm.getId(),
                    "设备 " + device.getDeviceCode() + " 处于检修状态，告警只入库不建单：" + req.alarmNo());
            return new AlarmIngestResp(alarm.getId(), alarm.getAlarmNo(), false, alarm.getStatus(),
                    null, null, "设备处于检修状态，告警已记录但不建单");
        }

        if ("CRITICAL".equals(req.alarmLevel())) {
            WoTicket ticket = createTicket(alarm, device, null);
            opLogService.record("alarm", "auto-ticket", alarm.getId(),
                    "紧急告警自动建单 " + ticket.getTicketNo() + "（" + device.getDeviceCode() + " "
                            + dictService.label("alarm_type", req.alarmType()) + "）");
            return new AlarmIngestResp(alarm.getId(), alarm.getAlarmNo(), false, alarm.getStatus(),
                    ticket.getId(), ticket.getTicketNo(), "紧急告警，已自动建单 " + ticket.getTicketNo());
        }

        opLogService.record("alarm", "ingest", alarm.getId(),
                "接入告警 " + req.alarmNo() + "（" + device.getDeviceCode() + " "
                        + dictService.label("alarm_type", req.alarmType()) + " "
                        + dictService.label("alarm_level", req.alarmLevel()) + "）");
        cacheService.bump("stats");
        return new AlarmIngestResp(alarm.getId(), alarm.getAlarmNo(), false, alarm.getStatus(),
                null, null, "已接入，等待值班员确认建单");
    }

    /** 非紧急告警由值班员手动确认后建单。 */
    @Transactional
    public WoTicket confirm(Long alarmId) {
        AlAlarm alarm = alarmRepository.findById(alarmId)
                .orElseThrow(() -> new BizException(404, "告警不存在"));
        if ("TICKETED".equals(alarm.getStatus())) {
            throw new BizException("该告警已经建过单");
        }
        if ("IGNORED".equals(alarm.getStatus())) {
            throw new BizException("检修期间的告警不建单");
        }
        if (!"NEW".equals(alarm.getStatus())) {
            throw new BizException("当前状态不允许建单：" + alarm.getStatus());
        }
        CmDevice device = deviceRepository.findByIdAndDeleted(alarm.getDeviceId(), 0)
                .orElseThrow(() -> new BizException("告警对应设备已删除，无法建单"));
        WoTicket ticket = createTicket(alarm, device, currentUserId());
        opLogService.record("alarm", "confirm", alarm.getId(),
                "人工确认告警 " + alarm.getAlarmNo() + "，建单 " + ticket.getTicketNo());
        cacheService.bump("stats");
        return ticket;
    }

    public PageResult<AlAlarm> page(String status, String level, Long deviceId, String alarmNo, int page, int size) {
        int current = Math.max(page, 1);
        int rows = Math.min(Math.max(size, 1), 100);
        Page<AlAlarm> result = alarmRepository.search(
                status == null ? "" : status.trim(),
                level == null ? "" : level.trim(),
                deviceId,
                alarmNo == null ? "" : alarmNo.trim(),
                PageRequest.of(current - 1, rows));
        return new PageResult<>(result.getTotalElements(), current, rows, result.getContent());
    }

    public AlAlarm detail(Long id) {
        return alarmRepository.findById(id).orElseThrow(() -> new BizException(404, "告警不存在"));
    }

    private WoTicket createTicket(AlAlarm alarm, CmDevice device, Long creatorId) {
        WoTicket ticket = new WoTicket();
        ticket.setTicketNo(nextTicketNo());
        ticket.setTitle(device.getDeviceName() + " "
                + dictService.label("alarm_type", alarm.getAlarmType()) + "告警");
        ticket.setAlarmId(alarm.getId());
        ticket.setLevel(alarm.getAlarmLevel());
        ticket.setStatus("PENDING_DISPATCH");
        ticket.setCreatorId(creatorId);
        ticket.setDeadlineTime(LocalDateTime.now().plusHours(slaHours(alarm.getAlarmLevel())));
        ticket = ticketRepository.save(ticket);

        alarm.setTicketId(ticket.getId());
        alarm.setStatus("TICKETED");
        alarmRepository.save(alarm);
        return ticket;
    }

    private int slaHours(String level) {
        Integer hours = props.getSlaHours().get(level);
        return hours == null ? 24 : hours;
    }

    /** WO + 年月日时分秒 + 3 位随机数，撞了就重摇。 */
    private String nextTicketNo() {
        for (int i = 0; i < 10; i++) {
            String no = "WO" + LocalDateTime.now().format(SECOND)
                    + String.format("%03d", ThreadLocalRandom.current().nextInt(1000));
            if (!ticketRepository.existsByTicketNo(no)) {
                return no;
            }
        }
        throw new BizException("工单号生成失败，请重试");
    }

    /**
     * 往 Redis 里占一个去重键。true=第一次见，false=窗口内重复，null=Redis 用不了。
     */
    private Boolean markInRedis(String dedupeKey) {
        try {
            Boolean ok = redisTemplate.opsForValue().setIfAbsent(REDIS_PREFIX + dedupeKey, "1",
                    Duration.ofMinutes(props.getDedupeMinutes()));
            return Boolean.TRUE.equals(ok);
        } catch (RuntimeException e) {
            log.warn("Redis 去重不可用，退回数据库判断 dedupeKey={}", dedupeKey, e);
            return null;
        }
    }

    private boolean withinWindow(java.util.Optional<AlAlarm> existing) {
        if (existing.isEmpty() || existing.get().getCreateTime() == null) {
            return false;
        }
        return existing.get().getCreateTime()
                .isAfter(LocalDateTime.now().minusMinutes(props.getDedupeMinutes()));
    }

    private Long currentUserId() {
        var user = com.lastwill.ops.security.AuthContext.get();
        return user == null ? null : user.userId();
    }
}