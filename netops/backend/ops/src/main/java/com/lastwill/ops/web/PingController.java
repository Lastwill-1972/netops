package com.lastwill.ops.web;

import com.lastwill.ops.common.Result;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 探活接口：只用来确认"服务起来了、统一返回体通了、跨域配好了"。
 */
@RestController
@RequestMapping("/api")
public class PingController {

    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    @GetMapping("/ping")
    public Result<Map<String, Object>> ping() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("app", "ops");
        body.put("status", "up");
        body.put("time", LocalDateTime.now().format(FMT));
        return Result.ok(body);
    }
}
