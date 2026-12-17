package com.lastwill.ops.repository;

import com.lastwill.ops.entity.CmLink;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CmLinkRepository extends JpaRepository<CmLink, Long> {

    /**
     * 设备上还挂着连接关系时不许删，否则链路两端指向空气。
     * 用显式 JPQL 而不是派生查询：属性名 aDeviceId/zDeviceId 首字母小写接大写，
     * 派生查询会把它当成 ADeviceId 去找，启动时报 UnknownPathException。
     */
    @Query("select count(c) > 0 from CmLink c where c.deleted = 0"
            + " and (c.aDeviceId = :deviceId or c.zDeviceId = :deviceId)")
    boolean existsByDevice(@Param("deviceId") Long deviceId);

    /** 这些设备之间的连接关系：根因判断只看两端方向，不看带宽和流量。 */
    @Query("select c from CmLink c where c.deleted = 0"
            + " and c.aDeviceId in (:deviceIds) and c.zDeviceId in (:deviceIds)")
    java.util.List<CmLink> findAllBetweenDevices(@Param("deviceIds") java.util.List<Long> deviceIds);

    @Query("select c from CmLink c where c.deleted = 0 order by c.id asc")
    java.util.List<CmLink> findActive();
}