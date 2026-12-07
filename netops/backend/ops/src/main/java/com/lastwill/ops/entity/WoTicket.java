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
@Table(name = "wo_ticket")
public class WoTicket {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String ticketNo;

    private String title;

    private Long alarmId;

    private String level;

    private String status = "PENDING_DISPATCH";

    private Long teamId;

    private Long assigneeId;

    private Long creatorId;

    private LocalDateTime deadlineTime;

    private LocalDateTime dispatchTime;

    private LocalDateTime submitTime;

    private LocalDateTime closeTime;

    private String faultCause;

    private String handleDesc;

    private Integer recoverFlag = 0;

    private Integer deleted = 0;

    @Column(insertable = false, updatable = false)
    private LocalDateTime createTime;

    @Column(insertable = false, updatable = false)
    private LocalDateTime updateTime;

}