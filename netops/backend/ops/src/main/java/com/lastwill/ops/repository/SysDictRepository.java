package com.lastwill.ops.repository;

import com.lastwill.ops.entity.SysDict;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface SysDictRepository extends JpaRepository<SysDict, Long> {

    List<SysDict> findByDictTypeAndDeletedOrderBySortNoAsc(String dictType, Integer deleted);

    List<SysDict> findByDeletedOrderByDictTypeAscSortNoAscIdAsc(Integer deleted);

    Optional<SysDict> findByIdAndDeleted(Long id, Integer deleted);

    /** uk_dict(dict_type, dict_code) 全局唯一（含已逻辑删除的记录）。 */
    Optional<SysDict> findByDictTypeAndDictCode(String dictType, String dictCode);
}