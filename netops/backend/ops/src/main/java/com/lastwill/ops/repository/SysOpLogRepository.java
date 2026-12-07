package com.lastwill.ops.repository;

import com.lastwill.ops.entity.SysOpLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SysOpLogRepository extends JpaRepository<SysOpLog, Long> {

    Page<SysOpLog> findAllByOrderByIdDesc(Pageable pageable);

    Page<SysOpLog> findByModuleOrderByIdDesc(String module, Pageable pageable);
}