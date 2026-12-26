package cn.zhiqi.admission;

import cn.zhiqi.common.TraceContext;
import cn.zhiqi.kb.RagClient;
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

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@RestController
@RequestMapping("/api/public/consult")
public class PublicConsultController {
    private final JdbcTemplate jdbc;
    private final RagClient ragClient;
    private final StructuredFactService structuredFactService;
    private final ObjectMapper mapper = new ObjectMapper();
    private final ExecutorService executor = Executors.newCachedThreadPool();

    public PublicConsultController(JdbcTemplate jdbc, RagClient ragClient, StructuredFactService structuredFactService) {
        this.jdbc = jdbc;
        this.ragClient = ragClient;
        this.structuredFactService = structuredFactService;
    }

    public record ConsultRequest(String sessionId, String query) {
    }

    @GetMapping("/sessions")
    public List<Map<String, Object>> sessions(
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-Guest-Id", required = false) String guestId
    ) {
        String owner = ownerId(userId, guestId);
        return jdbc.queryForList(
                "SELECT id, title, created_at FROM chat_session WHERE tenant_id=? AND user_id=? ORDER BY created_at DESC LIMIT 30",
                AdmissionSupport.TENANT_ID, owner);
    }

    @GetMapping("/sessions/{sessionId}/messages")
    public List<Map<String, Object>> history(
            @PathVariable String sessionId,
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-Guest-Id", required = false) String guestId
    ) {
        assertOwner(ownerId(userId, guestId), sessionId);
        return jdbc.queryForList(
                "SELECT id, role, content, citations_json, created_at FROM chat_message WHERE session_id=? ORDER BY created_at",
                sessionId);
    }

    @PostMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(
            @RequestBody ConsultRequest req,
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-Guest-Id", required = false) String guestId,
            @RequestHeader(value = "X-Tenant-Id", required = false) String tenantId
    ) {
        if (req == null || req.query() == null || req.query().isBlank() || req.query().length() > 2000) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.BAD_REQUEST, "请输入 1 至 2000 个字符的问题");
        }
        String owner = ownerId(userId, guestId);
        String tenant = AdmissionSupport.TENANT_ID;
        String sessionId = req.sessionId();
        if (sessionId == null || sessionId.isBlank()) {
            sessionId = UUID.randomUUID().toString();
            jdbc.update("INSERT INTO chat_session(id, tenant_id, user_id, kb_id, title) VALUES (?,?,?,?,?)",
                    sessionId, tenant, owner, AdmissionSupport.KB_ID, req.query().codePoints().limit(100).collect(
                            StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append).toString());
        } else {
            assertOwner(owner, sessionId);
        }
        jdbc.update("INSERT INTO chat_message(id, session_id, role, content) VALUES (?,?,?,?)",
                UUID.randomUUID().toString(), sessionId, "user", req.query());
        List<Map<String, Object>> historyRows = jdbc.queryForList(
                "SELECT role, content FROM chat_message WHERE session_id=? ORDER BY created_at", sessionId);
        List<Map<String, Object>> history = new ArrayList<>();
        for (Map<String, Object> row : historyRows) {
            history.add(Map.of("role", row.get("role"), "text", row.get("content")));
        }
        String resolvedQuery = structuredFactService.resolveYearFollowup(req.query(), history);
        String facts = structuredFactService.lookup(tenant, resolvedQuery);
        SseEmitter emitter = new SseEmitter(180_000L);
        String finalSessionId = sessionId;
        String traceId = TraceContext.get();
        executor.submit(() -> {
            TraceContext.set(traceId);
            StringBuilder answer = new StringBuilder();
            String citationsJson = "[]";
            try {
                emitter.send(SseEmitter.event().data("{\"session_id\":\"" + finalSessionId + "\"}"));
                Iterable<String> chunks = ragClient.streamQuery(Map.of(
                        "query", resolvedQuery,
                        "session_id", finalSessionId,
                        "tenant_id", tenant,
                        "kb_ids", List.of(AdmissionSupport.KB_ID),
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
                jdbc.update("INSERT INTO chat_message(id, session_id, role, content, citations_json) VALUES (?,?,?,?,?)",
                        UUID.randomUUID().toString(), finalSessionId, "assistant", answer.toString(), citationsJson);
                emitter.complete();
            } catch (Exception ex) {
                try {
                    emitter.send(SseEmitter.event().name("error").data("{\"error\":\"咨询服务暂时不可用，请稍后再试\"}"));
                } catch (IOException ignored) {
                }
                emitter.completeWithError(ex);
            } finally {
                TraceContext.clear();
            }
        });
        return emitter;
    }

    private String ownerId(String userId, String guestId) {
        if (userId != null && !userId.isBlank()) {
            return userId;
        }
        if (guestId != null && !guestId.isBlank()) {
            return guestId;
        }
        return "guest-anonymous";
    }

    private void assertOwner(String owner, String sessionId) {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM chat_session WHERE id=? AND tenant_id=? AND user_id=?",
                Integer.class, sessionId, AdmissionSupport.TENANT_ID, owner);
        if (count == null || count == 0) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.FORBIDDEN, "无权访问该会话");
        }
    }

    private Parsed parseChunk(String chunk) {
        Parsed parsed = new Parsed();
        try {
            String json = chunk.startsWith("data:") ? chunk.substring(5).trim() : chunk;
            if (!json.startsWith("{")) {
                return parsed;
            }
            JsonNode node = mapper.readTree(json);
            if (node.has("delta")) parsed.delta = node.get("delta").asText();
            if (node.has("answer")) parsed.answer = node.get("answer").asText();
            if (node.has("citations")) parsed.citationsJson = mapper.writeValueAsString(node.get("citations"));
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
