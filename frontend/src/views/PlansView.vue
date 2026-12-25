<template>
  <div class="page">
    <div class="section-title"><h2>招生计划</h2></div>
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
        <el-button type="primary" @click="load">筛选</el-button>
      </div>
      <el-table :data="items">
        <el-table-column prop="year" label="年份" width="80" />
        <el-table-column prop="province" label="省份" width="90" />
        <el-table-column prop="subject_type" label="科类" width="110" />
        <el-table-column prop="batch_name" label="批次" width="140" />
        <el-table-column prop="major_name" label="专业" />
        <el-table-column prop="plan_count" label="计划人数" width="100" />
        <el-table-column prop="tuition" label="学费" width="90" />
        <el-table-column prop="subject_requirement" label="选考要求" />
      </el-table>
    </div>
  </div>
</template>
<script setup lang="ts">
import { onMounted, reactive, ref } from "vue";
import api from "../api";
const items = ref<any[]>([]);
const filters = reactive<any>({ years: [], provinces: [], subjectTypes: [] });
const year = ref<number | undefined>();
const province = ref("");
const subjectType = ref("");
async function load() {
  const { data } = await api.get("/public/plans", { params: { year: year.value, province: province.value, subjectType: subjectType.value } });
  items.value = data.items || [];
  Object.assign(filters, data.filters || {});
}
onMounted(load);
</script>
