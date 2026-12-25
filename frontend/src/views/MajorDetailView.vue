<template>
  <div class="page" v-if="major.id">
    <article class="card">
      <div class="pill">{{ major.category }}</div>
      <h1>{{ major.name }}</h1>
      <p>{{ major.intro }}</p>
      <p class="muted">学制 {{ major.duration }} · 学费 {{ major.tuition }} 元/年 · 选考要求 {{ major.subject_requirement }}</p>
    </article>
    <div class="section-title"><h2>相关招生计划</h2></div>
    <el-table :data="major.plans || []" class="card">
      <el-table-column prop="year" label="年份" width="90" />
      <el-table-column prop="province" label="省份" width="90" />
      <el-table-column prop="subject_type" label="科类" width="110" />
      <el-table-column prop="plan_count" label="计划人数" width="110" />
      <el-table-column prop="tuition" label="学费" />
    </el-table>
    <div class="section-title"><h2>相关历年分数</h2></div>
    <el-table :data="major.scores || []" class="card">
      <el-table-column prop="year" label="年份" width="90" />
      <el-table-column prop="province" label="省份" width="90" />
      <el-table-column prop="subject_type" label="科类" width="110" />
      <el-table-column prop="min_score" label="最低分" width="100" />
      <el-table-column prop="min_rank" label="最低位次" />
    </el-table>
  </div>
</template>
<script setup lang="ts">
import { onMounted, ref } from "vue";
import { useRoute } from "vue-router";
import api from "../api";
const route = useRoute();
const major = ref<any>({});
onMounted(async () => {
  const { data } = await api.get("/public/majors/" + route.params.id);
  major.value = data;
});
</script>
