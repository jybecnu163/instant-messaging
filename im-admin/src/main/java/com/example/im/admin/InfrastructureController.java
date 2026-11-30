package com.example.im.admin;

import com.example.im.common.ApiResult;
import com.example.im.common.AuthContext;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 基础设施能力报告：标明当前本地实现与后续可替换的适配器。
 */
@RestController
@RequestMapping("/api/admin/infrastructure")
public class InfrastructureController {

    @GetMapping
    public ApiResult<Map<String, Object>> report() {
        AuthContext.assertAdmin();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("mode", "LOCAL");
        data.put("routeRegistry", "IN_MEMORY");
        data.put("storage", "LOCAL_FS");
        data.put("messageIndex", "DATABASE_LIKE");
        data.put("push", "WEBHOOK_OR_NOOP");
        data.put("gateway", "EMBEDDED_OR_STANDALONE");
        data.put("protocol", "JSON");
        data.put("pending", List.of(
                item("Redis", "多实例共享在线状态与路由", "替换 RouteRegistry；当前内存实现重启即失效"),
                item("MQ", "可靠投递与削峰", "消息落库已保证可拉取；MQ 用于跨实例 fanout"),
                item("Elasticsearch", "大规模消息搜索", "当前 MessageSearchService 用 LIKE，数据量上来需替换"),
                item("S3/MinIO", "文件容量与 CDN", "StorageService 已是接口，替换实现即可"),
                item("Protobuf", "带宽与序列化效率", "im.proto 已存在，需生成代码并切换编解码器")));
        return ApiResult.ok(data);
    }

    private Map<String, Object> item(String name, String value, String reason) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("name", name);
        item.put("value", value);
        item.put("reason", reason);
        return item;
    }
}
