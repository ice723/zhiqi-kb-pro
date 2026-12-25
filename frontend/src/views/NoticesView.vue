<template>
  <div class="page">
    <div class="section-title"><h2>招生公告与简章</h2></div>
    <article v-for="item in items" :key="item.id" class="card" style="margin-bottom:12px;">
      <div class="muted">{{ item.published_at }} · {{ item.category }}</div>
      <h3><router-link :to="'/notices/' + item.id">{{ item.title }}</router-link></h3>
      <p class="muted">{{ item.summary }}</p>
    </article>
  </div>
</template>
<script setup lang="ts">
import { onMounted, ref } from "vue";
import api from "../api";
const items = ref<any[]>([]);
onMounted(async () => {
  const { data } = await api.get("/public/notices");
  items.value = data;
});
</script>
