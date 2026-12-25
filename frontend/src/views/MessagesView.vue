<template>
  <div class="page">
    <div class="grid-2">
      <section class="card">
        <h2>提交留言</h2>
        <el-form label-position="top">
          <el-form-item label="标题"><el-input v-model="form.title" /></el-form-item>
          <el-form-item label="内容"><el-input v-model="form.content" type="textarea" :rows="5" /></el-form-item>
          <el-form-item label="联系人"><el-input v-model="form.contactName" /></el-form-item>
          <el-form-item label="联系电话"><el-input v-model="form.contactPhone" /></el-form-item>
          <el-button type="primary" @click="submit">提交留言</el-button>
        </el-form>
      </section>
      <section class="card">
        <h2>我的留言</h2>
        <article v-for="item in items" :key="item.id" style="margin-bottom:14px;">
          <strong>{{ item.title }}</strong>
          <div class="muted">{{ item.status === 'REPLIED' ? '已回复' : '待回复' }}</div>
          <p>{{ item.content }}</p>
          <p v-if="item.reply_content" class="cite">回复：{{ item.reply_content }}</p>
        </article>
        <p v-if="!items.length" class="muted">还没有留言记录。</p>
      </section>
    </div>
  </div>
</template>
<script setup lang="ts">
import { onMounted, reactive, ref } from "vue";
import { ElMessage } from "element-plus";
import api from "../api";
const items = ref<any[]>([]);
const form = reactive({ title: "", content: "", contactName: "", contactPhone: "" });
async function load() {
  const { data } = await api.get("/public/messages");
  items.value = data;
}
async function submit() {
  try {
    await api.post("/public/messages", form);
    ElMessage.success("留言已提交");
    form.title = "";
    form.content = "";
    await load();
  } catch (err: any) {
    ElMessage.error(err?.response?.data?.message || "提交失败");
  }
}
onMounted(load);
</script>
