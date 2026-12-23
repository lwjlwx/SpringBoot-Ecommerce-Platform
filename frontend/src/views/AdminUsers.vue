<script setup>
import { ref, reactive, computed, onMounted } from "vue";
import { api, post, dateTime } from "../api";
import { toast, askConfirm, state } from "../store";
import Icon from "../components/Icon.vue";
import Modal from "../components/Modal.vue";
import LoadState from "../components/LoadState.vue";
const users = ref([]),
  loading = ref(true),
  error = ref(""),
  q = ref(""),
  role = ref(""),
  show = ref(false),
  busy = ref(false),
  formError = ref("");
const form = reactive({
    username: "",
    password: "",
    nickname: "",
    role: "MERCHANT",
  }),
  labels = { BUYER: "买家", MERCHANT: "商家", ADMIN: "管理员" };
const filtered = computed(() =>
  users.value.filter(
    (u) =>
      (!role.value || u.role === role.value) &&
      (!q.value ||
        [u.username, u.nickname].some((v) =>
          String(v).toLowerCase().includes(q.value.toLowerCase()),
        )),
  ),
);
async function load() {
  loading.value = true;
  error.value = "";
  try {
    users.value = await api("/admin/users");
  } catch (e) {
    error.value = e.message;
  } finally {
    loading.value = false;
  }
}
function open() {
  Object.assign(form, {
    username: "",
    password: "",
    nickname: "",
    role: "MERCHANT",
  });
  formError.value = "";
  show.value = true;
}
async function create() {
  busy.value = true;
  formError.value = "";
  try {
    await post("/admin/users", {
      username: form.username.trim(),
      password: form.password,
      nickname: form.nickname.trim(),
      role: form.role,
    });
    show.value = false;
    toast("账号已创建，可使用初始密码登录");
    await load();
  } catch (e) {
    formError.value = e.message;
  } finally {
    busy.value = false;
  }
}
async function toggle(u) {
  if (
    !(await askConfirm(
      u.enabled
        ? `禁用「${u.nickname}」后，其登录与业务操作将受到限制。确认禁用？`
        : `确认恢复「${u.nickname}」的账号使用权限？`,
      u.enabled ? "禁用账号" : "启用账号",
      u.enabled,
    ))
  )
    return;
  busy.value = true;
  try {
    await post(`/admin/users/${u.id}/status`, { enabled: !u.enabled });
    toast(u.enabled ? "账号已禁用" : "账号已启用");
    await load();
  } catch (e) {
    toast(e.message, "error");
  } finally {
    busy.value = false;
  }
}
onMounted(load);
</script>
<template>
  <div class="page-heading">
    <div>
      <div class="eyebrow">PEOPLE & PERMISSIONS</div>
      <h1>用户与商家管理</h1>
      <p>维护账号状态，为商家开通经营权限。</p>
    </div>
    <button class="btn" @click="open">
      <Icon name="plus" :size="17" />新增账号
    </button>
  </div>
  <div class="toolbar">
    <div class="tabs">
      <button :class="{ active: !role }" @click="role = ''">
        全部账号 {{ users.length }}</button
      ><button
        v-for="(label, key) in labels"
        :key="key"
        :class="{ active: role === key }"
        @click="role = key"
      >
        {{ label }}
      </button>
    </div>
    <input v-model="q" placeholder="搜索用户名或昵称" aria-label="搜索用户" />
  </div>
  <LoadState :loading="loading" :error="error" @retry="load"
    ><div class="panel users-table">
      <div class="table-wrap">
        <table class="data-table">
          <thead>
            <tr>
              <th>用户</th>
              <th>用户名</th>
              <th>账号身份</th>
              <th>注册时间</th>
              <th>账号状态</th>
              <th>操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="u in filtered" :key="u.id">
              <td>
                <div class="row">
                  <span class="avatar">{{ u.nickname?.slice(0, 1) }}</span
                  ><b>{{ u.nickname }}</b>
                </div>
              </td>
              <td>{{ u.username }}</td>
              <td>
                <span class="role-tag" :class="u.role">{{
                  labels[u.role]
                }}</span>
              </td>
              <td class="muted">{{ dateTime(u.createdAt) }}</td>
              <td>
                <span class="user-status" :class="{ disabled: !u.enabled }"
                  ><i></i>{{ u.enabled ? "正常使用" : "已禁用" }}</span
                >
              </td>
              <td>
                <button
                  v-if="u.role !== 'ADMIN' && u.id !== state.user?.id"
                  class="text-button"
                  :class="{ 'danger-text': u.enabled }"
                  :disabled="busy"
                  @click="toggle(u)"
                >
                  {{ u.enabled ? "禁用账号" : "恢复启用" }}</button
                ><span v-else class="muted">受保护账号</span>
              </td>
            </tr>
            <tr v-if="!filtered.length">
              <td colspan="6" class="empty-table">没有匹配的账号</td>
            </tr>
          </tbody>
        </table>
      </div>
    </div></LoadState
  ><Modal v-if="show" title="创建新账号" :busy="busy" @close="show = false"
    ><form id="user-form" @submit.prevent="create">
      <div v-if="formError" class="inline-error">{{ formError }}</div>
      <div class="inline-note" style="margin-bottom: 20px">
        商家账号由管理员开通，创建后即可进入商家工作台发布商品。请提醒用户首次登录后修改初始密码。
      </div>
      <label class="field"
        ><span>账号身份</span
        ><select v-model="form.role">
          <option value="MERCHANT">商家 · 可管理商品与订单</option>
          <option value="BUYER">买家 · 可浏览和购买商品</option>
        </select></label
      ><label class="field"
        ><span>用户名</span
        ><input
          v-model="form.username"
          required
          pattern="[A-Za-z][A-Za-z0-9_]{2,31}"
          maxlength="32"
          autocomplete="off"
          placeholder="3–32 位，以字母开头" /></label
      ><label class="field"
        ><span>昵称 / 商家名称</span
        ><input
          v-model="form.nickname"
          required
          maxlength="30"
          placeholder="例如：云集家居旗舰店" /></label
      ><label class="field"
        ><span>初始密码</span
        ><input
          v-model="form.password"
          required
          type="password"
          minlength="8"
          maxlength="64"
          autocomplete="new-password"
          placeholder="8–64 位字符"
      /></label>
    </form>
    <template #footer
      ><button class="btn btn-ghost" :disabled="busy" @click="show = false">
        取消</button
      ><button class="btn" form="user-form" :disabled="busy">
        {{ busy ? "创建中…" : "确认创建" }}
      </button></template
    ></Modal
  >
</template>
<style scoped>
.users-table {
  padding: 0 !important;
  overflow: hidden;
}
.users-table .row > b {
  font-size: 12px;
  font-weight: 500;
}
.users-table .avatar {
  height: 32px;
  width: 32px;
  font-size: 13px;
}
.role-tag {
  padding: 4px 10px;
  font-size: 11px;
  background: #eef3e7;
  color: #7c9866;
  border-radius: 5px;
}
.role-tag.MERCHANT {
  background: #f7eddf;
  color: #b59868;
}
.role-tag.ADMIN {
  background: #eaf0f5;
  color: #7b94a8;
}
.user-status {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 11px;
  color: #7c9a69;
}
.user-status i {
  height: 5px;
  width: 5px;
  border-radius: 50%;
  background: #90b17b;
}
.user-status.disabled {
  color: #bd917d;
}
.user-status.disabled i {
  background: #c69b87;
}
.users-table .text-button {
  font-size: 11px;
}
.users-table td > .muted {
  font-size: 11px;
}
</style>
