package com.lastwill.ops.repository;

import com.lastwill.ops.entity.MonMetricRule;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface MonMetricRuleRepository extends JpaRepository<MonMetricRule, Long> {

    List<MonMetricRule> findByEnabledOrderByIdAsc(Integer enabled);

    Optional<MonMetricRule> findByMetricCode(String metricCode);

}