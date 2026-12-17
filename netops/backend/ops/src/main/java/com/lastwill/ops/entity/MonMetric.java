package com.lastwill.ops.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/** 设备指标时序采样，一行一个指标点。 */
@Getter
@Setter
@Entity
@Table(name = "mon_metric")
public class MonMetric {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long deviceId;

    private String metricCode;

    private Double metricValue;

    private String unit;

    private LocalDateTime collectTime;

    private String source;

    @Column(insertable = false, updatable = false)
    private LocalDateTime createTime;

}