<template>
  <div class="page" v-if="item.id">
    <article class="card">
      <div class="muted">{{ item.published_at }} · {{ item.category }}</div>
      <h1>{{ item.title }}</h1>
      <p>{{ item.content }}</p>
    </article>
  </div>
</template>
<script setup lang="ts">
import { onMounted, ref } from "vue";
import { useRoute } from "vue-router";
import api from "../api";
const route = useRoute();
const item = ref<any>({});
onMounted(async () => {
  const { data } = await api.get("/public/notices/" + route.params.id);
  item.value = data;
});
</script>
