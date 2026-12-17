package com.lastwill.ops.service;

import com.lastwill.ops.common.BizException;
import com.lastwill.ops.dto.BizChannelReq;
import com.lastwill.ops.dto.BizChannelVo;
import com.lastwill.ops.entity.BizChannel;
import com.lastwill.ops.entity.CmDevice;
import com.lastwill.ops.repository.BizChannelRepository;
import com.lastwill.ops.repository.CmDeviceRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/** 业务通道台账：记录业务类型、起止设备、重要级别与运行状态，供拓扑与故障影响范围估计使用。 */
@Service
public class ChannelService {

    private static final Set<String> IMPORTANCE = Set.of("CRITICAL", "MAJOR", "MINOR");
    private static final Set<String> STATUSES = Set.of("NORMAL", "DEGRADED", "INTERRUPTED");

    private final BizChannelRepository channelRepository;
    private final CmDeviceRepository deviceRepository;
    private final OpLogService opLogService;

    public ChannelService(BizChannelRepository channelRepository,
                          CmDeviceRepository deviceRepository,
                          OpLogService opLogService) {
        this.channelRepository = channelRepository;
        this.deviceRepository = deviceRepository;
        this.opLogService = opLogService;
    }

    public List<BizChannelVo> list() {
        Map<Long, CmDevice> devices = deviceRepository.findByDeletedOrderByIdAsc(0).stream()
                .collect(Collectors.toMap(CmDevice::getId, Function.identity()));
        return channelRepository.findActive().stream().map(c -> toVo(c, devices)).toList();
    }

    @Transactional
    public BizChannelVo create(BizChannelReq req) {
        validate(req);
        if (channelRepository.findByChannelNo(req.channelNo().trim()).isPresent()) {
            throw new BizException("通道编号已存在：" + req.channelNo().trim());
        }
        BizChannel c = new BizChannel();
        apply(c, req);
        c = channelRepository.save(c);
        opLogService.record("channel", "create", c.getId(), "新增业务通道 " + c.getChannelNo() + "：" + c.getChannelName());
        return toVo(c, deviceMap());
    }

    @Transactional
    public BizChannelVo update(Long id, BizChannelReq req) {
        validate(req);
        BizChannel c = channelRepository.findByIdAndDeleted(id, 0)
                .orElseThrow(() -> new BizException(404, "业务通道不存在"));
        String no = req.channelNo().trim();
        channelRepository.findByChannelNo(no).ifPresent(other -> {
            if (!other.getId().equals(id)) {
                throw new BizException("通道编号已存在：" + no);
            }
        });
        apply(c, req);
        c = channelRepository.save(c);
        opLogService.record("channel", "update", c.getId(), "修改业务通道 " + c.getChannelNo() + "：" + c.getChannelName());
        return toVo(c, deviceMap());
    }

    @Transactional
    public void delete(Long id) {
        BizChannel c = channelRepository.findByIdAndDeleted(id, 0)
                .orElseThrow(() -> new BizException(404, "业务通道不存在"));
        c.setDeleted(1);
        channelRepository.save(c);
        opLogService.record("channel", "delete", c.getId(), "删除业务通道 " + c.getChannelNo() + "：" + c.getChannelName());
    }

    private void validate(BizChannelReq req) {
        if (req.aDeviceId().equals(req.zDeviceId())) {
            throw new BizException("业务通道的 A/Z 两端不能是同一台设备");
        }
        if (req.importance() != null && !req.importance().isBlank() && !IMPORTANCE.contains(req.importance())) {
            throw new BizException("重要级别只能是 CRITICAL / MAJOR / MINOR");
        }
        if (req.status() != null && !req.status().isBlank() && !STATUSES.contains(req.status())) {
            throw new BizException("通道状态只能是 NORMAL / DEGRADED / INTERRUPTED");
        }
        deviceRepository.findByIdAndDeleted(req.aDeviceId(), 0)
                .orElseThrow(() -> new BizException("A 端设备不存在：" + req.aDeviceId()));
        deviceRepository.findByIdAndDeleted(req.zDeviceId(), 0)
                .orElseThrow(() -> new BizException("Z 端设备不存在：" + req.zDeviceId()));
    }

    private void apply(BizChannel c, BizChannelReq req) {
        c.setChannelNo(req.channelNo().trim());
        c.setChannelName(req.channelName().trim());
        c.setChannelType(req.channelType().trim());
        c.setADeviceId(req.aDeviceId());
        c.setZDeviceId(req.zDeviceId());
        c.setBandwidth(req.bandwidth() == null ? null : req.bandwidth().trim());
        c.setImportance(req.importance() == null || req.importance().isBlank() ? "MAJOR" : req.importance());
        c.setStatus(req.status() == null || req.status().isBlank() ? "NORMAL" : req.status());
        c.setOwnerDept(req.ownerDept() == null ? null : req.ownerDept().trim());
        c.setRemark(req.remark());
    }

    private Map<Long, CmDevice> deviceMap() {
        return deviceRepository.findByDeletedOrderByIdAsc(0).stream()
                .collect(Collectors.toMap(CmDevice::getId, Function.identity()));
    }

    private static BizChannelVo toVo(BizChannel c, Map<Long, CmDevice> devices) {
        CmDevice a = devices.get(c.getADeviceId());
        CmDevice z = devices.get(c.getZDeviceId());
        return new BizChannelVo(c.getId(), c.getChannelNo(), c.getChannelName(), c.getChannelType(),
                c.getADeviceId(), a == null ? "—" : a.getDeviceCode(), a == null ? "—" : a.getDeviceName(),
                c.getZDeviceId(), z == null ? "—" : z.getDeviceCode(), z == null ? "—" : z.getDeviceName(),
                c.getBandwidth(), c.getImportance(), c.getStatus(), c.getOwnerDept(), c.getRemark());
    }
}