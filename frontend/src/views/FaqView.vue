<template>
  <div class="page">
    <div class="section-title"><h2>常见问题</h2></div>
    <el-collapse>
      <el-collapse-item v-for="item in items" :key="item.id" :title="item.question">
        <div class="muted" style="margin-bottom:6px;">{{ item.category }}</div>
        <div>{{ item.answer }}</div>
      </el-collapse-item>
    </el-collapse>
  </div>
</template>
<script setup lang="ts">
import { onMounted, ref } from "vue";
import api from "../api";
const items = ref<any[]>([]);
onMounted(async () => {
  const { data } = await api.get("/public/faqs");
  items.value = data;
});
</script>
