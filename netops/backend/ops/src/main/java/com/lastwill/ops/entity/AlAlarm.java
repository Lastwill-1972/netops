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

@Getter
@Setter
@Entity
@Table(name = "al_alarm")
public class AlAlarm {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String alarmNo;

    private Long deviceId;

    private String alarmType;

    private String alarmLevel;

    private String content;

    private LocalDateTime occurTime;

    private LocalDateTime clearTime;

    private String source;

    private String dedupeKey;

    private String status = "NEW";

    private Long ticketId;

    @Column(insertable = false, updatable = false)
    private LocalDateTime createTime;

}