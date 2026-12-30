package io.github.mrmtd.orchestrator.config;

import io.github.mrmtd.orchestrator.controller.ChatController;
import io.github.mrmtd.orchestrator.service.ChatService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ChatController.class)
@TestPropertySource(properties = {"orchestrator.rate-limit.per-day=1",
        "orchestrator.cors.allowed-origins=http://localhost:5173"})
class RateLimitConfigTest {

    @Autowired
    MockMvc mvc;

    @MockitoBean
    ChatService chatService;

    @Test
    void answers429WithCorsHeadersOverTheLimit() throws Exception {
        mvc.perform(chat()).andExpect(status().isOk());
        mvc.perform(chat())
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "http://localhost:5173"))
                .andExpect(jsonPath("$.detail").value("This demo has reached its daily limit. Please try again tomorrow."));
    }

    @Test
    void usesTheAddressCloudFrontAppended() {
        var request = new MockHttpServletRequest();
        request.setRemoteAddr("10.0.0.1");
        assertThat(RateLimitConfig.clientAddress(request)).isEqualTo("10.0.0.1");

        request.addHeader("X-Forwarded-For", "1.2.3.4, 203.0.113.9");
        assertThat(RateLimitConfig.clientAddress(request)).isEqualTo("203.0.113.9");
    }

    private static MockHttpServletRequestBuilder chat() {
        return post("/api/v1/chat")
                .header(HttpHeaders.ORIGIN, "http://localhost:5173")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"message\":\"hi\"}");
    }
}
