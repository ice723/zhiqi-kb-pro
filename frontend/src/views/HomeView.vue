<template>
  <div class="app-shell">
    <aside class="app-sidebar">
      <div class="sidebar-brand">
        <div class="brand-mark" aria-hidden="true">智</div>
        <div>
          <strong>智企知识库</strong>
          <span>资料入库与引用问答</span>
        </div>
      </div>

      <div class="sidebar-section">
        <div class="sidebar-section-head">
          <span>知识库</span>
          <el-button size="small" type="primary" @click="showCreate = true">新建</el-button>
        </div>
        <el-menu
          v-if="kbs.length"
          :default-active="currentKbId"
          class="kb-menu"
          @select="selectKb"
        >
          <el-menu-item v-for="kb in kbs" :key="kb.id" :index="kb.id">
            <span class="kb-dot" aria-hidden="true"></span>
            <span class="kb-name">{{ kb.name }}</span>
          </el-menu-item>
        </el-menu>
        <div v-else class="sidebar-empty">还没有知识库，先新建一个。</div>
      </div>

      <div class="sidebar-user">
        <div class="user-meta">
          <strong>{{ displayName || "已登录用户" }}</strong>
          <span>{{ tenantId }}</span>
        </div>
        <el-button class="logout-btn" @click="logout">退出</el-button>
      </div>
    </aside>

    <main class="app-main">
      <header class="main-header">
        <div>
          <p class="eyebrow">当前工作台</p>
          <h1>{{ currentKb?.name || "请选择知识库" }}</h1>
        </div>
        <div class="header-pills">
          <span class="pill">{{ displayName }}</span>
          <span class="pill muted-pill">{{ tenantId }}</span>
        </div>
      </header>

      <div v-if="mockMode" class="mock-banner">当前为 MOCK 模型模式：未调用硅基流动，回答由检索切片摘录生成，仅用于无 Key 演示。</div>

      <section v-if="currentKbId" class="panel">
        <el-tabs v-model="tab" class="workspace-tabs">
          <el-tab-pane label="文档" name="docs">
            <div class="docs-toolbar">
              <div>
                <h2>文档列表</h2>
                <p>上传 Markdown、TXT 或 PDF。状态变为已就绪后即可提问。</p>
              </div>
              <el-upload :show-file-list="false" :http-request="uploadFile" accept=".md,.txt,.pdf">
                <el-button type="primary">上传 Markdown / TXT / PDF</el-button>
              </el-upload>
            </div>
            <el-progress v-if="uploadPercent > 0 && uploadPercent < 100" :percentage="uploadPercent" class="upload-progress" />
            <el-table v-if="docs.length" :data="docs" class="docs-table">
              <el-table-column prop="filename" label="文件" min-width="220">
                <template #default="{ row }">
                  <div class="file-cell">
                    <span class="file-icon" aria-hidden="true">文</span>
                    <span>{{ row.filename }}</span>
                  </div>
                </template>
              </el-table-column>
              <el-table-column prop="status" label="状态" width="140">
                <template #default="{ row }">
                  <span class="status-badge" :class="statusClass(row.status)">{{ statusText(row.status) }}</span>
                </template>
              </el-table-column>
              <el-table-column prop="chunk_count" label="切片" width="90" />
              <el-table-column label="操作" width="100">
                <template #default="{ row }">
                  <el-button link type="danger" @click="removeDoc(row.id)">删除</el-button>
                </template>
              </el-table-column>
            </el-table>
            <div v-else class="empty-state">
              <div class="empty-icon" aria-hidden="true">档</div>
              <h3>这个知识库还没有文档</h3>
              <p>上传 Markdown、TXT 或 PDF，入库完成后再提问。</p>
            </div>
          </el-tab-pane>

          <el-tab-pane label="问答" name="chat">
            <div class="chat-panel">
              <div class="chat-box">
                <div v-if="!messages.length" class="empty-state chat-empty">
                  <div class="empty-icon" aria-hidden="true">问</div>
                  <h3>基于当前知识库提问</h3>
                  <p>回答会尽量引用已入库资料。没有足够依据时，系统可能拒答。</p>
                </div>
                <div v-for="(msg, idx) in messages" :key="idx" class="msg" :class="msg.role">
                  <div class="bubble">
                    <div class="role">{{ msg.role === "user" ? "我" : "助手" }}</div>
                    <div class="msg-content">{{ msg.content }}</div>
                    <div v-if="msg.citations?.length" class="cites">
                      <div class="cites-title">引用资料</div>
                      <div v-for="c in msg.citations" :key="c.index" class="cite">
                        <strong>[{{ c.index }}] {{ c.title || c.file_title }}</strong>
                        <span>{{ c.snippet }}</span>
                      </div>
                    </div>
                  </div>
                </div>
              </div>
              <div class="composer">
                <el-input
                  v-model="question"
                  size="large"
                  placeholder="基于当前知识库提问"
                  @keyup.enter="ask"
                />
                <el-button type="primary" size="large" :loading="asking" @click="ask">发送</el-button>
              </div>
            </div>
          </el-tab-pane>
        </el-tabs>
      </section>

      <section v-else class="panel empty-panel">
        <div class="empty-state">
          <div class="empty-icon" aria-hidden="true">库</div>
          <h3>请先新建或选择一个知识库</h3>
          <p>左侧可以切换已有知识库，也可以新建后上传文档并开始提问。</p>
          <el-button type="primary" @click="showCreate = true">新建知识库</el-button>
        </div>
      </section>
    </main>

    <el-dialog v-model="showCreate" title="新建知识库" width="440px" align-center>
      <p class="dialog-lead">给这组资料起一个容易辨认的名字，例如人事制度或报销规范。</p>
      <el-input v-model="newKbName" size="large" placeholder="例如：人事制度" />
      <template #footer>
        <el-button @click="showCreate = false">取消</el-button>
        <el-button type="primary" @click="createKb">创建</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from "vue";
import { useRouter } from "vue-router";
import { ElMessage } from "element-plus";
import api from "../api";

type Kb = { id: string; name: string };
type Doc = { id: string; filename: string; status: string; chunk_count: number };
type Cite = { index: number; title?: string; file_title?: string; snippet?: string };
type Msg = { role: string; content: string; citations?: Cite[] };

const router = useRouter();
const displayName = localStorage.getItem("displayName") || "";
const tenantId = localStorage.getItem("tenantId") || "";
const kbs = ref<Kb[]>([]);
const currentKbId = ref("");
const docs = ref<Doc[]>([]);
const tab = ref("docs");
const showCreate = ref(false);
const newKbName = ref("");
const uploadPercent = ref(0);
const question = ref("");
const asking = ref(false);
const messages = ref<Msg[]>([]);
const sessionId = ref("");
const mockMode = ref(false);
let pollTimer: number | undefined;

const currentKb = computed(() => kbs.value.find((k) => k.id === currentKbId.value));

function statusText(status: string) {
  const labels: Record<string, string> = {
    READY: "已就绪",
    PENDING: "排队中",
    PROCESSING: "解析中",
    FAILED: "失败",
    ERROR: "失败"
  };
  return labels[status] || status;
}

function statusClass(status: string) {
  if (status === "READY") return "is-ready";
  if (status === "PENDING" || status === "PROCESSING") return "is-busy";
  if (status === "FAILED" || status === "ERROR") return "is-fail";
  return "";
}

function logout() {
  localStorage.clear();
  router.push("/login");
}

async function loadHealth() {
  try {
    const { data } = await api.get("/health");
    mockMode.value = Boolean(data?.rag?.mock_mode);
  } catch {
    mockMode.value = false;
  }
}

async function loadKbs() {
  const { data } = await api.get("/kbs");
  kbs.value = data;
  if (!currentKbId.value && data.length) {
    await selectKb(data[0].id);
  }
}

async function selectKb(id: string) {
  currentKbId.value = id;
  sessionId.value = "";
  messages.value = [];
  await loadDocs();
}

async function createKb() {
  if (!newKbName.value.trim()) return;
  const { data } = await api.post("/kbs", { name: newKbName.value.trim() });
  showCreate.value = false;
  newKbName.value = "";
  await loadKbs();
  await selectKb(data.id);
}

async function loadDocs() {
  if (!currentKbId.value) return;
  const { data } = await api.get(`/kbs/${currentKbId.value}/documents`);
  docs.value = data;
}

async function uploadFile(option: any) {
  const form = new FormData();
  form.append("file", option.file);
  uploadPercent.value = 1;
  try {
    await api.post(`/kbs/${currentKbId.value}/documents`, form, {
      onUploadProgress: (evt) => {
        if (evt.total) uploadPercent.value = Math.round((evt.loaded / evt.total) * 100);
      }
    });
    ElMessage.success("已提交入库");
    await loadDocs();
  } catch (err: any) {
    ElMessage.error(err?.response?.data?.message || "上传失败");
  } finally {
    uploadPercent.value = 0;
  }
}

async function removeDoc(id: string) {
  await api.delete(`/kbs/${currentKbId.value}/documents/${id}`);
  ElMessage.success("已删除");
  await loadDocs();
}

async function ask() {
  if (!question.value.trim() || !currentKbId.value) return;
  const q = question.value.trim();
  question.value = "";
  messages.value.push({ role: "user", content: q });
  const assistant: Msg = { role: "assistant", content: "", citations: [] };
  messages.value.push(assistant);
  asking.value = true;
  try {
    const token = localStorage.getItem("token");
    const resp = await fetch("/api/chat/stream", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        Authorization: `Bearer ${token}`
      },
      body: JSON.stringify({ kbId: currentKbId.value, sessionId: sessionId.value, query: q })
    });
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
      for (const part of parts) {
        handleSse(part, assistant);
      }
    }
  } catch (err: any) {
    assistant.content = err.message || "问答失败";
  } finally {
    asking.value = false;
  }
}

function handleSse(part: string, assistant: Msg) {
  const lines = part.split("\n");
  let event = "message";
  let data = "";
  for (const line of lines) {
    if (line.startsWith("event:")) event = line.slice(6).trim();
    if (line.startsWith("data:")) data += line.slice(5).trim();
  }
  if (!data) return;
  // 网关转发时，Java 可能把整段 Python SSE 再包一层 data
  if (data.startsWith("event:") || data.includes("\ndata:")) {
    handleSse(data, assistant);
    return;
  }
  try {
    const payload = JSON.parse(data);
    if (payload.delta) assistant.content += payload.delta;
    if (payload.answer) assistant.content = payload.answer;
    if (Array.isArray(payload.citations) && payload.citations.length) {
      assistant.citations = payload.citations;
    }
    if (event === "error" || payload.error) assistant.content = payload.error || "问答失败";
  } catch {
    assistant.content += data;
  }
}

onMounted(async () => {
  await loadHealth();
  await loadKbs();
  pollTimer = window.setInterval(() => {
    if (docs.value.some((d) => d.status === "PENDING" || d.status === "PROCESSING")) {
      loadDocs();
    }
  }, 1500);
});

onUnmounted(() => {
  if (pollTimer) window.clearInterval(pollTimer);
});
</script>

<style scoped>
.app-shell {
  height: 100vh;
  min-height: 100vh;
  overflow: hidden;
  display: grid;
  grid-template-columns: 272px minmax(0, 1fr);
  background: var(--bg);
}

.app-sidebar {
  height: 100vh;
  overflow: auto;
  background: var(--sidebar);
  color: var(--sidebar-ink);
  padding: 22px 16px;
  display: flex;
  flex-direction: column;
  gap: 22px;
}

.sidebar-brand {
  display: flex;
  gap: 12px;
  align-items: center;
  padding: 4px 8px 8px;
}

.brand-mark {
  width: 40px;
  height: 40px;
  border-radius: 12px;
  display: grid;
  place-items: center;
  background: #1b8a80;
  color: #fff;
  font-weight: 700;
}

.sidebar-brand strong {
  display: block;
  font-size: 16px;
}

.sidebar-brand span {
  display: block;
  margin-top: 2px;
  color: var(--sidebar-muted);
  font-size: 12px;
}

.sidebar-section {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
}

.sidebar-section-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 0 8px 10px;
  color: var(--sidebar-muted);
  font-size: 12px;
  letter-spacing: 0.08em;
}

.kb-menu {
  border: none !important;
  background: transparent !important;
}

.kb-menu :deep(.el-menu-item) {
  height: 42px;
  line-height: 42px;
  margin-bottom: 6px;
  border-radius: 12px;
  color: #d5e0e8;
}

.kb-menu :deep(.el-menu-item:hover) {
  background: rgba(255, 255, 255, 0.06) !important;
}

.kb-menu :deep(.el-menu-item.is-active) {
  background: rgba(20, 184, 166, 0.18) !important;
  color: #fff !important;
}

.kb-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: #5ee0d2;
  margin-right: 10px;
  flex: 0 0 auto;
}

.kb-name {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.sidebar-empty {
  margin: 8px;
  padding: 14px;
  border-radius: 12px;
  background: rgba(255, 255, 255, 0.04);
  color: var(--sidebar-muted);
  font-size: 13px;
  line-height: 1.6;
}

.sidebar-user {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding: 12px;
  border-radius: 14px;
  background: rgba(255, 255, 255, 0.05);
}

.user-meta {
  min-width: 0;
}

.user-meta strong,
.user-meta span {
  display: block;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.user-meta span {
  margin-top: 2px;
  color: var(--sidebar-muted);
  font-size: 12px;
}

.logout-btn {
  --el-button-bg-color: transparent;
  --el-button-border-color: rgba(255, 255, 255, 0.16);
  --el-button-text-color: #e8eef3;
  --el-button-hover-bg-color: rgba(255, 255, 255, 0.08);
  --el-button-hover-border-color: rgba(255, 255, 255, 0.28);
  --el-button-hover-text-color: #fff;
}

.app-main {
  min-width: 0;
  height: 100vh;
  overflow: hidden;
  padding: 24px 28px 28px;
  display: flex;
  flex-direction: column;
}

.main-header {
  display: flex;
  justify-content: space-between;
  align-items: flex-end;
  gap: 16px;
  margin-bottom: 16px;
}

.eyebrow {
  margin: 0 0 4px;
  color: var(--muted);
  font-size: 12px;
  letter-spacing: 0.08em;
}

.main-header h1 {
  margin: 0;
  font-size: 28px;
  line-height: 1.2;
}

.header-pills {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
}

.pill {
  padding: 6px 10px;
  border-radius: 999px;
  background: #fff;
  border: 1px solid var(--line);
  font-size: 12px;
  color: var(--ink-soft);
}

.muted-pill { color: var(--muted); }

.panel {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  background: #fff;
  border: 1px solid var(--line);
  border-radius: 20px;
  padding: 8px 20px 20px;
  box-shadow: 0 10px 30px rgba(16, 32, 43, 0.04);
}

.workspace-tabs {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
}

.workspace-tabs :deep(.el-tabs__header) {
  margin-bottom: 18px;
}

.workspace-tabs :deep(.el-tabs__content),
.workspace-tabs :deep(.el-tab-pane) {
  flex: 1;
  min-height: 0;
  height: 100%;
}

.workspace-tabs :deep(.el-tabs__content) {
  overflow: auto;
}

.workspace-tabs :deep(.el-tabs__item) {
  font-size: 15px;
  height: 46px;
}

.docs-toolbar {
  display: flex;
  justify-content: space-between;
  align-items: flex-end;
  gap: 16px;
  margin-bottom: 16px;
}

.docs-toolbar h2 {
  margin: 0;
  font-size: 18px;
}

.docs-toolbar p {
  margin: 6px 0 0;
  color: var(--muted);
  font-size: 13px;
}

.upload-progress { margin-bottom: 12px; }

.file-cell {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
}

.file-icon {
  width: 28px;
  height: 28px;
  border-radius: 8px;
  display: grid;
  place-items: center;
  background: var(--accent-soft);
  color: var(--accent-strong);
  font-size: 12px;
  flex: 0 0 auto;
}

.status-badge {
  display: inline-flex;
  align-items: center;
  padding: 3px 8px;
  border-radius: 999px;
  font-size: 12px;
  background: #eef2f6;
  color: var(--ink-soft);
}

.status-badge.is-ready {
  background: #e5f6ef;
  color: #0f7a4a;
}

.status-badge.is-busy {
  background: #fff4de;
  color: #9a6700;
}

.status-badge.is-fail {
  background: #fdecec;
  color: var(--danger);
}

.chat-panel {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;
}

.chat-box {
  flex: 1;
  min-height: 0;
  overflow: auto;
  background: #f6f8fa;
  border: 1px solid var(--line);
  border-radius: 16px;
  padding: 18px;
}

.msg { display: flex; margin-bottom: 14px; }
.msg.user { justify-content: flex-end; }
.msg.assistant { justify-content: flex-start; }

.bubble {
  max-width: min(720px, 86%);
  padding: 12px 14px;
  border-radius: 16px;
  background: #fff;
  border: 1px solid var(--line);
}

.msg.user .bubble {
  background: var(--accent);
  border-color: var(--accent);
  color: #fff;
}

.role {
  font-size: 12px;
  color: var(--muted);
  margin-bottom: 4px;
}

.msg.user .role { color: rgba(255, 255, 255, 0.78); }

.msg-content {
  white-space: pre-wrap;
  line-height: 1.7;
  word-break: break-word;
}

.cites { margin-top: 10px; }

.cites-title {
  font-size: 12px;
  color: var(--muted);
  margin-bottom: 6px;
}

.cite {
  display: grid;
  gap: 4px;
  font-size: 12px;
  color: #24574f;
  background: #eef7f5;
  border-radius: 10px;
  padding: 8px 10px;
  margin-top: 6px;
}

.cite span { color: #3d5c56; line-height: 1.5; }

.composer {
  display: flex;
  gap: 10px;
  margin-top: 14px;
}

.empty-state {
  min-height: 280px;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  text-align: center;
  padding: 32px 16px;
  color: var(--ink-soft);
}

.empty-state h3 {
  margin: 12px 0 8px;
  color: var(--ink);
}

.empty-state p {
  margin: 0 0 16px;
  max-width: 460px;
  color: var(--muted);
  line-height: 1.7;
}

.empty-icon {
  width: 52px;
  height: 52px;
  border-radius: 16px;
  display: grid;
  place-items: center;
  background: var(--accent-soft);
  color: var(--accent-strong);
  font-weight: 700;
}

.chat-empty { min-height: 220px; }

.empty-panel {
  display: flex;
  align-items: center;
  justify-content: center;
}

.dialog-lead {
  margin: 0 0 12px;
  color: var(--muted);
  line-height: 1.6;
  font-size: 13px;
}

@media (max-width: 900px) {
  .app-shell {
    height: auto;
    min-height: 100vh;
    overflow: visible;
    grid-template-columns: 1fr;
  }
  .app-sidebar,
  .app-main {
    height: auto;
    overflow: visible;
  }
  .app-main { padding: 16px; }
  .main-header { flex-direction: column; align-items: flex-start; }
  .docs-toolbar { flex-direction: column; align-items: stretch; }
  .chat-panel { min-height: 520px; }
  .chat-box { min-height: 280px; }
}
</style>
