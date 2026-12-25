package cn.zhiqi.kb;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import cn.zhiqi.admission.AdmissionSupport;
import cn.zhiqi.admission.StructuredFactService;
import cn.zhiqi.common.TraceContext;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@RestController
@RequestMapping("/api")
public class ChatController {
    private final JdbcTemplate jdbc;
    private final PermissionService permissionService;
    private final RagClient ragClient;
    private final StructuredFactService structuredFactService;
    private final ObjectMapper mapper = new ObjectMapper();
    private final ExecutorService executor = Executors.newCachedThreadPool();

    public ChatController(JdbcTemplate jdbc, PermissionService permissionService, RagClient ragClient,
                          StructuredFactService structuredFactService) {
        this.jdbc = jdbc;
        this.permissionService = permissionService;
        this.ragClient = ragClient;
        this.structuredFactService = structuredFactService;
    }

    public record ChatRequest(String kbId, String sessionId, String query) {
    }

    @PostMapping("/chat/sessions")
    public Map<String, Object> createSession(
            @RequestHeader("X-User-Id") String userId,
            @RequestHeader("X-Tenant-Id") String tenantId,
            @RequestHeader(value = "X-Username", required = false) String username,
            @RequestHeader(value = "X-Role", required = false) String role,
            @RequestBody ChatRequest req
    ) {
        UserContext user = permissionService.requireUser(userId, tenantId, username, role);
        permissionService.assertAccess(user, req.kbId());
        String id = UUID.randomUUID().toString();
        jdbc.update(
                "INSERT INTO chat_session(id, tenant_id, user_id, kb_id, title) VALUES (?,?,?,?,?)",
                id, user.tenantId(), user.userId(), req.kbId(), "新会话"
        );
        return Map.of("sessionId", id, "kbId", req.kbId());
    }

    @GetMapping("/chat/sessions/{sessionId}/messages")
    public List<Map<String, Object>> history(
            @PathVariable String sessionId,
            @RequestHeader("X-User-Id") String userId,
            @RequestHeader("X-Tenant-Id") String tenantId,
            @RequestHeader(value = "X-Username", required = false) String username,
            @RequestHeader(value = "X-Role", required = false) String role
    ) {
        UserContext user = permissionService.requireUser(userId, tenantId, username, role);
        assertSessionOwner(user, sessionId);
        return jdbc.queryForList(
                "SELECT id, role, content, citations_json, created_at FROM chat_message WHERE session_id=? ORDER BY created_at",
                sessionId
        );
    }

    @PostMapping(value = "/chat/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(
            @RequestHeader("X-User-Id") String userId,
            @RequestHeader("X-Tenant-Id") String tenantId,
            @RequestHeader(value = "X-Username", required = false) String username,
            @RequestHeader(value = "X-Role", required = false) String role,
            @RequestBody ChatRequest req
    ) {
        UserContext user = permissionService.requireUser(userId, tenantId, username, role);
        String kbId = req.kbId() == null || req.kbId().isBlank() ? AdmissionSupport.KB_ID : req.kbId();
        permissionService.assertAccess(user, kbId);
        String sessionId = req.sessionId();
        if (sessionId == null || sessionId.isBlank()) {
            sessionId = UUID.randomUUID().toString();
            jdbc.update(
                    "INSERT INTO chat_session(id, tenant_id, user_id, kb_id, title) VALUES (?,?,?,?,?)",
                    sessionId, user.tenantId(), user.userId(), kbId, req.query()
            );
        } else {
            assertSessionOwner(user, sessionId);
        }

        jdbc.update(
                "INSERT INTO chat_message(id, session_id, role, content) VALUES (?,?,?,?)",
                UUID.randomUUID().toString(), sessionId, "user", req.query()
        );

        List<Map<String, Object>> historyRows = jdbc.queryForList(
                "SELECT role, content FROM chat_message WHERE session_id=? ORDER BY created_at",
                sessionId
        );
        List<Map<String, Object>> history = new ArrayList<>();
        for (Map<String, Object> row : historyRows) {
            history.add(Map.of("role", row.get("role"), "text", row.get("content")));
        }

        // 只把当前用户有权访问的知识库交给 RAG，且强制限定在本次选择的库
        List<String> allowed = permissionService.accessibleKbIds(user);
        if (!allowed.contains(kbId)) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.FORBIDDEN, "无权访问该知识库");
        }

        SseEmitter emitter = new SseEmitter(180_000L);
        String finalSessionId = sessionId;
        String traceId = TraceContext.get();
        executor.submit(() -> {
            TraceContext.set(traceId);
            StringBuilder answer = new StringBuilder();
            String citationsJson = "[]";
            try {
                String facts = structuredFactService.lookup(user.tenantId(), req.query());
                Iterable<String> chunks = ragClient.streamQuery(Map.of(
                        "query", req.query(),
                        "session_id", finalSessionId,
                        "tenant_id", user.tenantId(),
                        "kb_ids", List.of(kbId),
                        "doc_ids", List.of(),
                        "history", history,
                        "structured_facts", facts == null ? "" : facts,
                        "is_stream", true
                )).toIterable();
                for (String chunk : chunks) {
                    if (chunk == null || chunk.isBlank()) {
                        continue;
                    }
                    emitter.send(SseEmitter.event().data(chunk));
                    Parsed parsed = parseChunk(chunk);
                    if (parsed.delta != null) {
                        answer.append(parsed.delta);
                    }
                    if (parsed.answer != null) {
                        answer.setLength(0);
                        answer.append(parsed.answer);
                    }
                    if (parsed.citationsJson != null && !"[]".equals(parsed.citationsJson)) {
                        citationsJson = parsed.citationsJson;
                    }
                }
                jdbc.update(
                        "INSERT INTO chat_message(id, session_id, role, content, citations_json) VALUES (?,?,?,?,?)",
                        UUID.randomUUID().toString(), finalSessionId, "assistant", answer.toString(), citationsJson
                );
                emitter.complete();
            } catch (Exception ex) {
                try {
                    emitter.send(SseEmitter.event().name("error").data(ex.getMessage() == null ? "问答失败" : ex.getMessage()));
                } catch (IOException ignored) {
                }
                emitter.completeWithError(ex);
            } finally {
                TraceContext.clear();
            }
        });
        return emitter;
    }

    @GetMapping("/health")
    public Map<String, Object> health() {
        Map<String, Object> rag;
        try {
            rag = ragClient.health();
        } catch (Exception ex) {
            rag = Map.of("status", "down", "error", String.valueOf(ex.getMessage()));
        }
        return Map.of("status", "ok", "service", "zhiqi-server", "rag", rag);
    }

    private void assertSessionOwner(UserContext user, String sessionId) {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM chat_session WHERE id=? AND tenant_id=? AND user_id=?",
                Integer.class, sessionId, user.tenantId(), user.userId()
        );
        if (count == null || count == 0) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.FORBIDDEN, "无权访问该会话");
        }
    }

    private Parsed parseChunk(String chunk) {
        Parsed parsed = new Parsed();
        try {
            String json = chunk;
            if (chunk.startsWith("data:")) {
                json = chunk.substring(5).trim();
            }
            if (!json.startsWith("{")) {
                return parsed;
            }
            JsonNode node = mapper.readTree(json);
            if (node.has("delta")) {
                parsed.delta = node.get("delta").asText();
            }
            if (node.has("answer")) {
                parsed.answer = node.get("answer").asText();
            }
            if (node.has("citations")) {
                parsed.citationsJson = mapper.writeValueAsString(node.get("citations"));
            }
        } catch (Exception ignored) {
        }
        return parsed;
    }

    private static class Parsed {
        String delta;
        String answer;
        String citationsJson;
    }
}
