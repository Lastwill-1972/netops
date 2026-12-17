package com.lastwill.ops.repository;

import com.lastwill.ops.entity.CmDevice;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface CmDeviceRepository extends JpaRepository<CmDevice, Long> {

    @Query("select d from CmDevice d where d.deleted = 0"
            + " and (:kw = '' or d.deviceCode like concat('%', :kw, '%')"
            + " or d.deviceName like concat('%', :kw, '%'))"
            + " and (:siteId is null or d.siteId = :siteId)"
            + " and (:deviceType = '' or d.deviceType = :deviceType)")
    Page<CmDevice> search(@Param("kw") String kw,
                          @Param("siteId") Long siteId,
                          @Param("deviceType") String deviceType,
                          Pageable pageable);

    Optional<CmDevice> findByIdAndDeleted(Long id, Integer deleted);

    Optional<CmDevice> findByDeviceCodeAndDeleted(String deviceCode, Integer deleted);

    boolean existsByDeviceCodeAndDeleted(String deviceCode, Integer deleted);

    List<CmDevice> findBySiteIdAndDeleted(Long siteId, Integer deleted);

    /** 编码在 uk_device_code 上全局唯一（含已删记录）。 */
    Optional<CmDevice> findByDeviceCode(String deviceCode);

    /** 导入时一次性取出全部设备（连已删的也取），免得每行都查一次库。 */
    @Query("select d from CmDevice d")
    List<CmDevice> findAllForImport();

    List<CmDevice> findByDeletedOrderByIdAsc(Integer deleted);

    long countByDeleted(Integer deleted);
}