<template>
  <div class="page" style="max-width: 420px; padding-top: 12vh;">
    <div class="card">
      <h1>智企知识库</h1>
      <p class="muted">多租户企业资料问答。请选择租户，并填写账号、密码和验证码。</p>
      <el-form label-position="top" @submit.prevent="onLogin">
        <el-form-item label="租户">
          <el-select v-model="tenantCode" style="width: 100%">
            <el-option label="甲公司 tenant-a" value="tenant-a" />
            <el-option label="乙公司 tenant-b" value="tenant-b" />
          </el-select>
        </el-form-item>
        <el-form-item label="用户名">
          <el-input v-model="username" autocomplete="username" />
        </el-form-item>
        <el-form-item label="密码">
          <el-input v-model="password" type="password" show-password autocomplete="current-password" />
        </el-form-item>
        <el-form-item label="验证码">
          <div class="captcha-row">
            <el-input
              v-model="captchaCode"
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
        </el-form-item>
        <el-button type="primary" style="width: 100%" :loading="loading" @click="onLogin">登录</el-button>
      </el-form>
    </div>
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
.captcha-row {
  display: flex;
  gap: 8px;
  width: 100%;
  align-items: center;
}
.captcha-image {
  flex: 0 0 132px;
  height: 40px;
  padding: 0;
  border: 1px solid var(--line);
  border-radius: 6px;
  background: #f7f3ea;
  cursor: pointer;
  overflow: hidden;
}
.captcha-image img {
  display: block;
  width: 132px;
  height: 40px;
}
.captcha-image:disabled {
  cursor: wait;
  opacity: 0.7;
}
</style>
