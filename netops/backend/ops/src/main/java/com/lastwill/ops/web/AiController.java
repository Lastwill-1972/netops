package com.lastwill.ops.web;

import com.lastwill.ops.common.Result;
import com.lastwill.ops.dto.AiAnswerResp;
import com.lastwill.ops.dto.AiAskReq;
import com.lastwill.ops.security.Perms;
import com.lastwill.ops.security.RequirePerm;
import com.lastwill.ops.service.AiService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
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
}
