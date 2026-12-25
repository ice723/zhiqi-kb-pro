<template>
  <div class="page">
    <div class="section-title"><h2>专业介绍</h2></div>
    <div class="filter-bar">
      <el-input v-model="keyword" placeholder="搜索专业名称" style="width:240px" @keyup.enter="load" />
      <el-select v-model="category" clearable placeholder="类别" style="width:160px" @change="load">
        <el-option label="普通类" value="普通类" />
        <el-option label="艺术类" value="艺术类" />
      </el-select>
      <el-button type="primary" @click="load">查询</el-button>
    </div>
    <div class="grid-3">
      <article v-for="item in items" :key="item.id" class="card">
        <div class="pill">{{ item.category }}</div>
        <h3><router-link :to="'/majors/' + item.id">{{ item.name }}</router-link></h3>
        <p class="muted">{{ item.intro }}</p>
      </article>
    </div>
  </div>
</template>
<script setup lang="ts">
import { onMounted, ref } from "vue";
import api from "../api";
const items = ref<any[]>([]);
const keyword = ref("");
const category = ref("");
async function load() {
  const { data } = await api.get("/public/majors", { params: { keyword: keyword.value, category: category.value } });
  items.value = data;
}
onMounted(load);
</script>
