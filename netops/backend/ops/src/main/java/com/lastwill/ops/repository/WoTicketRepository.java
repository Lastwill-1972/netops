package com.lastwill.ops.repository;

import com.lastwill.ops.entity.WoTicket;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface WoTicketRepository extends JpaRepository<WoTicket, Long> {

    boolean existsByTicketNo(String ticketNo);

    Optional<WoTicket> findByIdAndDeleted(Long id, Integer deleted);

    boolean existsByTeamIdAndDeleted(Long teamId, Integer deleted);

    List<WoTicket> findByDeletedAndCreateTimeGreaterThanEqualOrderByIdAsc(Integer deleted, LocalDateTime from);

    @Query("""
            select t from WoTicket t
            where t.deleted = 0
              and (:status = '' or t.status = :status)
              and (:level = '' or t.level = :level)
              and (:teamId is null or t.teamId = :teamId)
              and (:assigneeId is null or t.assigneeId = :assigneeId)
              and (:kw = '' or t.ticketNo like concat('%', :kw, '%') or t.title like concat('%', :kw, '%'))
            order by t.id desc
            """)
    Page<WoTicket> search(@Param("status") String status,
                          @Param("level") String level,
                          @Param("teamId") Long teamId,
                          @Param("assigneeId") Long assigneeId,
                          @Param("kw") String kw,
                          Pageable pageable);
}