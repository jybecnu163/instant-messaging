package com.example.im.cs;

import com.example.im.common.ApiResult;
import com.example.im.common.AuthContext;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 知识库管理接口：仅管理员可维护。
 */
@RestController
@RequestMapping("/api/cs/knowledge")
public class KnowledgeController {

    private final KnowledgeService knowledgeService;

    public KnowledgeController(KnowledgeService knowledgeService) {
        this.knowledgeService = knowledgeService;
    }

    @GetMapping
    public ApiResult<List<KnowledgeService.Knowledge>> list(@RequestParam(defaultValue = "mall") String tenantId) {
        AuthContext.assertAdmin();
        return ApiResult.ok(knowledgeService.list(tenantId));
    }

    @PostMapping
    public ApiResult<Map<String, Object>> save(@RequestParam(defaultValue = "mall") String tenantId,
                                               @RequestParam String title,
                                               @RequestParam String content) {
        AuthContext.assertAdmin();
        return ApiResult.ok(Map.of("id", knowledgeService.save(tenantId, title, content)));
    }
}
