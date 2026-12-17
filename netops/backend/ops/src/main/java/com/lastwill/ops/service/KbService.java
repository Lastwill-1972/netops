package com.lastwill.ops.service;

import com.lastwill.ops.ai.KbClient;
import com.lastwill.ops.dto.KbDocDetailVo;
import com.lastwill.ops.dto.KbDocVo;
import org.springframework.stereotype.Service;

import java.util.List;

/** 知识库管理：文件读写由 opsllm 完成，这里补操作审计。 */
@Service
public class KbService {

    private final KbClient kbClient;
    private final OpLogService opLogService;

    public KbService(KbClient kbClient, OpLogService opLogService) {
        this.kbClient = kbClient;
        this.opLogService = opLogService;
    }

    public List<KbDocVo> list() {
        return kbClient.list();
    }

    public KbDocDetailVo get(String name) {
        return kbClient.get(name);
    }

    public KbDocDetailVo save(String name, String content) {
        KbDocDetailVo saved = kbClient.save(name, content);
        opLogService.record("kb", "save", null,
                "保存知识库文档 " + name + "（" + saved.clauses() + " 条）");
        return saved;
    }

    public void delete(String name) {
        kbClient.delete(name);
        opLogService.record("kb", "delete", null, "删除知识库文档 " + name);
    }
}