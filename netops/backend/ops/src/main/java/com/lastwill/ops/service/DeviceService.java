package com.lastwill.ops.service;

import com.lastwill.ops.common.BizException;
import com.lastwill.ops.common.PageResult;
import com.lastwill.ops.dto.DeviceReq;
import com.lastwill.ops.dto.ImportResult;
import com.lastwill.ops.entity.CmDevice;
import com.lastwill.ops.entity.CmSite;
import com.lastwill.ops.repository.CmDeviceRepository;
import com.lastwill.ops.repository.CmLinkRepository;
import com.lastwill.ops.repository.CmSiteRepository;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

@Service
public class DeviceService {

    private static final String[] HEADERS = {"设备编码", "设备名称", "站点编码", "设备类型", "厂家", "型号", "IP"};

    private final CmDeviceRepository deviceRepository;
    private final CmSiteRepository siteRepository;
    private final CmLinkRepository linkRepository;
    private final DictService dictService;
    private final OpLogService opLogService;

    public DeviceService(CmDeviceRepository deviceRepository,
                         CmSiteRepository siteRepository,
                         CmLinkRepository linkRepository,
                         DictService dictService,
                         OpLogService opLogService) {
        this.deviceRepository = deviceRepository;
        this.siteRepository = siteRepository;
        this.linkRepository = linkRepository;
        this.dictService = dictService;
        this.opLogService = opLogService;
    }

    public PageResult<CmDevice> page(String kw, Long siteId, String deviceType, int page, int size) {
        int current = Math.max(page, 1);
        int rows = Math.min(Math.max(size, 1), 100);
        Page<CmDevice> result = deviceRepository.search(
                kw == null ? "" : kw.trim(),
                siteId,
                deviceType == null ? "" : deviceType.trim(),
                PageRequest.of(current - 1, rows));
        return new PageResult<>(result.getTotalElements(), current, rows, result.getContent());
    }

    @Transactional
    public CmDevice create(DeviceReq req) {
        Optional<CmDevice> existing = deviceRepository.findByDeviceCode(req.deviceCode().trim());
        if (existing.isPresent() && existing.get().getDeleted() == 0) {
            throw new BizException("设备编码已存在：" + req.deviceCode());
        }
        CmDevice device = existing.orElseGet(CmDevice::new);
        apply(device, req);
        device.setDeleted(0);
        device = deviceRepository.save(device);
        opLogService.record("device", "create", device.getId(), "新增设备 " + device.getDeviceCode() + " " + device.getDeviceName());
        return device;
    }

    @Transactional
    public CmDevice update(Long id, DeviceReq req) {
        CmDevice device = deviceRepository.findByIdAndDeleted(id, 0)
                .orElseThrow(() -> new BizException(404, "设备不存在"));
        if (!device.getDeviceCode().equals(req.deviceCode())
                && deviceRepository.existsByDeviceCodeAndDeleted(req.deviceCode(), 0)) {
            throw new BizException("设备编码已存在：" + req.deviceCode());
        }
        apply(device, req);
        device = deviceRepository.save(device);
        opLogService.record("device", "update", device.getId(), "修改设备 " + device.getDeviceCode());
        return device;
    }

    @Transactional
    public void delete(Long id) {
        CmDevice device = deviceRepository.findByIdAndDeleted(id, 0)
                .orElseThrow(() -> new BizException(404, "设备不存在"));
        if (linkRepository.existsByDevice(id)) {
            throw new BizException("该设备上还挂着连接关系，请先删连接再删设备");
        }
        device.setDeleted(1);
        deviceRepository.save(device);
        opLogService.record("device", "delete", device.getId(), "删除设备 " + device.getDeviceCode() + " " + device.getDeviceName());
    }

    /**
     * Excel 导入：先整表校验，全部通过的行才落库。一行只报第一条错误，前端拿去直接列出来。
     */
    @Transactional
    public ImportResult importExcel(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BizException("请选择要导入的文件");
        }
        String filename = file.getOriginalFilename();
        if (filename == null || !filename.toLowerCase().endsWith(".xlsx")) {
            throw new BizException("只支持 .xlsx 文件，请另存为 Excel 工作簿再上传");
        }

        Map<String, Long> siteIdByCode = new HashMap<>();
        for (CmSite site : siteRepository.findByDeleted(0)) {
            siteIdByCode.put(site.getSiteCode(), site.getId());
        }
        Set<String> deviceTypes = dictService.codes("device_type");
        // 编码全局唯一（含已删记录）：文件里命中已删设备时直接复活那一行，而不是报「已存在」
        Map<String, CmDevice> deviceByCode = new HashMap<>();
        for (CmDevice device : deviceRepository.findAllForImport()) {
            deviceByCode.put(device.getDeviceCode(), device);
        }

        List<ImportResult.RowError> errors = new ArrayList<>();
        List<CmDevice> toSave = new ArrayList<>();
        int total = 0;
        int revived = 0;

        try (InputStream in = file.getInputStream(); Workbook workbook = new XSSFWorkbook(in)) {
            Sheet sheet = workbook.getSheetAt(0);
            DataFormatter formatter = new DataFormatter();
            for (int i = 1; i <= sheet.getLastRowNum(); i++) {
                Row row = sheet.getRow(i);
                if (row == null) {
                    continue;
                }
                String code = cell(formatter, row, 0);
                String name = cell(formatter, row, 1);
                String siteCode = cell(formatter, row, 2);
                String deviceType = cell(formatter, row, 3);
                if (code.isEmpty() && name.isEmpty() && siteCode.isEmpty() && deviceType.isEmpty()) {
                    continue;
                }
                total++;
                int lineNo = i + 1;
                if (code.isEmpty()) {
                    errors.add(new ImportResult.RowError(lineNo, "设备编码不能为空"));
                    continue;
                }
                if (name.isEmpty()) {
                    errors.add(new ImportResult.RowError(lineNo, "设备名称不能为空"));
                    continue;
                }
                if (!siteIdByCode.containsKey(siteCode)) {
                    errors.add(new ImportResult.RowError(lineNo, "站点编码不存在：" + siteCode));
                    continue;
                }
                if (!deviceTypes.contains(deviceType)) {
                    errors.add(new ImportResult.RowError(lineNo, "设备类型不在字典里：" + deviceType));
                    continue;
                }
                CmDevice device = deviceByCode.get(code);
                if (device != null && device.getDeleted() == 0) {
                    errors.add(new ImportResult.RowError(lineNo, "设备编码已存在：" + code));
                    continue;
                }
                boolean isRevive = device != null;
                if (isRevive) {
                    revived++;
                } else {
                    device = new CmDevice();
                }
                device.setDeleted(0);
                device.setDeviceCode(code);
                device.setDeviceName(name);
                device.setSiteId(siteIdByCode.get(siteCode));
                device.setDeviceType(deviceType);
                device.setVendor(emptyToNull(cell(formatter, row, 4)));
                device.setModel(emptyToNull(cell(formatter, row, 5)));
                device.setIp(emptyToNull(cell(formatter, row, 6)));
                deviceByCode.put(code, device);
                toSave.add(device);
            }
        } catch (IOException e) {
            throw new BizException("文件读取失败：" + e.getMessage());
        }

        if (!toSave.isEmpty()) {
            deviceRepository.saveAll(toSave);
        }
        ImportResult result = new ImportResult(total, toSave.size(), errors.size(), errors);
        opLogService.record("import", "import", null,
                "导入设备台账：共 " + total + " 行，成功 " + result.success() + " 条"
                        + (revived > 0 ? "（其中恢复已删设备 " + revived + " 条）" : "")
                        + "，失败 " + result.fail() + " 条");
        return result;
    }

    /** 导入模板的表头，前端下载空模板用。 */
    public List<String> headers() {
        return List.of(HEADERS);
    }

    private String cell(DataFormatter formatter, Row row, int index) {
        return formatter.formatCellValue(row.getCell(index)).trim();
    }

    private String emptyToNull(String value) {
        return value == null || value.isEmpty() ? null : value;
    }

    private void apply(CmDevice device, DeviceReq req) {
        CmSite site = siteRepository.findByIdAndDeleted(req.siteId(), 0)
                .orElseThrow(() -> new BizException("站点不存在：" + req.siteId()));
        if (!dictService.has("device_type", req.deviceType())) {
            throw new BizException("设备类型不在字典里：" + req.deviceType());
        }
        device.setDeviceCode(req.deviceCode().trim());
        device.setDeviceName(req.deviceName().trim());
        device.setSiteId(site.getId());
        device.setDeviceType(req.deviceType());
        device.setVendor(req.vendor());
        device.setModel(req.model());
        device.setIp(req.ip());
        device.setRunState(req.runState() == null || req.runState().isBlank() ? "IN_USE" : req.runState());
        device.setRemark(req.remark());
    }
}