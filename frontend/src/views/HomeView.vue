<template>
  <div class="page">
    <header style="display:flex;justify-content:space-between;align-items:center;margin-bottom:16px;">
      <div>
        <h1 style="margin:0;">智企知识库</h1>
        <div class="muted">{{ displayName }} · {{ tenantId }}</div>
      </div>
      <el-button @click="logout">退出</el-button>
    </header>

    <div v-if="mockMode" class="mock-banner">当前为 MOCK 模型模式：未调用硅基流动，回答由检索切片摘录生成，仅用于无 Key 演示。</div>

    <div class="workspace">
      <aside class="card">
        <div style="display:flex;justify-content:space-between;align-items:center;">
          <strong>知识库</strong>
          <el-button size="small" type="primary" @click="showCreate = true">新建</el-button>
        </div>
        <el-menu :default-active="currentKbId" @select="selectKb" style="border:none;margin-top:8px;">
          <el-menu-item v-for="kb in kbs" :key="kb.id" :index="kb.id">{{ kb.name }}</el-menu-item>
        </el-menu>
      </aside>

      <section class="card" v-if="currentKbId">
        <h2 style="margin-top:0;">{{ currentKb?.name }}</h2>
        <el-tabs v-model="tab">
          <el-tab-pane label="文档" name="docs">
            <el-upload :show-file-list="false" :http-request="uploadFile" accept=".md,.txt,.pdf">
              <el-button type="primary">上传 Markdown / TXT / PDF</el-button>
            </el-upload>
            <el-progress v-if="uploadPercent > 0 && uploadPercent < 100" :percentage="uploadPercent" style="margin-top:12px;" />
            <el-table :data="docs" style="margin-top:16px;">
              <el-table-column prop="filename" label="文件" />
              <el-table-column prop="status" label="状态" width="120" />
              <el-table-column prop="chunk_count" label="切片" width="80" />
              <el-table-column label="操作" width="100">
                <template #default="{ row }">
                  <el-button link type="danger" @click="removeDoc(row.id)">删除</el-button>
                </template>
              </el-table-column>
            </el-table>
          </el-tab-pane>

          <el-tab-pane label="问答" name="chat">
            <div class="chat-box">
              <div v-for="(msg, idx) in messages" :key="idx" class="msg" :class="msg.role">
                <div class="role">{{ msg.role === "user" ? "我" : "助手" }}</div>
                <div>{{ msg.content }}</div>
                <div v-if="msg.citations?.length" class="cites">
                  <div v-for="c in msg.citations" :key="c.index" class="cite">
                    [{{ c.index }}] {{ c.title || c.file_title }} · {{ c.snippet }}
                  </div>
                </div>
              </div>
            </div>
            <div style="display:flex;gap:8px;margin-top:12px;">
              <el-input v-model="question" placeholder="基于当前知识库提问" @keyup.enter="ask" />
              <el-button type="primary" :loading="asking" @click="ask">发送</el-button>
            </div>
          </el-tab-pane>
        </el-tabs>
      </section>
      <section v-else class="card muted">请先新建或选择一个知识库。</section>
    </div>

    <el-dialog v-model="showCreate" title="新建知识库" width="420px">
      <el-input v-model="newKbName" placeholder="例如：人事制度" />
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
.chat-box { min-height: 280px; max-height: 460px; overflow: auto; background: #faf7f1; border-radius: 12px; padding: 12px; }
.msg { margin-bottom: 12px; }
.msg .role { font-size: 12px; color: #6b7280; }
.msg.user { text-align: right; }
.cites { margin-top: 6px; }
.cite { font-size: 12px; color: #3f5d4c; background: #eef6f1; border-radius: 8px; padding: 6px 8px; margin-top: 4px; }
</style>
