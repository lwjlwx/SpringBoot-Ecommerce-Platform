<script setup>
import { reactive, ref } from "vue";
import { useRouter } from "vue-router";
import { put, post } from "../api";
import { state, toast, logout } from "../store";
import Icon from "../components/Icon.vue";
const router = useRouter(),
  nickname = ref(state.user?.nickname || ""),
  password = reactive({ oldPassword: "", newPassword: "", confirm: "" }),
  busy = ref(""),
  error = ref("");
async function saveProfile() {
  busy.value = "profile";
  error.value = "";
  try {
    state.user = await put("/auth/profile", {
      nickname: nickname.value.trim(),
    });
    toast("昵称已更新");
  } catch (e) {
    error.value = e.message;
  } finally {
    busy.value = "";
  }
}
async function savePassword() {
  error.value = "";
  if (password.newPassword !== password.confirm) {
    error.value = "新密码两次输入不一致。";
    return;
  }
  busy.value = "password";
  try {
    await post("/auth/password", {
      oldPassword: password.oldPassword,
      newPassword: password.newPassword,
    });
    await logout();
    toast("密码已修改，请使用新密码重新登录");
    router.replace("/login");
  } catch (e) {
    error.value = e.message;
  } finally {
    busy.value = "";
  }
}
</script>
<template>
  <div class="page-heading">
    <div>
      <div class="eyebrow">YOUR PERSONAL SPACE</div>
      <h1>账户设置</h1>
      <p>管理个人信息与账号安全。</p>
    </div>
  </div>
  <div v-if="error" class="inline-error">{{ error }}</div>
  <div class="profile-grid">
    <section class="panel">
      <div class="profile-avatar">
        <span class="avatar">{{ state.user?.nickname?.slice(0, 1) }}</span>
        <div>
          <h3>{{ state.user?.nickname }}</h3>
          <small
            >{{ state.user?.username }} ·
            {{
              { BUYER: "买家", MERCHANT: "商家", ADMIN: "管理员" }[
                state.user?.role
              ]
            }}</small
          >
        </div>
      </div>
      <form @submit.prevent="saveProfile">
        <label class="field"
          ><span>用户名</span
          ><input :value="state.user?.username" disabled /></label
        ><label class="field"
          ><span>昵称</span
          ><input
            v-model="nickname"
            required
            maxlength="30"
            placeholder="请输入昵称" /></label
        ><button class="btn" :disabled="!!busy">
          {{ busy === "profile" ? "保存中…" : "保存个人信息" }}
        </button>
      </form>
    </section>
    <section class="panel">
      <div class="panel-title">
        <div>
          <h3>修改登录密码</h3>
          <p>定期更新密码，保护你的账号安全。</p>
        </div>
        <Icon name="lock" :size="24" />
      </div>
      <form @submit.prevent="savePassword">
        <label class="field"
          ><span>当前密码</span
          ><input
            v-model="password.oldPassword"
            required
            type="password"
            autocomplete="current-password" /></label
        ><label class="field"
          ><span>新密码</span
          ><input
            v-model="password.newPassword"
            required
            type="password"
            minlength="8"
            maxlength="64"
            autocomplete="new-password"
            placeholder="至少 8 位字符" /></label
        ><label class="field"
          ><span>再次输入新密码</span
          ><input
            v-model="password.confirm"
            required
            type="password"
            minlength="8"
            maxlength="64"
            autocomplete="new-password"
        /></label>
        <p class="inline-note" style="margin-bottom: 18px">
          修改成功后，所有已登录的会话将失效，需要重新登录。
        </p>
        <button class="btn btn-ghost" :disabled="!!busy">
          {{ busy === "password" ? "更新中…" : "更新密码" }}
        </button>
      </form>
    </section>
  </div>
</template>
<style scoped>
.profile-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 24px;
  max-width: 1000px;
}
.profile-grid > .panel {
  padding: 30px;
}
.profile-avatar {
  display: flex;
  align-items: center;
  gap: 16px;
  margin-bottom: 27px;
}
.profile-avatar > .avatar {
  width: 58px;
  height: 58px;
  font-size: 25px;
}
.profile-avatar small {
  color: #9da68f;
  font-size: 11px;
}
.profile-grid .panel-title {
  margin-bottom: 24px;
}
@media (max-width: 720px) {
  .profile-grid {
    grid-template-columns: 1fr;
  }
  .profile-grid > .panel {
    padding: 23px;
  }
}
</style>
