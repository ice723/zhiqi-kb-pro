<template>
  <div class="site">
    <header class="topbar">
      <div class="topbar-inner">
        <router-link to="/" class="brand">
          <span class="mark">招</span>
          <span>
            <strong>高校招生咨询平台</strong>
            <small>专业 · 计划 · 分数 · 智能咨询</small>
          </span>
        </router-link>
        <nav>
          <router-link to="/">首页</router-link>
          <router-link to="/majors">专业介绍</router-link>
          <router-link to="/plans">招生计划</router-link>
          <router-link to="/scores">历年分数</router-link>
          <router-link to="/notices">招生公告</router-link>
          <router-link to="/faq">常见问题</router-link>
          <router-link to="/messages">留言咨询</router-link>
          <router-link to="/consult">智能咨询</router-link>
        </nav>
        <div class="actions">
          <router-link v-if="role === 'ADMIN'" to="/admin">管理后台</router-link>
          <router-link v-if="!token" to="/login">登录</router-link>
          <button v-else class="linkish" @click="logout">退出</button>
        </div>
      </div>
    </header>
    <main>
      <router-view />
    </main>
    <footer class="footer">
      <div>高校招生咨询平台 · 计划人数与分数线以已收录公开记录为准，填报时请核对省级招生主管部门公布信息</div>
    </footer>
  </div>
</template>

<script setup lang="ts">
import { computed } from "vue";
import { useRouter } from "vue-router";

const router = useRouter();
const token = computed(() => localStorage.getItem("token"));
const role = computed(() => localStorage.getItem("role"));

function logout() {
  localStorage.removeItem("token");
  localStorage.removeItem("displayName");
  localStorage.removeItem("role");
  localStorage.removeItem("tenantId");
  router.push("/");
}
</script>

<style scoped>
.site { min-height: 100vh; display: flex; flex-direction: column; }
.topbar { background: #10202b; color: #e8eef3; position: sticky; top: 0; z-index: 20; }
.topbar-inner {
  max-width: 1280px; margin: 0 auto; padding: 14px 20px;
  display: flex; gap: 18px; align-items: center;
}
.brand { display: flex; gap: 10px; align-items: center; min-width: 220px; }
.brand small { display: block; color: #93a4b3; font-size: 12px; }
.mark {
  width: 38px; height: 38px; border-radius: 12px; background: #0f766e;
  display: grid; place-items: center; font-weight: 700;
}
nav { display: flex; flex-wrap: wrap; gap: 12px; flex: 1; }
nav a { color: #c5d2dc; font-size: 14px; }
nav a.router-link-active { color: #fff; }
.actions { display: flex; gap: 12px; align-items: center; }
.actions a, .linkish { color: #e8eef3; background: none; border: 0; cursor: pointer; font: inherit; }
main { flex: 1; }
.footer { padding: 20px; text-align: center; color: #6b7c8a; font-size: 13px; }
@media (max-width: 900px) {
  .topbar-inner { flex-direction: column; align-items: flex-start; }
}
</style>
