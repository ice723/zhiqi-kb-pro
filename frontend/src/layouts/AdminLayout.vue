<template>
  <div class="admin-shell">
    <aside>
      <div class="brand">
        <span class="mark">管</span>
        <div>
          <strong>招生管理后台</strong>
          <small>{{ displayName }}</small>
        </div>
      </div>
      <router-link to="/admin">总览</router-link>
      <router-link to="/admin/majors">专业维护</router-link>
      <router-link to="/admin/plans">招生计划</router-link>
      <router-link to="/admin/scores">历年分数</router-link>
      <router-link to="/admin/notices">公告简章</router-link>
      <router-link to="/admin/faqs">常见问题</router-link>
      <router-link to="/admin/messages">留言回复</router-link>
      <router-link to="/admin/kb">招生资料库</router-link>
      <router-link to="/">返回前台</router-link>
      <button @click="logout">退出登录</button>
    </aside>
    <section class="admin-main">
      <router-view />
    </section>
  </div>
</template>

<script setup lang="ts">
import { useRouter } from "vue-router";
const router = useRouter();
const displayName = localStorage.getItem("displayName") || "管理员";
function logout() {
  for (const key of ["token", "displayName", "role", "tenantId"]) localStorage.removeItem(key);
  router.push("/login");
}
</script>

<style scoped>
.admin-shell { display: grid; grid-template-columns: 240px minmax(0, 1fr); min-height: 100vh; }
aside {
  background: #10202b; color: #e8eef3; padding: 20px 16px;
  display: flex; flex-direction: column; gap: 8px;
}
.brand { display: flex; gap: 10px; align-items: center; margin-bottom: 12px; }
.brand small { display: block; color: #93a4b3; }
.mark {
  width: 36px; height: 36px; border-radius: 12px; background: #0f766e;
  display: grid; place-items: center; font-weight: 700;
}
aside a, aside button {
  color: #c5d2dc; padding: 10px 12px; border-radius: 10px; background: none; border: 0;
  text-align: left; font: inherit; cursor: pointer;
}
aside a.router-link-active { background: rgba(15, 118, 110, 0.28); color: #fff; }
.admin-main { padding: 24px; }
@media (max-width: 900px) {
  .admin-shell { grid-template-columns: 1fr; }
}
</style>
