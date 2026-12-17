package com.lastwill.ops.service;

import com.lastwill.ops.common.BizException;
import com.lastwill.ops.dto.ImpactVo;
import com.lastwill.ops.dto.LinkQualityVo;
import com.lastwill.ops.entity.AlAlarm;
import com.lastwill.ops.entity.BizChannel;
import com.lastwill.ops.entity.CmDevice;
import com.lastwill.ops.entity.CmLink;
import com.lastwill.ops.entity.CmSite;
import com.lastwill.ops.repository.AlAlarmRepository;
import com.lastwill.ops.repository.BizChannelRepository;
import com.lastwill.ops.repository.CmDeviceRepository;
import com.lastwill.ops.repository.CmLinkRepository;
import com.lastwill.ops.repository.CmSiteRepository;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 故障影响范围估计：以告警设备为源点，一跳拓扑内的设备、链路和业务通道都算受影响对象。
 * 属于规则化的定位线索，不依赖大模型，保证秒级返回。
 */
@Service
public class ImpactService {

    private final AlAlarmRepository alarmRepository;
    private final CmDeviceRepository deviceRepository;
    private final CmSiteRepository siteRepository;
    private final CmLinkRepository linkRepository;
    private final BizChannelRepository channelRepository;
    private final MetricService metricService;

    public ImpactService(AlAlarmRepository alarmRepository,
                         CmDeviceRepository deviceRepository,
                         CmSiteRepository siteRepository,
                         CmLinkRepository linkRepository,
                         BizChannelRepository channelRepository,
                         MetricService metricService) {
        this.alarmRepository = alarmRepository;
        this.deviceRepository = deviceRepository;
        this.siteRepository = siteRepository;
        this.linkRepository = linkRepository;
        this.channelRepository = channelRepository;
        this.metricService = metricService;
    }

    public ImpactVo impact(Long alarmId) {
        AlAlarm alarm = alarmRepository.findById(alarmId)
                .orElseThrow(() -> new BizException(404, "告警不存在"));
        CmDevice source = deviceRepository.findByIdAndDeleted(alarm.getDeviceId(), 0)
                .orElseThrow(() -> new BizException(404, "告警关联的设备不存在或已删除"));

        Map<Long, CmDevice> devices = deviceRepository.findByDeletedOrderByIdAsc(0).stream()
                .collect(Collectors.toMap(CmDevice::getId, Function.identity()));
        Map<Long, CmSite> sites = new HashMap<>();
        for (CmSite s : siteRepository.findByDeleted(0)) {
            sites.put(s.getId(), s);
        }
        Map<Long, Long> pending = new HashMap<>();
        for (Object[] row : alarmRepository.countActiveGroupByDevice()) {
            pending.put((Long) row[0], ((Number) row[1]).longValue());
        }

        List<CmLink> links = linkRepository.findActive();
        Set<Long> neighborIds = new LinkedHashSet<>();
        List<CmLink> directLinks = new ArrayList<>();
        List<CmLink> cascadeLinks = new ArrayList<>();
        for (CmLink l : links) {
            boolean touchesA = l.getADeviceId().equals(source.getId());
            boolean touchesZ = l.getZDeviceId().equals(source.getId());
            if (touchesA || touchesZ) {
                directLinks.add(l);
                Long other = touchesA ? l.getZDeviceId() : l.getADeviceId();
                if (devices.containsKey(other)) {
                    neighborIds.add(other);
                }
            }
        }
        for (CmLink l : links) {
            if (directLinks.contains(l)) {
                continue;
            }
            boolean aNeighbor = neighborIds.contains(l.getADeviceId());
            boolean zNeighbor = neighborIds.contains(l.getZDeviceId());
            if (aNeighbor || zNeighbor) {
                cascadeLinks.add(l);
            }
        }

        Map<Long, LinkQualityVo> quality = metricService.linkQuality().stream()
                .collect(Collectors.toMap(LinkQualityVo::linkId, Function.identity(), (a, b) -> a));

        List<ImpactVo.ImpactDevice> impactDevices = new ArrayList<>();
        impactDevices.add(deviceVo(source, sites.get(source.getSiteId()), "故障源设备", pending));
        for (Long id : neighborIds) {
            CmDevice d = devices.get(id);
            if (d != null) {
                impactDevices.add(deviceVo(d, sites.get(d.getSiteId()), "直连受影响设备", pending));
            }
        }

        List<ImpactVo.ImpactLink> impactLinks = new ArrayList<>();
        for (CmLink l : directLinks) {
            impactLinks.add(linkVo(l, devices, quality, "直连链路"));
        }
        for (CmLink l : cascadeLinks) {
            impactLinks.add(linkVo(l, devices, quality, "关联波及链路"));
        }

        List<Long> affectedIds = new ArrayList<>();
        affectedIds.add(source.getId());
        affectedIds.addAll(neighborIds);
        List<BizChannel> channelEntities = channelRepository.findActiveByDeviceIds(affectedIds);
        List<ImpactVo.ImpactChannel> impactChannels = channelEntities.stream().map(c -> {
            boolean onSource = c.getADeviceId().equals(source.getId()) || c.getZDeviceId().equals(source.getId());
            CmDevice a = devices.get(c.getADeviceId());
            CmDevice z = devices.get(c.getZDeviceId());
            return new ImpactVo.ImpactChannel(c.getId(), c.getChannelNo(), c.getChannelName(), c.getChannelType(),
                    a == null ? "—" : a.getDeviceCode(), z == null ? "—" : z.getDeviceCode(),
                    c.getImportance(), c.getStatus(), onSource ? "源设备承载" : "直连设备承载");
        }).toList();

        long criticalChannels = impactChannels.stream()
                .filter(c -> "CRITICAL".equals(c.importance()) || "INTERRUPTED".equals(c.status()))
                .count();
        String summary = source.getDeviceName() + "（" + source.getDeviceCode() + "）发生 "
                + alarm.getAlarmLevel() + " 级告警，估计影响 " + impactDevices.size() + " 台设备、"
                + impactLinks.size() + " 条链路、" + impactChannels.size() + " 条业务通道"
                + (criticalChannels > 0 ? "（其中 " + criticalChannels + " 条为关键/中断通道）" : "") + "。";

        return new ImpactVo(alarm.getId(), alarm.getAlarmNo(), alarm.getAlarmLevel(), alarm.getContent(),
                source.getId(), source.getDeviceCode(), source.getDeviceName(), summary,
                impactDevices, impactLinks, impactChannels);
    }

    private static ImpactVo.ImpactDevice deviceVo(CmDevice d, CmSite site, String relation, Map<Long, Long> pending) {
        return new ImpactVo.ImpactDevice(d.getId(), d.getDeviceCode(), d.getDeviceName(),
                site == null ? "—" : site.getSiteName(), relation, pending.getOrDefault(d.getId(), 0L));
    }

    private static ImpactVo.ImpactLink linkVo(CmLink l, Map<Long, CmDevice> devices,
                                              Map<Long, LinkQualityVo> quality, String relation) {
        CmDevice a = devices.get(l.getADeviceId());
        CmDevice z = devices.get(l.getZDeviceId());
        LinkQualityVo q = quality.get(l.getId());
        return new ImpactVo.ImpactLink(l.getId(), l.getLinkCode(),
                a == null ? "—" : a.getDeviceCode(), z == null ? "—" : z.getDeviceCode(),
                relation,
                q == null ? "UNKNOWN" : q.levelCode(),
                q == null ? "未知" : q.levelLabel(),
                q == null ? null : q.score());
    }
}