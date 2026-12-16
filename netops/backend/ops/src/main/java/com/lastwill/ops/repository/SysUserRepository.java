package com.lastwill.ops.repository;

import com.lastwill.ops.entity.SysUser;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface SysUserRepository extends JpaRepository<SysUser, Long> {

    Optional<SysUser> findByUsernameAndDeleted(String username, Integer deleted);

    /** 注册查重：连已逻辑删除的也算，否则复活会撞唯一键。 */
    Optional<SysUser> findByUsername(String username);

    Optional<SysUser> findByIdAndDeleted(Long id, Integer deleted);

    /** 用户管理列表：关键字（登录名/姓名）、角色、班组、启停状态都能单独过滤，传空表示不限制。 */
    @Query("select u from SysUser u where u.deleted = 0"
            + " and (:kw = '' or u.username like concat('%', :kw, '%') or u.realName like concat('%', :kw, '%'))"
            + " and (:roleCode = '' or u.roleCode = :roleCode)"
            + " and (:teamId is null or u.teamId = :teamId)"
            + " and (:status is null or u.status = :status)"
            + " order by u.id asc")
    Page<SysUser> search(@Param("kw") String kw,
                         @Param("roleCode") String roleCode,
                         @Param("teamId") Long teamId,
                         @Param("status") Integer status,
                         Pageable pageable);

    /** 人员目录：仅启用且未删除的账号。 */
    List<SysUser> findByDeletedAndStatusOrderByIdAsc(Integer deleted, Integer status);

    List<SysUser> findByDeletedOrderByIdAsc(Integer deleted);

    long countByTeamIdAndDeleted(Long teamId, Integer deleted);

    long countByRoleCodeAndStatusAndDeleted(String roleCode, Integer status, Integer deleted);
}
