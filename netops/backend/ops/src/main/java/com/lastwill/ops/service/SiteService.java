package com.lastwill.ops.service;

import tools.jackson.core.type.TypeReference;
import com.lastwill.ops.common.BizException;
import com.lastwill.ops.common.PageResult;
import com.lastwill.ops.dto.SiteReq;
import com.lastwill.ops.entity.CmDevice;
import com.lastwill.ops.entity.CmSite;
import com.lastwill.ops.repository.CmDeviceRepository;
import com.lastwill.ops.repository.CmSiteRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.util.List;
import java.util.Optional;

@Service
public class SiteService {

    private static final String KEY = "netops:cache:sites:";
    private static final Duration TTL = Duration.ofMinutes(1);
    private static final TypeReference<List<CmSite>> TYPE = new TypeReference<>() { };

    private final CmSiteRepository siteRepository;
    private final CmDeviceRepository deviceRepository;
    private final DictService dictService;
    private final OpLogService opLogService;
    private final CacheService cacheService;

    public SiteService(CmSiteRepository siteRepository,
                       CmDeviceRepository deviceRepository,
                       DictService dictService,
                       OpLogService opLogService,
                       CacheService cacheService) {
        this.siteRepository = siteRepository;
        this.deviceRepository = deviceRepository;
        this.dictService = dictService;
        this.opLogService = opLogService;
        this.cacheService = cacheService;
    }

    public PageResult<CmSite> page(String kw, int page, int size) {
        int current = Math.max(page, 1);
        int rows = Math.min(Math.max(size, 1), 100);
        Page<CmSite> result = siteRepository.search(kw == null ? "" : kw.trim(),
                PageRequest.of(current - 1, rows));
        return new PageResult<>(result.getTotalElements(), current, rows, result.getContent());
    }

    /** 下拉用全量站点：读多写极少，缓存一分钟，写操作时用版本号整体失效。 */
    public List<CmSite> all() {
        String key = cacheService.versioned(KEY, "all", "sites");
        List<CmSite> cached = cacheService.get(key, TYPE).orElse(null);
        if (cached != null) {
            return cached;
        }
        List<CmSite> rows = siteRepository.findByDeleted(0);
        cacheService.put(key, rows, TTL);
        return rows;
    }

    @Transactional
    public CmSite create(SiteReq req) {
        if (!dictService.has("site_type", req.siteType())) {
            throw new BizException("站点类型不在字典里：" + req.siteType());
        }
        // 编码在 uk_site_code 上全局唯一且不区分删除标记：同编码的旧记录还在，就直接复活它，
        // 否则 insert 会撞唯一键（逻辑删除后编码并没有真正释放）。
        Optional<CmSite> existing = siteRepository.findBySiteCode(req.siteCode().trim());
        if (existing.isPresent() && existing.get().getDeleted() == 0) {
            throw new BizException("站点编码已存在：" + req.siteCode());
        }
        CmSite site = existing.orElseGet(CmSite::new);
        apply(site, req);
        site.setDeleted(0);
        site = siteRepository.save(site);
        opLogService.record("site", "create", site.getId(), "新增站点 " + site.getSiteCode() + " " + site.getSiteName());
        cacheService.bump("sites");
        return site;
    }

    @Transactional
    public CmSite update(Long id, SiteReq req) {
        CmSite site = siteRepository.findByIdAndDeleted(id, 0)
                .orElseThrow(() -> new BizException(404, "站点不存在"));
        if (!site.getSiteCode().equals(req.siteCode()) && siteRepository.existsBySiteCodeAndDeleted(req.siteCode(), 0)) {
            throw new BizException("站点编码已存在：" + req.siteCode());
        }
        if (!dictService.has("site_type", req.siteType())) {
            throw new BizException("站点类型不在字典里：" + req.siteType());
        }
        apply(site, req);
        site = siteRepository.save(site);
        opLogService.record("site", "update", site.getId(), "修改站点 " + site.getSiteCode());
        cacheService.bump("sites");
        return site;
    }

    @Transactional
    public void delete(Long id) {
        CmSite site = siteRepository.findByIdAndDeleted(id, 0)
                .orElseThrow(() -> new BizException(404, "站点不存在"));
        List<CmDevice> devices = deviceRepository.findBySiteIdAndDeleted(id, 0);
        if (!devices.isEmpty()) {
            throw new BizException("该站点下还有 " + devices.size() + " 台设备，请先删设备再删站点");
        }
        site.setDeleted(1);
        siteRepository.save(site);
        opLogService.record("site", "delete", site.getId(), "删除站点 " + site.getSiteCode() + " " + site.getSiteName());
        cacheService.bump("sites");
    }

    private void apply(CmSite site, SiteReq req) {
        site.setSiteCode(req.siteCode().trim());
        site.setSiteName(req.siteName().trim());
        site.setSiteType(req.siteType());
        site.setAddress(req.address());
        site.setRemark(req.remark());
    }
}