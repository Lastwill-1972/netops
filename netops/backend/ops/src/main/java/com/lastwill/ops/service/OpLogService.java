package com.lastwill.ops.service;

import com.lastwill.ops.entity.SysOpLog;
import com.lastwill.ops.repository.SysOpLogRepository;
import com.lastwill.ops.security.AuthContext;
import com.lastwill.ops.security.CurrentUser;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * 操作日志。改台账的地方显式调一次 record()，不玩 AOP：谁在哪一行写的日志，翻代码就能看见。
 */
@Service
public class OpLogService {

    private static final Logger log = LoggerFactory.getLogger(OpLogService.class);

    private final SysOpLogRepository opLogRepository;

    public OpLogService(SysOpLogRepository opLogRepository) {
        this.opLogRepository = opLogRepository;
    }

    public void record(String module, String action, Object targetId, String detail) {
        try {
            SysOpLog entity = new SysOpLog();
            CurrentUser user = AuthContext.get();
            if (user != null) {
                entity.setUserId(user.userId());
                entity.setUsername(user.username());
                entity.setRealName(user.realName());
            }
            entity.setModule(module);
            entity.setAction(action);
            entity.setTargetId(targetId == null ? null : String.valueOf(targetId));
            entity.setDetail(detail);
            entity.setIp(currentIp());
            opLogRepository.save(entity);
        } catch (RuntimeException e) {
            // 日志写失败不能把业务带崩，只记一笔到应用日志
            log.warn("操作日志写入失败 module={} action={}", module, action, e);
        }
    }

    public Page<SysOpLog> page(String module, int page, int size) {
        PageRequest request = PageRequest.of(Math.max(page, 1) - 1, Math.min(Math.max(size, 1), 100));
        if (module == null || module.isBlank()) {
            return opLogRepository.findAllByOrderByIdDesc(request);
        }
        return opLogRepository.findByModuleOrderByIdDesc(module, request);
    }

    private String currentIp() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            HttpServletRequest request = attrs.getRequest();
            String forwarded = request.getHeader("X-Forwarded-For");
            if (forwarded != null && !forwarded.isBlank()) {
                return forwarded.split(",")[0].trim();
            }
            return request.getRemoteAddr();
        }
        return null;
    }
}