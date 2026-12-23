<template>
  <div class="page" style="max-width: 420px; padding-top: 12vh;">
    <div class="card">
      <h1>智企知识库</h1>
      <p class="muted">多租户企业资料问答。演示账号见登录框下方。</p>
      <el-form label-position="top" @submit.prevent="onLogin">
        <el-form-item label="租户">
          <el-select v-model="tenantCode" style="width: 100%">
            <el-option label="甲公司 tenant-a" value="tenant-a" />
            <el-option label="乙公司 tenant-b" value="tenant-b" />
          </el-select>
        </el-form-item>
        <el-form-item label="用户名">
          <el-input v-model="username" />
        </el-form-item>
        <el-form-item label="密码">
          <el-input v-model="password" type="password" show-password />
        </el-form-item>
        <el-button type="primary" style="width: 100%" :loading="loading" @click="onLogin">登录</el-button>
      </el-form>
      <p class="muted" style="margin-top: 16px;">甲公司 / 乙公司管理员：admin / Admin@123</p>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref } from "vue";
import { useRouter } from "vue-router";
import { ElMessage } from "element-plus";
import api from "../api";

const router = useRouter();
const tenantCode = ref("tenant-a");
const username = ref("admin");
const password = ref("Admin@123");
const loading = ref(false);

async function onLogin() {
  loading.value = true;
  try {
    const { data } = await api.post("/auth/login", {
      tenantCode: tenantCode.value,
      username: username.value,
      password: password.value
    });
    localStorage.setItem("token", data.token);
    localStorage.setItem("displayName", data.displayName);
    localStorage.setItem("tenantId", data.tenantId);
    router.push("/");
  } catch (err: any) {
    ElMessage.error(err?.response?.data?.message || "登录失败");
  } finally {
    loading.value = false;
  }
}
</script>
