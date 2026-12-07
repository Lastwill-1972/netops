package com.lastwill.ops.repository;

import com.lastwill.ops.entity.SysDict;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SysDictRepository extends JpaRepository<SysDict, Long> {

    List<SysDict> findByDictTypeAndDeletedOrderBySortNoAsc(String dictType, Integer deleted);
}