package com.lastwill.ops.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/** 指标阈值规则：上下限均可为空，为空表示该方向不设限。 */
@Getter
@Setter
@Entity
@Table(name = "mon_metric_rule")
public class MonMetricRule {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String metricCode;

    private String metricName;

    private String unit;

    private Double warnMin;

    private Double warnMax;

    private Double critMin;

    private Double critMax;

    private String warnLevel;

    private String critLevel;

    private String alarmType;

    private Integer enabled = 1;

    private String remark;

}