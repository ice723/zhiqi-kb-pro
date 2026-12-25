<template>
  <div>
    <h1>管理总览</h1>
    <div class="grid-3">
      <article class="card" v-for="item in cards" :key="item.label">
        <div class="muted">{{ item.label }}</div>
        <h2>{{ item.value }}</h2>
      </article>
    </div>
  </div>
</template>
<script setup lang="ts">
import { onMounted, ref } from "vue";
import api from "../../api";
const cards = ref<{ label: string; value: number }[]>([]);
onMounted(async () => {
  const { data } = await api.get("/admin/overview");
  cards.value = [
    { label: "专业", value: data.majors },
    { label: "招生计划", value: data.plans },
    { label: "分数线", value: data.scores },
    { label: "公告", value: data.notices },
    { label: "常见问题", value: data.faqs },
    { label: "待回复留言", value: data.pendingMessages }
  ];
});
</script>
