package com.example.im;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.example.im.conversation.ConversationService;
import com.example.im.group.GroupService;
import com.example.im.message.MessageService;
import com.example.im.protocol.GroupEventSink;
import com.example.im.protocol.ChatMessage;
import com.example.im.protocol.MsgType;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {"im.gateway.enabled=false"})
@AutoConfigureMockMvc
@Import(ImApplicationTests.TestSinkConfig.class)
class ImApplicationTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MessageService messageService;

    @Autowired
    private ConversationService conversationService;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private GroupService groupService;

    @Autowired
    private RecordingGroupEventSink recordingGroupEventSink;

    @Test
    void contextLoads() {
    }

    @Test
    void p2pConversationShowsOtherPartyForEachUser() {
        ChatMessage message = new ChatMessage();
        message.setMsgId("name-test-1");
        message.setConversationType(1);
        message.setToUserId(2L);
        message.setMsgType(MsgType.TEXT);
        message.setContent("hello");
        messageService.send(1L, message);

        assertEquals("Bob", conversationService.list(1L).get(0).getName());
        assertEquals("Alice", conversationService.list(2L).get(0).getName());
    }

    @Test
    void createGroupReturnsStringIdThatCanBeUsedForJoin() throws Exception {
        String response = mockMvc.perform(post("/api/groups")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ownerId\":1,\"name\":\"前端建群测试\",\"threshold\":2}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.groupId").isString())
                .andReturn().getResponse().getContentAsString();
        JsonNode root = objectMapper.readTree(response);
        String groupId = root.at("/data/groupId").asText();

        mockMvc.perform(post("/api/groups/" + groupId + "/members")
                        .param("userId", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
    }

    @Test
    void joiningGroupNotifiesOnlineMembers() {
        long groupId = groupService.createGroup(1L, "通知测试群", 2);
        groupService.joinGroup(groupId, 2L);
        groupService.notifyGroupMembers(groupId);
        assertTrue(recordingGroupEventSink.userIds.contains(2L));
    }

    @Test
    void bindsRequestParameters() throws Exception {
        mockMvc.perform(get("/api/auth/login").param("username", "alice"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        mockMvc.perform(get("/api/conversations").param("userId", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        mockMvc.perform(get("/api/messages/pull")
                        .param("userId", "1")
                        .param("conversationId", "P_1_2")
                        .param("lastSeq", "0")
                        .param("limit", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));
    }

    @TestConfiguration
    static class TestSinkConfig {
        @Bean
        @org.springframework.context.annotation.Primary
        RecordingGroupEventSink recordingGroupEventSink() {
            return new RecordingGroupEventSink();
        }
    }

    static class RecordingGroupEventSink implements GroupEventSink {
        private final List<Long> userIds = new ArrayList<>();

        @Override
        public void groupUpdated(long userId) {
            userIds.add(userId);
        }
    }
}
