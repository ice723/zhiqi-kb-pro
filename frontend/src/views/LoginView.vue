<template>
  <div class="login-shell">
    <section class="login-brand">
      <div class="mark">招</div>
      <h1>高校招生咨询平台</h1>
      <p>登录后可查看留言回复、保存咨询记录，管理员可维护专业、计划、分数、公告和招生资料库。</p>
      <ul>
        <li>账号、密码与验证码登录</li>
        <li>管理员与考生权限区分</li>
        <li>前台内容可直接浏览</li>
      </ul>
    </section>
    <section class="login-panel">
      <div class="card">
        <h2>登录</h2>
        <p class="muted">请填写账号、密码和验证码。</p>
        <el-form label-position="top" @submit.prevent="onLogin">
          <el-form-item label="用户名">
            <el-input v-model="username" autocomplete="username" />
          </el-form-item>
          <el-form-item label="密码">
            <el-input v-model="password" type="password" show-password autocomplete="current-password" />
          </el-form-item>
          <el-form-item label="验证码">
            <div class="captcha-row">
              <el-input v-model="captchaCode" maxlength="8" autocomplete="off" placeholder="请输入验证码" />
              <button class="captcha-image" type="button" title="点击刷新验证码" :disabled="captchaLoading" @click="loadCaptcha">
                <img v-if="captchaImage" :src="captchaImage" alt="验证码，点击刷新" />
                <span v-else>加载中</span>
              </button>
            </div>
          </el-form-item>
          <el-button type="primary" style="width: 100%" :loading="loading" @click="onLogin">登录</el-button>
          <el-button style="width: 100%; margin: 10px 0 0" @click="$router.push('/')">返回首页</el-button>
        </el-form>
      </div>
    </section>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from "vue";
import { useRouter } from "vue-router";
import { ElMessage } from "element-plus";
import api from "../api";

const router = useRouter();
const username = ref("");
const password = ref("");
const captchaId = ref("");
const captchaCode = ref("");
const captchaImage = ref("");
const loading = ref(false);
const captchaLoading = ref(false);

async function loadCaptcha() {
  captchaLoading.value = true;
  try {
    const { data } = await api.get("/auth/captcha");
    captchaId.value = data.captchaId;
    captchaImage.value = data.image;
    captchaCode.value = "";
  } catch (err: any) {
    ElMessage.error(err?.response?.data?.message || "验证码加载失败");
  } finally {
    captchaLoading.value = false;
  }
}

async function onLogin() {
  if (!captchaId.value || !captchaCode.value.trim()) {
    ElMessage.error("请填写验证码");
    return;
  }
  loading.value = true;
  try {
    const { data } = await api.post("/auth/login", {
      tenantCode: "tenant-a",
      username: username.value,
      password: password.value,
      captchaId: captchaId.value,
      captchaCode: captchaCode.value
    });
    localStorage.setItem("token", data.token);
    localStorage.setItem("displayName", data.displayName);
    localStorage.setItem("tenantId", data.tenantId);
    localStorage.setItem("role", data.role);
    router.push(data.role === "ADMIN" ? "/admin" : "/");
  } catch (err: any) {
    ElMessage.error(err?.response?.data?.message || "登录失败");
    await loadCaptcha();
  } finally {
    loading.value = false;
  }
}

onMounted(loadCaptcha);
</script>

<style scoped>
.login-shell { min-height: 100vh; display: grid; grid-template-columns: 1.1fr 0.9fr; }
.login-brand {
  background: linear-gradient(160deg, #10202b, #0f766e);
  color: #fff; padding: 72px 64px;
}
.login-brand h1 { font-size: 36px; margin: 18px 0 12px; }
.login-brand p, .login-brand li { color: #d5e4ea; line-height: 1.7; }
.mark {
  width: 52px; height: 52px; border-radius: 16px; background: rgba(255,255,255,0.12);
  display: grid; place-items: center; font-size: 22px; font-weight: 700;
}
.login-panel { display: grid; place-items: center; padding: 32px; }
.card { width: min(420px, 100%); }
.captcha-row { display: flex; gap: 8px; width: 100%; align-items: center; }
.captcha-image {
  flex: 0 0 132px; height: 40px; padding: 0; border: 1px solid var(--line);
  border-radius: 10px; background: #f7fbfb; cursor: pointer; overflow: hidden;
}
.captcha-image img { display: block; width: 132px; height: 40px; }
@media (max-width: 900px) {
  .login-shell { grid-template-columns: 1fr; }
  .login-brand { padding: 36px 24px; }
}
</style>
