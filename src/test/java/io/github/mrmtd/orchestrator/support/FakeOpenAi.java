package io.github.mrmtd.orchestrator.support;

import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;

/**
 * A stand-in for the OpenAI Responses API. Each request to {@code /v1/responses} gets the
 * next scripted response, and the request bodies are kept so tests can check what was sent.
 */
public final class FakeOpenAi implements AutoCloseable {

    private final HttpServer server;
    private final Deque<String> responses = new ArrayDeque<>();
    private final List<String> requests = Collections.synchronizedList(new ArrayList<>());

    public FakeOpenAi() {
        try {
            server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        server.createContext("/v1/responses", exchange -> {
            requests.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            String body;
            synchronized (responses) {
                body = responses.pollFirst();
            }
            int status = body == null ? 500 : 200;
            byte[] bytes = (body == null ? "{\"error\":{\"message\":\"no scripted response\"}}" : body)
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
    }

    public String baseUrl() {
        return "http://localhost:" + server.getAddress().getPort() + "/v1";
    }

    public void reset() {
        responses.clear();
        requests.clear();
    }

    public List<String> requests() {
        return List.copyOf(requests);
    }

    /** The model asks to call {@code tool} with {@code argumentsJson}. */
    public FakeOpenAi thenToolCall(String tool, String argumentsJson) {
        String args = argumentsJson.replace("\\", "\\\\").replace("\"", "\\\"");
        responses.add("""
                {"id":"resp_1","object":"response","created_at":1764230400,"status":"completed","model":"gpt-6.1-terra",
                 "output":[{"id":"rs_1","type":"reasoning","summary":[],"encrypted_content":"encrypted-reasoning"},
                   {"id":"fc_1","type":"function_call","status":"completed","call_id":"call_%d","name":"%s","arguments":"%s"}],
                 "parallel_tool_calls":true,"tool_choice":"auto","tools":[],
                 "usage":{"input_tokens":100,"input_tokens_details":{"cached_tokens":0},
                   "output_tokens":20,"output_tokens_details":{"reasoning_tokens":0},"total_tokens":120}}
                """.formatted(responses.size(), tool, args));
        return this;
    }

    /** The model answers with {@code text}. */
    public FakeOpenAi thenAnswer(String text) {
        responses.add("""
                {"id":"resp_2","object":"response","created_at":1764230401,"status":"completed","model":"gpt-6.1-terra",
                 "output":[{"id":"msg_1","type":"message","status":"completed","role":"assistant",
                   "content":[{"type":"output_text","text":"%s","annotations":[]}]}],
                 "parallel_tool_calls":true,"tool_choice":"auto","tools":[],
                 "usage":{"input_tokens":150,"input_tokens_details":{"cached_tokens":0},
                   "output_tokens":30,"output_tokens_details":{"reasoning_tokens":0},"total_tokens":180}}
                """.formatted(text));
        return this;
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
