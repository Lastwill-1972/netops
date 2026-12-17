package com.lastwill.ops.repository;

import com.lastwill.ops.entity.InspectionRecord;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface InspectionRecordRepository extends JpaRepository<InspectionRecord, Long> {

    List<InspectionRecord> findTop200ByOrderByExecuteTimeDescIdDesc();

    List<InspectionRecord> findByPlanIdOrderByExecuteTimeDescIdDesc(Long planId);

    InspectionRecord findFirstByPlanIdOrderByExecuteTimeDescIdDesc(Long planId);

}