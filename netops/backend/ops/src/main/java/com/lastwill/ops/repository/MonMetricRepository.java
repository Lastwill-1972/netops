package com.lastwill.ops.repository;

import com.lastwill.ops.entity.MonMetric;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface MonMetricRepository extends JpaRepository<MonMetric, Long> {

    List<MonMetric> findByDeviceIdAndMetricCodeAndCollectTimeGreaterThanEqualOrderByCollectTimeAsc(
            Long deviceId, String metricCode, LocalDateTime from);

    /** 每个设备每个指标取 id 最大的一行作为最近采样（采样按时间升序写入）。 */
    @Query("select m from MonMetric m where m.id in ("
            + "select max(x.id) from MonMetric x where x.collectTime >= :from group by x.deviceId, x.metricCode)")
    List<MonMetric> findLatestSince(@Param("from") LocalDateTime from);

    long countByCollectTimeGreaterThanEqual(LocalDateTime from);

}