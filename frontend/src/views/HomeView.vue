<template>
  <div class="page">
    <section class="hero">
      <h1>{{ profile.platform_name || "高校招生咨询平台" }}</h1>
      <p>{{ profile.overview }}</p>
      <div style="margin-top:18px; display:flex; gap:10px; flex-wrap:wrap;">
        <el-button type="primary" @click="$router.push('/consult')">进入智能咨询</el-button>
        <el-button @click="$router.push('/messages')">留言咨询</el-button>
      </div>
    </section>

    <div class="grid-3">
      <article class="card">
        <div class="pill">学校概况</div>
        <h3>报考服务</h3>
        <p class="muted">{{ profile.contact_hint }}</p>
      </article>
      <article class="card">
        <div class="pill">查询入口</div>
        <h3>计划与分数</h3>
        <p class="muted">按年份、省份、科类查询招生计划和历年分数。</p>
        <router-link to="/plans">查看招生计划</router-link>
      </article>
      <article class="card">
        <div class="pill">咨询入口</div>
        <h3>智能问答</h3>
        <p class="muted">基于招生资料库回答，并在答案下方给出引用。</p>
        <router-link to="/faq">查看常见问题</router-link>
      </article>
    </div>

    <div class="section-title"><h2>最新公告</h2><router-link to="/notices">全部公告</router-link></div>
    <div class="grid-2">
      <article v-for="item in notices" :key="item.id" class="card">
        <div class="muted">{{ item.published_at }} · {{ item.category }}</div>
        <h3><router-link :to="'/notices/' + item.id">{{ item.title }}</router-link></h3>
        <p class="muted">{{ item.summary }}</p>
      </article>
    </div>

    <div class="section-title"><h2>热门专业</h2><router-link to="/majors">全部专业</router-link></div>
    <div class="grid-3">
      <article v-for="item in majors" :key="item.id" class="card">
        <div class="pill">{{ item.category }}</div>
        <h3><router-link :to="'/majors/' + item.id">{{ item.name }}</router-link></h3>
        <p class="muted">学制 {{ item.duration }} · 学费 {{ item.tuition }} 元/年</p>
      </article>
    </div>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from "vue";
import api from "../api";

const profile = ref<any>({});
const notices = ref<any[]>([]);
const majors = ref<any[]>([]);

onMounted(async () => {
  const { data } = await api.get("/public/home");
  profile.value = data.profile || {};
  notices.value = data.notices || [];
  majors.value = data.hotMajors || [];
});
</script>
