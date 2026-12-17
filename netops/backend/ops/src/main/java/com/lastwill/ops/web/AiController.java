package com.lastwill.ops.web;

import com.lastwill.ops.common.Result;
import com.lastwill.ops.dto.AiAnswerResp;
import com.lastwill.ops.dto.AiAskReq;
import com.lastwill.ops.dto.AiFeedbackReq;
import com.lastwill.ops.dto.InspectionSummaryResp;
import com.lastwill.ops.security.Perms;
import com.lastwill.ops.security.RequirePerm;
import com.lastwill.ops.service.AiService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/ai")
public class AiController {

    private final AiService aiService;

    public AiController(AiService aiService) {
        this.aiService = aiService;
    }

    @PostMapping("/ask")
    @RequirePerm(Perms.AI_ASK)
    public Result<AiAnswerResp> ask(@Valid @RequestBody AiAskReq req) {
        return Result.ok(aiService.ask(req.question(), req.history()));
    }

    @PostMapping("/feedback")
    @RequirePerm(Perms.AI_ASK)
    public Result<String> feedback(@Valid @RequestBody AiFeedbackReq req) {
        return Result.ok(aiService.feedback(req.question(), req.verdict(), req.mode()));
    }

    @PostMapping("/inspection-summary")
    @RequirePerm(Perms.AI_ASK)
    public Result<InspectionSummaryResp> inspectionSummary(@RequestParam(defaultValue = "24") int hours) {
        return Result.ok(aiService.inspectionSummary(hours));
    }
}
