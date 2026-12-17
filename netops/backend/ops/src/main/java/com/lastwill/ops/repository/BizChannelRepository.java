package com.lastwill.ops.repository;

import com.lastwill.ops.entity.BizChannel;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface BizChannelRepository extends JpaRepository<BizChannel, Long> {

    @Query("select c from BizChannel c where c.deleted = 0 order by c.id asc")
    List<BizChannel> findActive();

    Optional<BizChannel> findByIdAndDeleted(Long id, Integer deleted);

    Optional<BizChannel> findByChannelNo(String channelNo);

    @Query("select c from BizChannel c where c.deleted = 0"
            + " and (c.aDeviceId in (:deviceIds) or c.zDeviceId in (:deviceIds)) order by c.id asc")
    List<BizChannel> findActiveByDeviceIds(@Param("deviceIds") List<Long> deviceIds);

    @Query("select count(c) > 0 from BizChannel c where c.deleted = 0"
            + " and (c.aDeviceId = :deviceId or c.zDeviceId = :deviceId)")
    boolean existsByDevice(@Param("deviceId") Long deviceId);

}