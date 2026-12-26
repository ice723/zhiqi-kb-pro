<template>
  <div class="page consult-page">
    <div v-if="mockMode" class="mock-banner">当前未接入真实对话模型，回答由检索结果整理生成。接入 DeepSeek 与硅基流动后将使用真实模型。</div>
    <div class="consult-grid">
      <aside class="card">
        <div class="section-title"><h2>会话历史</h2></div>
        <el-button size="small" :disabled="asking" @click="newSession">新会话</el-button>
        <div v-for="item in sessions" :key="item.id" class="session" :class="{ active: item.id === sessionId }" @click="openSession(item.id)">
          {{ item.title || "咨询会话" }}
        </div>
      </aside>
      <section class="card">
        <h2>智能咨询</h2>
        <div class="chat-box">
          <div v-if="!messages.length" class="muted">可询问专业、招生计划、分数线或报考政策。资料不足时会提示未收录并引导留言。</div>
          <div v-for="(msg, idx) in messages" :key="idx" class="msg" :class="msg.role">
            <div class="bubble">
              <div>{{ msg.content }}</div>
              <div v-if="msg.citations?.length" class="cites">
                <div class="muted">引用资料</div>
                <div v-for="c in msg.citations" :key="c.index" class="cite">
                  [{{ c.index }}] {{ c.title || c.file_title }} · {{ c.snippet }}
                </div>
              </div>
            </div>
          </div>
        </div>
        <div class="ask-row">
          <el-input v-model="question" maxlength="2000" placeholder="请输入招生咨询问题" @keyup.enter="ask" />
          <el-button type="primary" :loading="asking" @click="ask">发送</el-button>
        </div>
        <p class="muted">如果回答提示未收录，可前往 <router-link to="/messages">留言咨询</router-link>。</p>
      </section>
    </div>
  </div>
</template>
<script setup lang="ts">
import { onMounted, reactive, ref } from "vue";
import api, { guestId } from "../api";

type Cite = { index: number; title?: string; file_title?: string; snippet?: string };
type Msg = { role: string; content: string; citations?: Cite[] };

const sessions = ref<any[]>([]);
const sessionId = ref("");
const messages = ref<Msg[]>([]);
const question = ref("");
const asking = ref(false);
const mockMode = ref(false);

async function loadHealth() {
  try {
    const { data } = await api.get("/health");
    mockMode.value = Boolean(data?.rag?.mock_mode);
  } catch {
    mockMode.value = false;
  }
}
async function loadSessions() {
  const { data } = await api.get("/public/consult/sessions");
  sessions.value = data;
}
async function openSession(id: string) {
  if (asking.value) return;
  sessionId.value = id;
  const { data } = await api.get(`/public/consult/sessions/${id}/messages`);
  if (sessionId.value !== id || asking.value) return;
  messages.value = data.map((row: any) => ({
    role: row.role,
    content: row.content,
    citations: row.citations_json ? JSON.parse(row.citations_json) : []
  }));
}
function newSession() {
  if (asking.value) return;
  sessionId.value = "";
  messages.value = [];
}
async function ask() {
  if (asking.value || !question.value.trim()) return;
  const q = question.value.trim();
  question.value = "";
  messages.value.push({ role: "user", content: q });
  const assistant = reactive<Msg>({ role: "assistant", content: "", citations: [] });
  messages.value.push(assistant);
  asking.value = true;
  try {
    const token = localStorage.getItem("token");
    const headers: Record<string, string> = {
      "Content-Type": "application/json",
      "X-Guest-Id": guestId()
    };
    if (token) headers.Authorization = `Bearer ${token}`;
    const resp = await fetch("/api/public/consult/stream", {
      method: "POST",
      headers,
      body: JSON.stringify({ sessionId: sessionId.value, query: q })
    });
    if (resp.status === 429) throw new Error("提问过于频繁，请稍后重试");
    if (!resp.ok || !resp.body) throw new Error("问答请求失败");
    const reader = resp.body.getReader();
    const decoder = new TextDecoder();
    let buf = "";
    while (true) {
      const { value, done } = await reader.read();
      if (done) break;
      buf += decoder.decode(value, { stream: true });
      const parts = buf.split("\n\n");
      buf = parts.pop() || "";
      for (const part of parts) handleSse(part, assistant);
    }
    await loadSessions().catch(() => undefined);
  } catch (err: any) {
    assistant.content = err.message || "问答失败";
  } finally {
    asking.value = false;
  }
}
function handleSse(part: string, assistant: Msg) {
  const lines = part.split("\n");
  let data = "";
  for (const line of lines) {
    if (line.startsWith("data:")) data += line.slice(5).trim();
  }
  if (!data) return;
  if (data.startsWith("event:") || data.includes("\ndata:")) {
    handleSse(data, assistant);
    return;
  }
  try {
    const payload = JSON.parse(data);
    if (payload.session_id && !sessionId.value) sessionId.value = payload.session_id;
    if (payload.delta) assistant.content += payload.delta;
    if (payload.answer) assistant.content = payload.answer;
    if (Array.isArray(payload.citations) && payload.citations.length) assistant.citations = payload.citations;
    if (payload.error) assistant.content = payload.error;
  } catch {
    assistant.content += data;
  }
}
onMounted(async () => {
  await loadHealth();
  await loadSessions();
});
</script>
<style scoped>
.consult-grid { display: grid; grid-template-columns: 240px minmax(0, 1fr); gap: 16px; }
.session { padding: 8px 10px; border-radius: 10px; cursor: pointer; margin-top: 8px; background: #f6f8fa; }
.session.active { background: #e6f4f2; }
.chat-box { min-height: 360px; max-height: 520px; overflow: auto; background: #f7fafb; border-radius: 14px; padding: 14px; }
.msg { display: flex; margin-bottom: 12px; }
.msg.user { justify-content: flex-end; }
.bubble { overflow-wrap: anywhere; white-space: pre-wrap; max-width: 80%; background: #fff; border: 1px solid var(--line); border-radius: 14px; padding: 10px 12px; }
.msg.user .bubble { background: #0f766e; color: #fff; }
.ask-row { display: flex; gap: 8px; margin-top: 12px; }
@media (max-width: 900px) { .consult-grid { grid-template-columns: minmax(0, 1fr); }
  .consult-grid aside { order: 2; max-height: 250px; overflow: auto; }
  .consult-page { padding: 12px; }
  .consult-grid .card { padding: 12px; }
  .chat-box { min-height: 240px; max-height: 46vh; }
  .bubble { max-width: 96%; } }
</style>
