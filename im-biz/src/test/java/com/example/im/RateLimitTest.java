package com.example.im;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 登录接口限流。
 */
@SpringBootTest(properties = {
        "im.auth.require-token=false",
        "im.rate-limit.capacity=2",
        "im.rate-limit.window-seconds=60"
})
@AutoConfigureMockMvc
class RateLimitTest {

    @Autowired
    private MockMvc mvc;

    @Test
    void thirdRequestInWindowIsRejected() throws Exception {
        mvc.perform(get("/api/auth/login").param("username", "alice")).andExpect(status().isOk());
        mvc.perform(get("/api/auth/login").param("username", "alice")).andExpect(status().isOk());
        mvc.perform(get("/api/auth/login").param("username", "alice")).andExpect(status().is(429));
    }
}
