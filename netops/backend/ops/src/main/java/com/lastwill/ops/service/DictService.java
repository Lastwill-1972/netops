package com.lastwill.ops.service;

import tools.jackson.core.type.TypeReference;
import com.lastwill.ops.common.BizException;
import com.lastwill.ops.dto.DictReq;
import com.lastwill.ops.dto.DictTypeVo;
import com.lastwill.ops.entity.SysDict;
import com.lastwill.ops.repository.SysDictRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 字典：业务取值（站点类型、设备类型、告警级别/类型、故障原因）以 sys_dict 为准，代码里不写死。
 * 读接口走 Redis 缓存；后台改字典后立即删掉该类型的缓存键，前端下次请求就能拿到新值。
 */
@Service
public class DictService {

    private static final String KEY = "netops:cache:dict:";
    private static final Duration TTL = Duration.ofMinutes(5);
    private static final TypeReference<List<SysDict>> TYPE = new TypeReference<>() { };
    private static final Map<String, String> TYPE_LABELS = Map.of(
            "site_type", "站点类型",
            "device_type", "设备类型",
            "alarm_type", "告警类型",
            "alarm_level", "告警级别",
            "fault_cause", "故障原因",
            "role", "岗位角色");

    private final SysDictRepository dictRepository;
    private final CacheService cacheService;
    private final OpLogService opLogService;

    public DictService(SysDictRepository dictRepository, CacheService cacheService, OpLogService opLogService) {
        this.dictRepository = dictRepository;
        this.cacheService = cacheService;
        this.opLogService = opLogService;
    }

    public List<SysDict> list(String dictType) {
        String key = KEY + dictType;
        List<SysDict> cached = cacheService.get(key, TYPE).orElse(null);
        if (cached != null) {
            return cached;
        }
        List<SysDict> rows = dictRepository.findByDictTypeAndDeletedOrderBySortNoAsc(dictType, 0);
        cacheService.put(key, rows, TTL);
        return rows;
    }

    public Set<String> codes(String dictType) {
        Set<String> codes = new LinkedHashSet<>();
        for (SysDict dict : list(dictType)) {
            codes.add(dict.getDictCode());
        }
        return codes;
    }

    /** 取字典中文名，查不到就原样返回编码，前端不缺字。 */
    public String label(String dictType, String dictCode) {
        for (SysDict dict : list(dictType)) {
            if (dict.getDictCode().equals(dictCode)) {
                return dict.getDictName();
            }
        }
        return dictCode;
    }

    public boolean has(String dictType, String dictCode) {
        return dictCode != null && codes(dictType).contains(dictCode);
    }

    /** 字典管理页：按类型、关键字过滤全量字典项。 */
    public List<SysDict> all(String kw, String dictType) {
        String keyword = kw == null ? "" : kw.trim().toLowerCase();
        String type = dictType == null ? "" : dictType.trim();
        return dictRepository.findByDeletedOrderByDictTypeAscSortNoAscIdAsc(0).stream()
                .filter(dict -> type.isEmpty() || type.equals(dict.getDictType()))
                .filter(dict -> keyword.isEmpty()
                        || contains(dict.getDictCode(), keyword)
                        || contains(dict.getDictName(), keyword)
                        || contains(dict.getRemark(), keyword))
                .toList();
    }

    /** 按类型分组计数：类型栏用。 */
    public List<DictTypeVo> types() {
        Map<String, Long> counts = new LinkedHashMap<>();
        for (SysDict dict : dictRepository.findByDeletedOrderByDictTypeAscSortNoAscIdAsc(0)) {
            counts.merge(dict.getDictType(), 1L, Long::sum);
        }
        return counts.entrySet().stream()
                .map(e -> new DictTypeVo(e.getKey(), typeLabel(e.getKey()), e.getValue()))
                .toList();
    }

    @Transactional
    public SysDict create(DictReq req) {
        String type = req.dictType().trim();
        String code = req.dictCode().trim();
        SysDict existing = dictRepository.findByDictTypeAndDictCode(type, code).orElse(null);
        if (existing != null && existing.getDeleted() == 0) {
            throw new BizException("该字典类型下编码已存在：" + code);
        }
        SysDict dict = existing != null ? existing : new SysDict();
        dict.setDictType(type);
        dict.setDictCode(code);
        apply(dict, req);
        dict.setDeleted(0);
        dict = dictRepository.save(dict);
        cacheService.evict(KEY + type);
        opLogService.record("dict", "create", dict.getId(),
                "新增字典 " + typeLabel(type) + " · " + dict.getDictName() + "（" + code + "）");
        return dict;
    }

    @Transactional
    public SysDict update(Long id, DictReq req) {
        SysDict dict = dictRepository.findByIdAndDeleted(id, 0)
                .orElseThrow(() -> new BizException(404, "字典项不存在"));
        if (!dict.getDictType().equals(req.dictType().trim()) || !dict.getDictCode().equals(req.dictCode().trim())) {
            throw new BizException("字典类型与编码创建后不可修改，需要调整请删除后重新新增");
        }
        apply(dict, req);
        dict = dictRepository.save(dict);
        cacheService.evict(KEY + dict.getDictType());
        opLogService.record("dict", "update", dict.getId(),
                "修改字典 " + typeLabel(dict.getDictType()) + " · " + dict.getDictName() + "（" + dict.getDictCode() + "）");
        return dict;
    }

    @Transactional
    public void delete(Long id) {
        SysDict dict = dictRepository.findByIdAndDeleted(id, 0)
                .orElseThrow(() -> new BizException(404, "字典项不存在"));
        dict.setDeleted(1);
        dictRepository.save(dict);
        cacheService.evict(KEY + dict.getDictType());
        opLogService.record("dict", "delete", dict.getId(),
                "删除字典 " + typeLabel(dict.getDictType()) + " · " + dict.getDictName() + "（" + dict.getDictCode() + "）");
    }

    public static String typeLabel(String dictType) {
        return TYPE_LABELS.getOrDefault(dictType, dictType);
    }

    private void apply(SysDict dict, DictReq req) {
        dict.setDictName(req.dictName().trim());
        dict.setSortNo(req.sortNo() == null ? 0 : req.sortNo());
        if (req.remark() == null || req.remark().trim().isEmpty()) {
            dict.setRemark(null);
        } else {
            dict.setRemark(req.remark().trim());
        }
    }

    private boolean contains(String value, String keyword) {
        return value != null && value.toLowerCase().contains(keyword);
    }
}