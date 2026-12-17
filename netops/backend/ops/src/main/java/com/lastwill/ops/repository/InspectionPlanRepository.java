package com.lastwill.ops.repository;

import com.lastwill.ops.entity.InspectionPlan;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface InspectionPlanRepository extends JpaRepository<InspectionPlan, Long> {

    @Query("select p from InspectionPlan p where p.deleted = 0 order by p.nextRunDate asc, p.id desc")
    List<InspectionPlan> findActive();

    Optional<InspectionPlan> findByIdAndDeleted(Long id, Integer deleted);

    boolean existsByPlanNo(String planNo);

}