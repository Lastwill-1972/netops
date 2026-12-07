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
@Table(name = "wo_ticket_transition")
public class WoTicketTransition {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String fromStatus;

    private String toStatus;

    private String actionCode;

    private String actionName;

    private String roleCodes;

    private Integer enabled = 1;

    private Integer sortNo = 0;

}