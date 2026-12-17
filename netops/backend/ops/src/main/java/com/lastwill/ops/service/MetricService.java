package com.lastwill.ops.service;

import com.lastwill.ops.common.BizException;
import com.lastwill.ops.dto.AlarmIngestReq;
import com.lastwill.ops.dto.AlarmIngestResp;
import com.lastwill.ops.dto.LinkQualityVo;
import com.lastwill.ops.dto.MetricDeviceVo;
import com.lastwill.ops.dto.MetricIngestResp;
import com.lastwill.ops.dto.MetricOverviewVo;
import com.lastwill.ops.dto.MetricRuleVo;
import com.lastwill.ops.dto.MetricSampleReq;
import com.lastwill.ops.dto.MetricSeriesVo;
import com.lastwill.ops.dto.MetricValueVo;
import com.lastwill.ops.dto.TopologyVo;
import com.lastwill.ops.entity.CmDevice;
import com.lastwill.ops.entity.CmLink;
import com.lastwill.ops.entity.CmSite;
import com.lastwill.ops.entity.MonMetric;
import com.lastwill.ops.entity.MonMetricRule;
import com.lastwill.ops.repository.AlAlarmRepository;
import com.lastwill.ops.repository.CmDeviceRepository;
import com.lastwill.ops.repository.CmLinkRepository;
import com.lastwill.ops.repository.CmSiteRepository;
import com.lastwill.ops.repository.MonMetricRepository;
import com.lastwill.ops.repository.MonMetricRuleRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 指标采集、时序查询、阈值预警与链路质量评分。
 * 阈值越限时复用 AlarmService.ingest，走同一套 5 分钟去重与紧急自动建单逻辑。
 */
@Service
public class MetricService {

    private static final DateTimeFormatter MILLIS = DateTimeFormatter.ofPattern("yyyyMMddHHmmssSSS");
    private static final int MAX_POINTS = 240;

    private final MonMetricRepository metricRepository;
    private final MonMetricRuleRepository ruleRepository;
    private final CmDeviceRepository deviceRepository;
    private final CmSiteRepository siteRepository;
    private final CmLinkRepository linkRepository;
    private final AlAlarmRepository alarmRepository;
    private final AlarmService alarmService;

    public MetricService(MonMetricRepository metricRepository,
                         MonMetricRuleRepository ruleRepository,
                         CmDeviceRepository deviceRepository,
                         CmSiteRepository siteRepository,
                         CmLinkRepository linkRepository,
                         AlAlarmRepository alarmRepository,
                         AlarmService alarmService) {
        this.metricRepository = metricRepository;
        this.ruleRepository = ruleRepository;
        this.deviceRepository = deviceRepository;
        this.siteRepository = siteRepository;
        this.linkRepository = linkRepository;
        this.alarmRepository = alarmRepository;
        this.alarmService = alarmService;
    }

    @Transactional
    public MetricIngestResp ingest(List<MetricSampleReq> samples) {
        if (samples == null || samples.isEmpty()) {
            throw new BizException("采样列表不能为空");
        }
        if (samples.size() > 1000) {
            throw new BizException("单次最多接收 1000 条指标采样");
        }
        Map<String, MonMetricRule> rules = ruleMap();
        Map<String, CmDevice> deviceCache = new HashMap<>();
        int accepted = 0;
        int alerts = 0;
        int deduped = 0;
        List<String> messages = new ArrayList<>();
        LocalDateTime now = LocalDateTime.now();

        for (int i = 0; i < samples.size(); i++) {
            MetricSampleReq s = samples.get(i);
            if (s == null || isBlank(s.deviceCode()) || isBlank(s.metricCode()) || s.value() == null) {
                throw new BizException("第 " + (i + 1) + " 条采样缺少 deviceCode/metricCode/value");
            }
            if (!Double.isFinite(s.value())) {
                throw new BizException("第 " + (i + 1) + " 条采样数值非法");
            }
            CmDevice device = deviceCache.get(s.deviceCode());
            if (device == null) {
                device = deviceRepository.findByDeviceCodeAndDeleted(s.deviceCode(), 0)
                        .orElseThrow(() -> new BizException("设备不存在：" + s.deviceCode()));
                deviceCache.put(s.deviceCode(), device);
            }
            MonMetricRule rule = rules.get(s.metricCode());
            if (rule == null) {
                throw new BizException("指标不存在或未启用：" + s.metricCode());
            }
            LocalDateTime collectTime = s.collectTime() == null ? now : s.collectTime();

            MonMetric metric = new MonMetric();
            metric.setDeviceId(device.getId());
            metric.setMetricCode(s.metricCode());
            metric.setMetricValue(s.value());
            metric.setUnit(rule.getUnit());
            metric.setCollectTime(collectTime);
            metric.setSource(isBlank(s.source()) ? "指标监测" : s.source().trim());
            metricRepository.save(metric);
            accepted++;

            String breach = breach(rule, s.value());
            if (breach != null) {
                String level = "CRITICAL".equals(breach) ? rule.getCritLevel() : rule.getWarnLevel();
                String content = describeBreach(device, rule, s.value(), breach);
                String alarmNo = "PF" + collectTime.format(MILLIS)
                        + String.format("%03d", ThreadLocalRandom.current().nextInt(1000));
                AlarmIngestReq req = new AlarmIngestReq(alarmNo, device.getDeviceCode(),
                        rule.getAlarmType(), level, content, collectTime, "指标监测");
                try {
                    AlarmIngestResp resp = alarmService.ingest(req);
                    if (resp.duplicate()) {
                        deduped++;
                    } else {
                        alerts++;
                        if (messages.size() < 20) {
                            messages.add(resp.message());
                        }
                    }
                } catch (BizException e) {
                    if (messages.size() < 20) {
                        messages.add("预警未入库：" + e.getMessage());
                    }
                }
            }
        }
        return new MetricIngestResp(accepted, alerts, deduped, messages);
    }

    public MetricOverviewVo overview(int hours) {
        int h = clampHours(hours);
        LocalDateTime from = LocalDateTime.now().minusHours(h);
        long deviceTotal = deviceRepository.countByDeleted(0);
        List<MonMetric> latest = metricRepository.findLatestSince(from);
        long reporting = latest.stream().map(MonMetric::getDeviceId).distinct().count();
        long samples = metricRepository.countByCollectTimeGreaterThanEqual(from);
        long perfAlarms = alarmRepository.countBySourceAndCreateTimeGreaterThanEqual("指标监测", from);
        long alarmTotal = alarmRepository.countByCreateTimeGreaterThanEqual(from);
        List<LinkQualityVo> links = linkQuality();
        Double avg = links.stream().map(LinkQualityVo::score).filter(s -> s != null)
                .mapToInt(Integer::intValue).average().stream().boxed().findFirst().orElse(null);
        if (avg != null) {
            avg = Math.round(avg * 10.0) / 10.0;
        }
        return new MetricOverviewVo(h, deviceTotal, reporting, samples, perfAlarms, alarmTotal, links.size(), avg);
    }

    public List<MetricDeviceVo> latest(int hours) {
        int h = clampHours(hours);
        LocalDateTime from = LocalDateTime.now().minusHours(h);
        Map<String, MonMetricRule> rules = ruleMap();
        List<MonMetric> rows = metricRepository.findLatestSince(from);
        Map<Long, Map<String, MonMetric>> byDevice = new HashMap<>();
        for (MonMetric m : rows) {
            Map<String, MonMetric> mm = byDevice.computeIfAbsent(m.getDeviceId(), k -> new HashMap<>());
            MonMetric old = mm.get(m.getMetricCode());
            if (old == null || m.getCollectTime().isAfter(old.getCollectTime())) {
                mm.put(m.getMetricCode(), m);
            }
        }
        Map<Long, String> siteNames = siteRepository.findByDeleted(0).stream()
                .collect(Collectors.toMap(CmSite::getId, CmSite::getSiteName));
        List<MetricDeviceVo> out = new ArrayList<>();
        for (CmDevice d : deviceRepository.findByDeletedOrderByIdAsc(0)) {
            Map<String, MonMetric> mm = byDevice.getOrDefault(d.getId(), Map.of());
            List<MetricValueVo> values = mm.values().stream()
                    .sorted(Comparator.comparing((MonMetric m) -> {
                        MonMetricRule r = rules.get(m.getMetricCode());
                        return r == null ? Long.MAX_VALUE : r.getId();
                    }).thenComparing(MonMetric::getMetricCode))
                    .map(m -> toValueVo(m, rules.get(m.getMetricCode())))
                    .toList();
            out.add(new MetricDeviceVo(d.getId(), d.getDeviceCode(), d.getDeviceName(), d.getSiteId(),
                    siteNames.getOrDefault(d.getSiteId(), "—"), d.getDeviceType(), d.getRunState(), values));
        }
        return out;
    }

    public MetricSeriesVo series(Long deviceId, String metricCode, int hours) {
        if (deviceId == null) {
            throw new BizException("deviceId 不能为空");
        }
        if (isBlank(metricCode)) {
            throw new BizException("metricCode 不能为空");
        }
        CmDevice device = deviceRepository.findByIdAndDeleted(deviceId, 0)
                .orElseThrow(() -> new BizException(404, "设备不存在"));
        MonMetricRule rule = ruleRepository.findByMetricCode(metricCode)
                .orElseThrow(() -> new BizException("指标不存在：" + metricCode));
        int h = clampHours(hours);
        LocalDateTime from = LocalDateTime.now().minusHours(h);
        List<MonMetric> rows = metricRepository
                .findByDeviceIdAndMetricCodeAndCollectTimeGreaterThanEqualOrderByCollectTimeAsc(deviceId, metricCode, from);
        List<MetricSeriesVo.Point> points = new ArrayList<>();
        if (rows.size() <= MAX_POINTS) {
            for (MonMetric m : rows) {
                points.add(new MetricSeriesVo.Point(m.getCollectTime(), round3(m.getMetricValue())));
            }
        } else {
            int stride = (int) Math.ceil(rows.size() / (double) MAX_POINTS);
            int lastIndex = -1;
            for (int i = 0; i < rows.size(); i += stride) {
                MonMetric m = rows.get(i);
                points.add(new MetricSeriesVo.Point(m.getCollectTime(), round3(m.getMetricValue())));
                lastIndex = i;
            }
            if (lastIndex != rows.size() - 1) {
                MonMetric last = rows.get(rows.size() - 1);
                points.add(new MetricSeriesVo.Point(last.getCollectTime(), round3(last.getMetricValue())));
            }
        }
        return new MetricSeriesVo(deviceId, device.getDeviceCode(), metricCode, rule.getMetricName(),
                rule.getUnit(), h, points, toRuleVo(rule));
    }

    public List<MetricRuleVo> rules() {
        return ruleRepository.findByEnabledOrderByIdAsc(1).stream().map(this::toRuleVo).toList();
    }

    /** 链路质量：丢包率扣分(≤40) + 时延扣分(≤30) + 端口利用率扣分(≤20)，满分 100。 */
    public List<LinkQualityVo> linkQuality() {
        Map<String, MonMetric> latestMap = latestMap(24);
        Map<Long, CmDevice> devices = deviceRepository.findByDeletedOrderByIdAsc(0).stream()
                .collect(Collectors.toMap(CmDevice::getId, Function.identity()));
        List<LinkQualityVo> out = new ArrayList<>();
        for (CmLink link : linkRepository.findActive()) {
            CmDevice a = devices.get(link.getADeviceId());
            CmDevice z = devices.get(link.getZDeviceId());
            Double loss = pickMax(latestMap, link.getADeviceId(), link.getZDeviceId(), "packet_loss");
            Double latency = pickMax(latestMap, link.getADeviceId(), link.getZDeviceId(), "latency");
            Double util = pickMax(latestMap, link.getADeviceId(), link.getZDeviceId(), "port_util");
            Integer score = null;
            String levelCode = "UNKNOWN";
            String levelLabel = "无数据";
            if (loss != null || latency != null || util != null) {
                double penalty = Math.min(40, Math.max(0, loss == null ? 0 : loss) * 8)
                        + Math.min(30, Math.max(0, (latency == null ? 0 : latency) - 2) * 0.6)
                        + Math.min(20, Math.max(0, (util == null ? 0 : util) - 60) * 0.5);
                score = (int) Math.round(Math.max(0, 100 - penalty));
                if (score >= 85) {
                    levelCode = "EXCELLENT";
                    levelLabel = "优";
                } else if (score >= 70) {
                    levelCode = "GOOD";
                    levelLabel = "良";
                } else if (score >= 50) {
                    levelCode = "FAIR";
                    levelLabel = "中";
                } else {
                    levelCode = "POOR";
                    levelLabel = "差";
                }
            }
            out.add(new LinkQualityVo(link.getId(), link.getLinkCode(), link.getADeviceId(), link.getZDeviceId(),
                    a == null ? "—" : a.getDeviceCode(), a == null ? "—" : a.getDeviceName(),
                    z == null ? "—" : z.getDeviceCode(), z == null ? "—" : z.getDeviceName(),
                    link.getMediaType(), link.getBandwidth(),
                    latency == null ? null : round2(latency),
                    loss == null ? null : round2(loss),
                    util == null ? null : round2(util),
                    score, levelCode, levelLabel));
        }
        return out;
    }

    public TopologyVo topology() {
        List<TopologyVo.SiteNode> sites = siteRepository.findByDeleted(0).stream()
                .map(s -> new TopologyVo.SiteNode(s.getId(), s.getSiteCode(), s.getSiteName(), s.getSiteType()))
                .toList();
        Map<Long, String> siteNames = siteRepository.findByDeleted(0).stream()
                .collect(Collectors.toMap(CmSite::getId, CmSite::getSiteName));
        Map<Long, Long> pending = new HashMap<>();
        for (Object[] row : alarmRepository.countActiveGroupByDevice()) {
            pending.put(((Number) row[0]).longValue(), ((Number) row[1]).longValue());
        }
        List<TopologyVo.DeviceNode> nodes = deviceRepository.findByDeletedOrderByIdAsc(0).stream()
                .map(d -> {
                    long p = pending.getOrDefault(d.getId(), 0L);
                    String status = "MAINTENANCE".equals(d.getRunState()) ? "MAINTENANCE"
                            : (p > 0 ? "ALARM" : "NORMAL");
                    return new TopologyVo.DeviceNode(d.getId(), d.getDeviceCode(), d.getDeviceName(),
                            d.getDeviceType(), d.getSiteId(), siteNames.getOrDefault(d.getSiteId(), "—"),
                            d.getVendor(), d.getModel(), d.getIp(), d.getRunState(), p, status);
                })
                .toList();
        return new TopologyVo(sites, nodes, linkQuality());
    }

    private Map<String, MonMetric> latestMap(int hours) {
        Map<String, MonMetric> map = new LinkedHashMap<>();
        for (MonMetric m : metricRepository.findLatestSince(LocalDateTime.now().minusHours(hours))) {
            String key = m.getDeviceId() + ":" + m.getMetricCode();
            MonMetric old = map.get(key);
            if (old == null || m.getCollectTime().isAfter(old.getCollectTime())) {
                map.put(key, m);
            }
        }
        return map;
    }

    private Double pickMax(Map<String, MonMetric> map, Long aId, Long zId, String code) {
        Double a = valueOf(map.get(aId + ":" + code));
        Double z = valueOf(map.get(zId + ":" + code));
        if (a == null) {
            return z;
        }
        if (z == null) {
            return a;
        }
        return Math.max(a, z);
    }

    private static Double valueOf(MonMetric m) {
        return m == null ? null : m.getMetricValue();
    }

    private Map<String, MonMetricRule> ruleMap() {
        return ruleRepository.findByEnabledOrderByIdAsc(1).stream()
                .collect(Collectors.toMap(MonMetricRule::getMetricCode, Function.identity(), (a, b) -> a));
    }

    private static String breach(MonMetricRule rule, double v) {
        if (rule.getCritMin() != null && v < rule.getCritMin()) {
            return "CRITICAL";
        }
        if (rule.getCritMax() != null && v > rule.getCritMax()) {
            return "CRITICAL";
        }
        if (rule.getWarnMin() != null && v < rule.getWarnMin()) {
            return "WARN";
        }
        if (rule.getWarnMax() != null && v > rule.getWarnMax()) {
            return "WARN";
        }
        return null;
    }

    private String describeBreach(CmDevice device, MonMetricRule rule, double value, String breach) {
        String unit = rule.getUnit() == null ? "" : rule.getUnit();
        String bound;
        if ("CRITICAL".equals(breach)) {
            if (rule.getCritMin() != null && value < rule.getCritMin()) {
                bound = "低于紧急下限 " + trim(rule.getCritMin());
            } else {
                bound = "超过紧急上限 " + trim(rule.getCritMax());
            }
        } else if (rule.getWarnMin() != null && value < rule.getWarnMin()) {
            bound = "低于告警下限 " + trim(rule.getWarnMin());
        } else {
            bound = "超过告警上限 " + trim(rule.getWarnMax());
        }
        String text = device.getDeviceName() + "（" + device.getDeviceCode() + "）" + rule.getMetricName()
                + " " + rule.getMetricCode() + "=" + trim(value) + unit + "，" + bound + unit + "，请关注";
        return text.length() > 500 ? text.substring(0, 500) : text;
    }

    private static String trim(Double v) {
        if (v == null) {
            return "—";
        }
        if (v == Math.rint(v)) {
            return String.valueOf(v.longValue());
        }
        return String.valueOf(round2(v));
    }

    private MetricValueVo toValueVo(MonMetric m, MonMetricRule rule) {
        String status = "NORMAL";
        if (rule != null) {
            String breach = breach(rule, m.getMetricValue());
            if (breach != null) {
                status = "CRITICAL".equals(breach) ? "CRITICAL" : "WARN";
            }
        }
        return new MetricValueVo(m.getMetricCode(),
                rule == null ? m.getMetricCode() : rule.getMetricName(),
                rule == null ? m.getUnit() : rule.getUnit(),
                round3(m.getMetricValue()), m.getCollectTime(), status,
                rule == null ? null : rule.getWarnMin(),
                rule == null ? null : rule.getWarnMax(),
                rule == null ? null : rule.getCritMin(),
                rule == null ? null : rule.getCritMax());
    }

    private MetricRuleVo toRuleVo(MonMetricRule r) {
        return new MetricRuleVo(r.getId(), r.getMetricCode(), r.getMetricName(), r.getUnit(),
                r.getWarnMin(), r.getWarnMax(), r.getCritMin(), r.getCritMax(),
                r.getWarnLevel(), r.getCritLevel(), r.getAlarmType(), r.getEnabled(), r.getRemark());
    }

    private static int clampHours(int hours) {
        return Math.min(Math.max(hours, 1), 168);
    }

    private static boolean isBlank(String s) {
        return s == null || s.trim().isEmpty();
    }

    private static Double round2(Double v) {
        return v == null ? null : Math.round(v * 100.0) / 100.0;
    }

    private static Double round3(Double v) {
        return v == null ? null : Math.round(v * 1000.0) / 1000.0;
    }
}