<template>
  <div class="page">
    <div class="section-title"><h2>历年分数线</h2></div>
    <div class="card">
      <div class="filter-bar">
        <el-select v-model="year" clearable placeholder="年份" style="width:140px">
          <el-option v-for="item in filters.years" :key="item" :label="item + '年'" :value="Number(item)" />
        </el-select>
        <el-select v-model="province" clearable placeholder="省份" style="width:140px">
          <el-option v-for="item in filters.provinces" :key="item" :label="item" :value="item" />
        </el-select>
        <el-select v-model="subjectType" clearable placeholder="科类" style="width:140px">
          <el-option v-for="item in filters.subjectTypes" :key="item" :label="item" :value="item" />
        </el-select>
        <el-select v-model="majorName" clearable filterable placeholder="专业" style="width:220px">
          <el-option v-for="item in filters.majors" :key="item" :label="item" :value="item" />
        </el-select>
        <el-button type="primary" @click="load">筛选</el-button>
      </div>
      <el-table :data="items">
        <el-table-column prop="year" label="年份" width="80" />
        <el-table-column prop="province" label="省份" width="90" />
        <el-table-column prop="subject_type" label="科类" width="110" />
        <el-table-column prop="batch_name" label="批次" width="150" />
        <el-table-column prop="major_name" label="专业" />
        <el-table-column prop="min_score" label="最低分" width="90" />
        <el-table-column prop="min_rank" label="最低位次" width="110" />
        <el-table-column prop="max_score" label="最高分" width="90" />
        <el-table-column prop="avg_score" label="平均分" width="90" />
      </el-table>
    </div>
  </div>
</template>
<script setup lang="ts">
import { onMounted, reactive, ref } from "vue";
import api from "../api";
const items = ref<any[]>([]);
const filters = reactive<any>({ years: [], provinces: [], subjectTypes: [], majors: [] });
const year = ref<number | undefined>();
const province = ref("");
const subjectType = ref("");
const majorName = ref("");
async function load() {
  const { data } = await api.get("/public/scores", {
    params: { year: year.value, province: province.value, subjectType: subjectType.value, majorName: majorName.value }
  });
  items.value = data.items || [];
  Object.assign(filters, data.filters || {});
}
onMounted(load);
</script>
