<script setup>
import { reactive, ref } from "vue";
import { useRoute, useRouter } from "vue-router";
import { post } from "../api";
import { setSession, toast } from "../store";
import Icon from "../components/Icon.vue";
const route = useRoute(),
  router = useRouter(),
  register = ref(false),
  busy = ref(false),
  error = ref(""),
  showPassword = ref(false);
const form = reactive({
  username: "",
  password: "",
  nickname: "",
  confirm: "",
});
const demos = [
  { name: "买家", username: "buyer", password: "buyer123" },
  { name: "商家", username: "merchant", password: "merchant123" },
  { name: "管理员", username: "admin", password: "admin123" },
];
async function submit() {
  error.value = "";
  if (register.value && form.password !== form.confirm) {
    error.value = "两次输入的密码不一致。";
    return;
  }
  busy.value = true;
  try {
    const r = await post(register.value ? "/auth/register" : "/auth/login", {
      username: form.username.trim(),
      password: form.password,
      nickname: form.nickname.trim(),
    });
    setSession(r);
    toast(
      register.value
        ? "注册成功，欢迎来到云集"
        : "欢迎回来，" + r.user.nickname,
    );
    const target =
      r.user.role === "ADMIN"
        ? "/admin"
        : r.user.role === "MERCHANT"
          ? "/merchant"
          : "/";
    const redirect = route.query.redirect;
    router.replace(
      typeof redirect === "string" &&
        redirect.startsWith("/") &&
        !redirect.startsWith("//")
        ? redirect
        : target,
    );
  } catch (e) {
    error.value = e.message;
  } finally {
    busy.value = false;
  }
}
function demo(d) {
  form.username = d.username;
  form.password = d.password;
  register.value = false;
  error.value = "";
}
</script>
<template>
  <div class="login-layout">
    <section class="login-art">
      <div class="eyebrow">WELCOME TO YUNJI</div>
      <h1>把喜欢的日常，<br />装进生活里。</h1>
      <p>好物与好心情，都在这里等你。</p>
      <img src="/images/chair.svg" alt="舒适家居座椅" />
      <div class="login-art-footer"><span>✳</span> EVERYDAY, BETTER.</div>
    </section>
    <section class="login-form">
      <div class="eyebrow">YOUR EVERYDAY COMPANION</div>
      <h2>{{ register ? "遇见云集，开启美好" : "欢迎回来。" }}</h2>
      <p>
        {{
          register
            ? "创建买家账号，收藏每一份心动。"
            : "登录你的账号，让喜欢继续发生。"
        }}
      </p>
      <form @submit.prevent="submit">
        <div v-if="error" class="inline-error" role="alert">{{ error }}</div>
        <label class="field"
          ><span>用户名</span
          ><input
            v-model="form.username"
            required
            minlength="3"
            maxlength="32"
            pattern="[A-Za-z][A-Za-z0-9_]{2,31}"
            autocomplete="username"
            placeholder="3–32 位，以字母开头" /></label
        ><label v-if="register" class="field"
          ><span>昵称</span
          ><input
            v-model="form.nickname"
            required
            maxlength="30"
            placeholder="你希望我们如何称呼你" /></label
        ><label class="field"
          ><span>密码</span>
          <div class="password-field">
            <input
              v-model="form.password"
              :type="showPassword ? 'text' : 'password'"
              required
              minlength="8"
              maxlength="64"
              :autocomplete="register ? 'new-password' : 'current-password'"
              placeholder="请输入至少 8 位密码"
            /><button type="button" @click="showPassword = !showPassword">
              {{ showPassword ? "隐藏" : "显示" }}
            </button>
          </div></label
        ><label v-if="register" class="field"
          ><span>确认密码</span
          ><input
            v-model="form.confirm"
            type="password"
            required
            minlength="8"
            maxlength="64"
            autocomplete="new-password"
            placeholder="请再次输入密码" /></label
        ><button class="btn btn-block" :disabled="busy">
          {{ busy ? "正在处理…" : register ? "创建账号" : "登录云集"
          }}<Icon name="arrow" :size="17" />
        </button>
      </form>
      <div class="login-switch">
        {{ register ? "已有账号？" : "还没有云集账号？"
        }}<button
          @click="
            register = !register;
            error = '';
          "
        >
          {{ register ? "立即登录" : "免费注册" }}
        </button>
      </div>
      <div class="demo-accounts">
        <div><span></span> 毕业设计演示账号 <span></span></div>
        <p>选择身份填入账号密码，然后点击登录。</p>
        <div class="demo-buttons">
          <button v-for="d in demos" :key="d.username" @click="demo(d)">
            <Icon
              :name="
                d.username === 'buyer'
                  ? 'user'
                  : d.username === 'merchant'
                    ? 'home'
                    : 'shield'
              "
              :size="17"
            />{{ d.name }}
          </button>
        </div>
        <small
          >买家：buyer / buyer123 · 商家：merchant / merchant123<br />管理员：admin
          / admin123</small
        >
      </div>
    </section>
  </div>
</template>
<style scoped>
.login-layout {
  display: grid;
  grid-template-columns: 1.05fr 1fr;
  max-width: 1030px;
  margin: 25px auto 0;
  background: white;
  border: 1px solid var(--line);
  border-radius: 18px;
  overflow: hidden;
  min-height: 650px;
}
.login-art {
  padding: 47px;
  background: #e6ecda;
  position: relative;
  overflow: hidden;
}
.login-art > .eyebrow {
  font-size: 11px;
  color: #7a8e68;
}
.login-art h1 {
  font-size: 35px;
  line-height: 1.5;
  margin-top: 18px;
}
.login-art > p {
  color: #8d9c7b;
  font-size: 12px;
  margin-top: 13px;
}
.login-art img {
  width: 115%;
  max-width: none;
  position: absolute;
  left: -18px;
  bottom: 25px;
  mix-blend-mode: multiply;
}
.login-art-footer {
  position: absolute;
  bottom: 25px;
  left: 46px;
  font-size: 11px;
  letter-spacing: 2px;
  color: #8c9d78;
}
.login-art-footer span {
  font-size: 25px;
  vertical-align: middle;
  margin-right: 13px;
}
.login-form {
  padding: 49px 51px;
}
.login-form > .eyebrow {
  font-size: 11px;
}
.login-form > h2 {
  font-size: 29px;
}
.login-form > p {
  font-size: 12px;
  color: #9aa48d;
  margin-top: 9px;
}
.login-form form {
  margin-top: 29px;
}
.login-form .field > span {
  font-size: 11px;
}
.login-form .field input {
  font-size: 12px;
}
.password-field {
  position: relative;
}
.password-field input {
  padding-right: 50px;
}
.password-field button {
  position: absolute;
  right: 10px;
  top: 50%;
  transform: translateY(-50%);
  color: #9aa58b;
  font-size: 11px;
}
.login-form .btn {
  margin-top: 6px;
  font-size: 12px;
  gap: 25px;
  padding: 13px;
}
.login-switch {
  font-size: 11px;
  text-align: center;
  color: #9ba48f;
  margin-top: 18px;
}
.login-switch button {
  color: #527342;
  font-weight: 600;
}
.demo-accounts {
  margin-top: 27px;
}
.demo-accounts > div:first-child {
  display: flex;
  align-items: center;
  gap: 12px;
  color: #a6ad9a;
  font-size: 11px;
  justify-content: center;
}
.demo-accounts > div:first-child span {
  height: 1px;
  background: var(--line);
  flex: 1;
}
.demo-accounts > p {
  color: #9fa894;
  font-size: 11px;
  text-align: center;
  margin: 10px 0;
}
.demo-buttons {
  display: flex;
  gap: 8px;
}
.demo-buttons button {
  flex: 1;
  border: 1px solid var(--line);
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  padding: 10px 8px;
  border-radius: 7px;
  color: #7e9170;
  font-size: 11px;
}
.demo-buttons button:hover {
  background: #f0f5e8;
}
.demo-accounts > small {
  display: block;
  font-size: 11px;
  text-align: center;
  color: #a9b19f;
  margin-top: 12px;
  line-height: 1.9;
}
@media (max-width: 800px) {
  .login-form {
    padding: 35px;
  }
  .login-art {
    padding: 35px;
  }
  .login-art h1 {
    font-size: 30px;
  }
  .login-art img {
    width: 135%;
    bottom: 90px;
    left: -35px;
  }
  .login-layout {
    min-height: 620px;
  }
}
@media (max-width: 600px) {
  .login-layout {
    display: block;
    margin-top: 10px;
  }
  .login-art {
    padding: 23px 26px;
    height: 170px;
  }
  .login-art > .eyebrow {
    font-size: 11px;
  }
  .login-art h1 {
    font-size: 23px;
    margin-top: 10px;
    line-height: 1.35;
  }
  .login-art > p {
    font-size: 11px;
    margin-top: 7px;
  }
  .login-art img {
    width: 180px;
    left: auto;
    right: -10px;
    bottom: -16px;
  }
  .login-art-footer {
    display: none;
  }
  .login-form {
    padding: 29px 26px;
  }
  .login-form > h2 {
    font-size: 26px;
  }
  .login-form form {
    margin-top: 24px;
  }
}
</style>
