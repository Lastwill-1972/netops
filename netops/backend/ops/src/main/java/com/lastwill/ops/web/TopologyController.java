package com.lastwill.ops.web;

import com.lastwill.ops.common.Result;
import com.lastwill.ops.dto.TopologyVo;
import com.lastwill.ops.security.Perms;
import com.lastwill.ops.security.RequirePerm;
import com.lastwill.ops.service.MetricService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/topology")
public class TopologyController {

    private final MetricService metricService;

    public TopologyController(MetricService metricService) {
        this.metricService = metricService;
    }

    /** 拓扑数据：站点、设备节点（含未闭环告警数）与连接关系（含链路质量评分）。 */
    @GetMapping
    @RequirePerm(Perms.DEVICE_VIEW)
    public Result<TopologyVo> topology() {
        return Result.ok(metricService.topology());
    }
}