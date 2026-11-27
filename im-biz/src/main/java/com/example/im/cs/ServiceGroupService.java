package com.example.im.cs;

import com.example.im.common.ConversationIds;
import com.example.im.group.Group;
import com.example.im.group.GroupService;
import org.springframework.stereotype.Service;

/**
 * 客服业务群 find-or-create：按业务键复用群，不存在时自动创建。
 */
@Service
public class ServiceGroupService {

    private static final int MAX_GROUP_NAME_LENGTH = 128;

    private final GroupService groupService;
    private final CsProperties properties;

    public ServiceGroupService(GroupService groupService, CsProperties properties) {
        this.groupService = groupService;
        this.properties = properties;
    }

    /**
     * 打开客服群：同业务键返回原群，并恢复客户、客服与机器人成员身份。
     *
     * @param claims      已校验的 ticket 声明
     * @param agentUserId 分配到的在线客服，可为空
     * @param botUserId   配置的机器人，可为空
     */
    public ServiceGroupResult open(TicketClaims claims, Long agentUserId, Long botUserId) {
        Group group = groupService.findActiveServiceGroup(
                claims.getTenantId(), claims.getImUserId(), claims.getBizType(), claims.getBizKey());
        if (group == null) {
            String name = generateGroupName(claims);
            String description = claims.getTenantId() + " | " + claims.getBizType()
                    + " | " + claims.getBizKey() + " | " + claims.getExternalUserId();
            long groupId = groupService.createServiceGroup(
                    properties.getServiceOwnerId(), name, description, 2,
                    claims.getTenantId(), claims.getImUserId(), claims.getBizType(),
                    claims.getBizKey(), botUserId);
            group = groupService.getGroup(groupId);
        }

        long groupId = group.getId();
        groupService.ensureServiceMember(groupId, claims.getImUserId(), 0);
        if (agentUserId != null && agentUserId > 0) {
            groupService.ensureServiceMember(groupId, agentUserId, 0);
        }
        Long effectiveBotUserId = group.getBotUserId() != null ? group.getBotUserId() : botUserId;
        if (effectiveBotUserId != null && effectiveBotUserId > 0) {
            groupService.ensureServiceMember(groupId, effectiveBotUserId, 0);
        }
        String botMode = effectiveBotUserId != null && effectiveBotUserId > 0
                ? "AUTO_WHEN_NO_AGENT" : "MANUAL_ONLY";
        return new ServiceGroupResult(
                groupId, ConversationIds.group(groupId), group.getName(),
                group.getServiceStatus() == null ? "ACTIVE" : group.getServiceStatus(),
                botMode, claims.getImUserId());
    }

    private String generateGroupName(TicketClaims claims) {
        String nickname = claims.getNickname() == null || claims.getNickname().isBlank()
                ? claims.getUsername() : claims.getNickname();
        String name;
        if ("PRODUCT".equalsIgnoreCase(claims.getBizType())) {
            String product = claims.getDisplayName() == null || claims.getDisplayName().isBlank()
                    ? claims.getBizKey() : claims.getDisplayName();
            name = nickname + " - " + product + " 咨询";
        } else {
            name = nickname + " - 订单 " + claims.getBizKey() + " 服务";
        }
        return name.length() > MAX_GROUP_NAME_LENGTH ? name.substring(0, MAX_GROUP_NAME_LENGTH) : name;
    }
}
