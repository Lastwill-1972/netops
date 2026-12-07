package com.lastwill.ops.service;

import tools.jackson.core.type.TypeReference;
import com.lastwill.ops.entity.SysDict;
import com.lastwill.ops.repository.SysDictRepository;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** 字典只读查询：类型、告警级别、故障原因这些取值以库里的 sys_dict 为准，代码里不写死。 */
@Service
public class DictService {

    private static final String KEY = "netops:cache:dict:";
    private static final Duration TTL = Duration.ofMinutes(5);
    private static final TypeReference<List<SysDict>> TYPE = new TypeReference<>() { };

    private final SysDictRepository dictRepository;
    private final CacheService cacheService;

    public DictService(SysDictRepository dictRepository, CacheService cacheService) {
        this.dictRepository = dictRepository;
        this.cacheService = cacheService;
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
}