package com.lastwill.ops.repository;

import com.lastwill.ops.entity.WoTicketTransition;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface WoTicketTransitionRepository extends JpaRepository<WoTicketTransition, Long> {

    List<WoTicketTransition> findByFromStatusAndEnabledOrderBySortNoAsc(String fromStatus, Integer enabled);

    Optional<WoTicketTransition> findByFromStatusAndActionCodeAndEnabled(String fromStatus, String actionCode, Integer enabled);
}