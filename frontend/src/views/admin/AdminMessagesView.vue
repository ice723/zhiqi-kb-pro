<template>
  <div>
    <h1>留言回复</h1>
    <el-table :data="items" class="card">
      <el-table-column prop="title" label="标题" />
      <el-table-column prop="contact_name" label="联系人" width="120" />
      <el-table-column prop="status" label="状态" width="100" />
      <el-table-column prop="content" label="内容" />
      <el-table-column label="操作" width="120">
        <template #default="{ row }">
          <el-button link type="primary" @click="open(row)">回复</el-button>
        </template>
      </el-table-column>
    </el-table>
    <el-dialog v-model="visible" title="回复留言" width="min(520px, 94vw)">
      <p>{{ current?.content }}</p>
      <el-input v-model="reply" type="textarea" :rows="4" />
      <template #footer>
        <el-button @click="visible = false">取消</el-button>
        <el-button type="primary" @click="submit">提交回复</el-button>
      </template>
    </el-dialog>
  </div>
</template>
<script setup lang="ts">
import { onMounted, ref } from "vue";
import { ElMessage } from "element-plus";
import api from "../../api";
const items = ref<any[]>([]);
const visible = ref(false);
const current = ref<any>(null);
const reply = ref("");
async function load() {
  const { data } = await api.get("/admin/messages");
  items.value = data;
}
function open(row: any) {
  current.value = row;
  reply.value = row.reply_content || "";
  visible.value = true;
}
async function submit() {
  await api.post(`/admin/messages/${current.value.id}/reply`, { replyContent: reply.value, status: "REPLIED" });
  ElMessage.success("已回复");
  visible.value = false;
  await load();
}
onMounted(load);
</script>
