<template>
  <div class="login-shell">
    <section class="login-brand">
      <div class="brand-mark" aria-hidden="true">智</div>
      <p class="brand-kicker">企业知识库问答</p>
      <h1>智企知识库</h1>
      <p class="brand-lead">按租户隔离资料，上传文档后即可提问。回答会带上引用，方便核对原文。</p>
      <ul class="brand-points">
        <li>
          <strong>多租户隔离</strong>
          <span>甲公司与乙公司的知识库互不可见。</span>
        </li>
        <li>
          <strong>文档入库</strong>
          <span>支持 Markdown、TXT 和 PDF，入库完成后即可检索。</span>
        </li>
        <li>
          <strong>引用问答</strong>
          <span>回答下方列出资料编号和摘录，便于核对来源。</span>
        </li>
      </ul>
    </section>

    <section class="login-panel">
      <div class="login-card">
        <div class="login-card-head">
          <h2>登录工作台</h2>
          <p>请选择租户，并填写账号、密码和验证码。</p>
        </div>
        <el-form label-position="top" @submit.prevent="onLogin">
          <el-form-item label="租户">
            <el-select v-model="tenantCode" style="width: 100%" size="large">
              <el-option label="甲公司 tenant-a" value="tenant-a" />
              <el-option label="乙公司 tenant-b" value="tenant-b" />
            </el-select>
          </el-form-item>
          <el-form-item label="用户名">
            <el-input v-model="username" size="large" placeholder="请输入用户名" autocomplete="username" />
          </el-form-item>
          <el-form-item label="密码">
            <el-input
              v-model="password"
              size="large"
              type="password"
              show-password
              placeholder="请输入密码"
              autocomplete="current-password"
            />
          </el-form-item>
          <el-form-item label="验证码">
            <div class="captcha-row">
              <el-input
                v-model="captchaCode"
                size="large"
                maxlength="8"
                autocomplete="off"
                placeholder="请输入验证码"
              />
              <button
                class="captcha-image"
                type="button"
                title="点击刷新验证码"
                :disabled="captchaLoading"
                @click="loadCaptcha"
              >
                <img v-if="captchaImage" :src="captchaImage" alt="验证码，点击刷新" />
                <span v-else>加载中</span>
              </button>
            </div>
            <p class="captcha-hint">看不清时点击右侧图片刷新</p>
          </el-form-item>
          <el-button class="login-submit" type="primary" size="large" :loading="loading" @click="onLogin">登录</el-button>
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
const tenantCode = ref("tenant-a");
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
    captchaId.value = "";
    captchaImage.value = "";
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
      tenantCode: tenantCode.value,
      username: username.value,
      password: password.value,
      captchaId: captchaId.value,
      captchaCode: captchaCode.value
    });
    localStorage.setItem("token", data.token);
    localStorage.setItem("displayName", data.displayName);
    localStorage.setItem("tenantId", data.tenantId);
    router.push("/");
  } catch (err: any) {
    ElMessage.error(err?.response?.data?.message || "登录失败");
    await loadCaptcha();
  } finally {
    loading.value = false;
  }
}

onMounted(() => {
  loadCaptcha();
});
</script>

<style scoped>
.login-shell {
  min-height: 100vh;
  display: grid;
  grid-template-columns: minmax(320px, 1.05fr) minmax(380px, 0.95fr);
  background:
    radial-gradient(circle at 12% 18%, rgba(20, 184, 166, 0.18), transparent 32%),
    linear-gradient(160deg, #10202b 0%, #163244 52%, #0f766e 140%);
}

.login-brand {
  color: #f4fbfa;
  padding: 72px 64px;
  display: flex;
  flex-direction: column;
  justify-content: center;
}

.brand-mark {
  width: 52px;
  height: 52px;
  border-radius: 16px;
  display: grid;
  place-items: center;
  background: rgba(255, 255, 255, 0.12);
  border: 1px solid rgba(255, 255, 255, 0.16);
  font-size: 24px;
  font-weight: 700;
  margin-bottom: 28px;
}

.brand-kicker {
  margin: 0 0 10px;
  letter-spacing: 0.16em;
  font-size: 12px;
  color: #9ee0d8;
}

.login-brand h1 {
  margin: 0;
  font-size: 42px;
  line-height: 1.15;
  letter-spacing: 0.02em;
}

.brand-lead {
  margin: 16px 0 0;
  max-width: 420px;
  color: #d5e4ea;
  line-height: 1.7;
  font-size: 16px;
}

.brand-points {
  list-style: none;
  margin: 36px 0 0;
  padding: 0;
  display: grid;
  gap: 14px;
  max-width: 440px;
}

.brand-points li {
  padding: 14px 16px;
  border-radius: 14px;
  background: rgba(255, 255, 255, 0.06);
  border: 1px solid rgba(255, 255, 255, 0.08);
}

.brand-points strong {
  display: block;
  margin-bottom: 4px;
  font-size: 15px;
}

.brand-points span {
  color: #c5d5de;
  font-size: 13px;
  line-height: 1.6;
}

.login-panel {
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 40px 32px;
  background: linear-gradient(180deg, rgba(238, 242, 246, 0.92), #eef2f6);
}

.login-card {
  width: min(440px, 100%);
  background: #fff;
  border: 1px solid var(--line);
  border-radius: 22px;
  padding: 32px 30px 28px;
  box-shadow: var(--shadow);
}

.login-card-head h2 {
  margin: 0;
  font-size: 26px;
}

.login-card-head p {
  margin: 8px 0 22px;
  color: var(--muted);
  line-height: 1.6;
}

.login-card :deep(.el-form-item) {
  margin-bottom: 18px;
}

.login-card :deep(.el-form-item__label) {
  color: var(--ink-soft);
  font-weight: 600;
}

.captcha-row {
  display: flex;
  gap: 10px;
  width: 100%;
  align-items: stretch;
}

.captcha-row :deep(.el-input__wrapper) {
  min-height: 44px;
}

.captcha-image {
  flex: 0 0 132px;
  height: 44px;
  padding: 0;
  border: 1px solid var(--line);
  border-radius: 10px;
  background: #f7f3ea;
  cursor: pointer;
  overflow: hidden;
}

.captcha-image img {
  display: block;
  width: 132px;
  height: 44px;
}

.captcha-image:disabled {
  cursor: wait;
  opacity: 0.7;
}

.captcha-hint {
  margin: 8px 0 0;
  color: var(--muted);
  font-size: 12px;
}

.login-submit {
  width: 100%;
  margin-top: 6px;
  height: 44px;
  font-weight: 700;
}

@media (max-width: 900px) {
  .login-shell {
    grid-template-columns: 1fr;
  }
  .login-brand {
    padding: 36px 24px 12px;
  }
  .login-brand h1 { font-size: 32px; }
  .brand-points { display: none; }
  .login-panel { padding: 16px 16px 32px; background: transparent; }
  .login-card { box-shadow: none; }
}
</style>
