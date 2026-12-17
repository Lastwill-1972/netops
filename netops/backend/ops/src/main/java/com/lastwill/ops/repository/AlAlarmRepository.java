package com.lastwill.ops.repository;

import com.lastwill.ops.entity.AlAlarm;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface AlAlarmRepository extends JpaRepository<AlAlarm, Long> {

    java.util.Optional<AlAlarm> findByAlarmNo(String alarmNo);

    long countByCreateTimeGreaterThanEqual(java.time.LocalDateTime from);

    boolean existsByAlarmNo(String alarmNo);

    Optional<AlAlarm> findFirstByDedupeKeyOrderByIdDesc(String dedupeKey);

    /** 告警列表：状态、级别、设备、告警编号都能单独过滤，传空串表示不限制。 */
    @Query("select a from AlAlarm a where (:status = '' or a.status = :status)"
            + " and (:level = '' or a.alarmLevel = :level)"
            + " and (:deviceId is null or a.deviceId = :deviceId)"
            + " and (:alarmNo = '' or a.alarmNo like concat('%', :alarmNo, '%'))"
            + " order by a.id desc")
    Page<AlAlarm> search(@Param("status") String status,
                         @Param("level") String level,
                         @Param("deviceId") Long deviceId,
                         @Param("alarmNo") String alarmNo,
                         Pageable pageable);

    /** 根因判断用：取 [from, to] 这个时间窗内的告警，按发生时间升序。 */
    java.util.List<AlAlarm> findByOccurTimeBetweenOrderByOccurTimeAsc(java.time.LocalDateTime from,
                                                                      java.time.LocalDateTime to);

    long countBySourceAndCreateTimeGreaterThanEqual(String source, java.time.LocalDateTime from);

    @Query("select a.deviceId, count(a) from AlAlarm a where a.status in ('NEW', 'TICKETED') group by a.deviceId")
    java.util.List<Object[]> countActiveGroupByDevice();
}