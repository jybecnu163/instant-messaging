package com.example.im.cs;

import com.example.im.common.BizException;
import com.example.im.common.ErrorCode;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 客服选择器：按业务类型选择售前或售后部门，在线则轮询分配，否则返回机器人。
 */
@Service
public class AgentSelector {

    private final CsProperties properties;
    private final AgentPresenceService presenceService;
    private final AtomicLong cursor = new AtomicLong();

    public AgentSelector(CsProperties properties, AgentPresenceService presenceService) {
        this.properties = properties;
        this.presenceService = presenceService;
    }

    /**
     * 根据业务类型选择在线客服或机器人。
     */
    public AgentSelection select(String bizType) {
        String department = departmentFor(bizType);
        if (department == null || department.isBlank()) {
            throw new BizException(ErrorCode.PARAM_ERROR, "客服部门未配置");
        }
        /**
         * 有在线客服 → 轮询选一个，isBot=false
         * 无在线客服 → 返回机器人，isBot=true
         */
        List<Long> online = presenceService.onlineAgentIds(department);
        if (!online.isEmpty()) {
            int index = (int) (cursor.getAndIncrement() % online.size());
            return new AgentSelection(online.get(index), false, department);
        }
        long botUserId = botFor(bizType);
        if (botUserId <= 0) {
            throw new BizException(ErrorCode.PARAM_ERROR, "机器人未配置");
        }
        return new AgentSelection(botUserId, true, department);
    }

    /**
     * 按业务类型返回对应部门，供机器人兜底判断复用。
     */
    public String departmentFor(String bizType) {
        if ("PRODUCT".equalsIgnoreCase(bizType)) {
            return properties.getPreSaleDepartment();
        }
        if ("ORDER".equalsIgnoreCase(bizType)) {
            return properties.getAfterSaleDepartment();
        }
        throw new BizException(ErrorCode.PARAM_ERROR, "不支持的业务类型: " + bizType);
    }

    public long botFor(String bizType) {
        if ("PRODUCT".equalsIgnoreCase(bizType)) {
            return properties.getPreSaleBotUserId();
        }
        if ("ORDER".equalsIgnoreCase(bizType)) {
            return properties.getAfterSaleBotUserId();
        }
        throw new BizException(ErrorCode.PARAM_ERROR, "不支持的业务类型: " + bizType);
    }
}
