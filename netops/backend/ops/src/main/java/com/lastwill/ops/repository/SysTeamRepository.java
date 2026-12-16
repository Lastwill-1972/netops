package com.lastwill.ops.repository;

import com.lastwill.ops.entity.SysTeam;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface SysTeamRepository extends JpaRepository<SysTeam, Long> {

    List<SysTeam> findByDeletedOrderByIdAsc(Integer deleted);

    Optional<SysTeam> findByIdAndDeleted(Long id, Integer deleted);

    /** 班组编码在 uk_team_code 上全局唯一（含已逻辑删除的记录）。 */
    Optional<SysTeam> findByTeamCode(String teamCode);

    boolean existsByTeamCodeAndDeleted(String teamCode, Integer deleted);
}
