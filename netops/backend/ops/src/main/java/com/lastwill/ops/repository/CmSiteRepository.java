package com.lastwill.ops.repository;

import com.lastwill.ops.entity.CmSite;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface CmSiteRepository extends JpaRepository<CmSite, Long> {

    /** 关键词同时匹配编码和名称；kw 传空串表示不过滤。 */
    @Query("select s from CmSite s where s.deleted = 0"
            + " and (:kw = '' or s.siteCode like concat('%', :kw, '%')"
            + " or s.siteName like concat('%', :kw, '%'))")
    Page<CmSite> search(@Param("kw") String kw, Pageable pageable);

    Optional<CmSite> findByIdAndDeleted(Long id, Integer deleted);

    Optional<CmSite> findBySiteCodeAndDeleted(String siteCode, Integer deleted);

    boolean existsBySiteCodeAndDeleted(String siteCode, Integer deleted);

    /** 编码在 uk_site_code 上全局唯一（含已删记录），建站前按它判断要不要复活旧记录。 */
    java.util.Optional<CmSite> findBySiteCode(String siteCode);

    java.util.List<CmSite> findByDeleted(Integer deleted);
}