<template>
  <div>
    <h1>招生资料库</h1>
    <div class="card">
      <el-select v-model="category" style="width:180px; margin-right:8px;">
        <el-option label="招生政策" value="招生政策" />
        <el-option label="专业介绍" value="专业介绍" />
        <el-option label="招生计划" value="招生计划" />
        <el-option label="分数线" value="分数线" />
        <el-option label="常见问题" value="常见问题" />
      </el-select>
      <el-upload :show-file-list="false" :http-request="uploadFile" accept=".md,.txt,.pdf">
        <el-button type="primary">上传资料</el-button>
      </el-upload>
      <el-table :data="docs" style="margin-top:16px;">
        <el-table-column prop="filename" label="文件" />
        <el-table-column prop="category" label="类别" width="120" />
        <el-table-column prop="status" label="状态" width="120" />
        <el-table-column prop="chunk_count" label="切片" width="80" />
        <el-table-column label="操作" width="100">
          <template #default="{ row }">
            <el-button link type="danger" @click="removeDoc(row.id)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>
  </div>
</template>
<script setup lang="ts">
import { onMounted, onUnmounted, ref } from "vue";
import { ElMessage } from "element-plus";
import api from "../../api";
const docs = ref<any[]>([]);
const category = ref("招生政策");
const kbId = "kb-admission";
let timer: number | undefined;
async function loadDocs() {
  const { data } = await api.get(`/kbs/${kbId}/documents`);
  docs.value = data;
}
async function uploadFile(option: any) {
  const form = new FormData();
  form.append("file", option.file);
  form.append("category", category.value);
  await api.post(`/kbs/${kbId}/documents`, form);
  ElMessage.success("已提交入库");
  await loadDocs();
}
async function removeDoc(id: string) {
  await api.delete(`/kbs/${kbId}/documents/${id}`);
  ElMessage.success("已删除");
  await loadDocs();
}
onMounted(async () => {
  await loadDocs();
  timer = window.setInterval(() => {
    if (docs.value.some((d) => d.status === "PENDING" || d.status === "PROCESSING")) loadDocs();
  }, 1500);
});
onUnmounted(() => {
  if (timer) window.clearInterval(timer);
});
</script>
