package com.example.im;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 上传大小、类型白名单与校验和。
 */
@SpringBootTest(properties = {
        "im.gateway.enabled=false", "im.ai.enabled=false", "im.file.max-size=1024"
})
@AutoConfigureMockMvc
class FileSecurityTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void rejectsOversizedFile() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file", "big.png", "image/png", new byte[2048]);
        JsonNode body = upload(file);
        assertEquals(400, body.path("code").asInt());
    }

    @Test
    void rejectsDisallowedExtension() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file", "virus.exe", "application/octet-stream", new byte[]{1, 2, 3});
        JsonNode body = upload(file);
        assertEquals(400, body.path("code").asInt());
    }

    @Test
    void acceptsValidFileWithChecksum() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file", "note.txt", "text/plain", "hello".getBytes());
        JsonNode body = upload(file);
        assertEquals(0, body.path("code").asInt());
        assertEquals(64, body.path("data").path("checksum").asText().length());
    }

    private JsonNode upload(MockMultipartFile file) throws Exception {
        MvcResult result = mvc.perform(multipart("/api/files/upload").file(file))
                .andExpect(status().isOk()).andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }
}
