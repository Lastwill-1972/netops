package com.lastwill.ops.repository;

import com.lastwill.ops.entity.SysUser;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface SysUserRepository extends JpaRepository<SysUser, Long> {

    Optional<SysUser> findByUsernameAndDeleted(String username, Integer deleted);

    /** 注册查重：连已逻辑删除的也算，否则复活会撞唯一键。 */
    Optional<SysUser> findByUsername(String username);

    Optional<SysUser> findByIdAndDeleted(Long id, Integer deleted);
}
