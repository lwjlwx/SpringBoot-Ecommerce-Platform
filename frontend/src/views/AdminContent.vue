<script setup>
import { ref, reactive, computed, onMounted } from "vue";
import { useRoute } from "vue-router";
import { api, post, del, money, dateTime } from "../api";
import { toast, askConfirm } from "../store";
import Icon from "../components/Icon.vue";
import Modal from "../components/Modal.vue";
import LoadState from "../components/LoadState.vue";
const route = useRoute(),
  section = computed(() => route.params.section),
  list = ref([]),
  loading = ref(true),
  error = ref(""),
  q = ref(""),
  show = ref(false),
  busy = ref(false),
  formError = ref(""),
  page = ref(0);
const config = {
  categories: {
    title: "商品分类",
    subtitle: "用清晰的分类，让买家更快找到心动好物。",
    label: "新增分类",
    endpoint: "/categories",
    create: "/admin/categories",
  },
  announcements: {
    title: "平台公告",
    subtitle: "发布商城动态、服务提示与活动通知。",
    label: "发布公告",
    endpoint: "/announcements",
    create: "/admin/announcements",
  },
  coupons: {
    title: "营销优惠券",
    subtitle: "设置优惠策略，为平台交易带来更多可能。",
    label: "发布优惠券",
    endpoint: "/admin/coupons",
    create: "/admin/coupons",
  },
  audit: {
    title: "操作审计日志",
    subtitle: "追踪关键业务操作，保留可核查的管理记录。",
    endpoint: "/admin/audit-logs",
  },
};
const current = computed(() => config[section.value]),
  form = reactive({
    name: "",
    icon: "grid",
    title: "",
    content: "",
    code: "",
    discount: 20,
    minAmount: 100,
    expiresAt: "",
  });
const filtered = computed(() =>
  list.value.filter(
    (i) =>
      !q.value ||
      Object.values(i).some(
        (v) =>
          typeof v === "string" &&
          v.toLowerCase().includes(q.value.toLowerCase()),
      ),
  ),
);
const visibleLogs = computed(() =>
    filtered.value.slice(page.value * 20, page.value * 20 + 20),
  ),
  totalPages = computed(() =>
    Math.max(1, Math.ceil(filtered.value.length / 20)),
  );
async function load() {
  loading.value = true;
  error.value = "";
  try {
    list.value = await api(current.value.endpoint);
    page.value = Math.min(page.value, totalPages.value - 1);
  } catch (e) {
    error.value = e.message;
  } finally {
    loading.value = false;
  }
}
function open() {
  Object.assign(form, {
    name: "",
    icon: "grid",
    title: "",
    content: "",
    code: "",
    discount: 20,
    minAmount: 100,
    expiresAt: "",
  });
  formError.value = "";
  show.value = true;
}
async function submit() {
  formError.value = "";
  let payload;
  if (section.value === "categories")
    payload = { name: form.name.trim(), icon: form.icon };
  if (section.value === "announcements")
    payload = { title: form.title.trim(), content: form.content.trim() };
  if (section.value === "coupons") {
    if (new Date(form.expiresAt) <= new Date()) {
      formError.value = "优惠券有效期必须晚于当前时间。";
      return;
    }
    if (Number(form.discount) > Number(form.minAmount)) {
      formError.value = "优惠金额不能超过最低使用门槛。";
      return;
    }
    payload = {
      name: form.name.trim(),
      code: form.code.trim(),
      discount: Number(form.discount),
      minAmount: Number(form.minAmount),
      expiresAt:
        form.expiresAt.length === 16 ? form.expiresAt + ":00" : form.expiresAt,
    };
  }
  busy.value = true;
  try {
    await post(current.value.create, payload);
    show.value = false;
    toast("发布成功");
    await load();
  } catch (e) {
    formError.value = e.message;
  } finally {
    busy.value = false;
  }
}
async function remove(a) {
  if (!(await askConfirm(`确认删除公告「${a.title}」？`, "删除公告", true)))
    return;
  busy.value = true;
  try {
    await del(`/admin/announcements/${a.id}`);
    toast("公告已删除");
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
      <div class="eyebrow">PLATFORM OPERATIONS</div>
      <h1>{{ current.title }}</h1>
      <p>{{ current.subtitle }}</p>
    </div>
    <button v-if="section !== 'audit'" class="btn" @click="open">
      <Icon name="plus" :size="17" />{{ current.label }}</button
    ><button
      v-else
      class="btn btn-ghost btn-small"
      :disabled="loading"
      @click="load"
    >
      刷新日志
    </button>
  </div>
  <div class="toolbar">
    <span class="muted">共 {{ list.length }} 条记录</span
    ><input
      v-model="q"
      :placeholder="
        section === 'audit' ? '搜索操作人、动作或详细内容' : '搜索内容'
      "
      aria-label="搜索内容"
      @input="page = 0"
    />
  </div>
  <LoadState
    :loading="loading"
    :error="error"
    :empty="!filtered.length"
    :message="section === 'audit' ? '暂无匹配的操作日志' : '暂无相关内容'"
    @retry="load"
    ><div v-if="section === 'categories'" class="admin-category-grid">
      <article v-for="c in filtered" :key="c.id" class="panel admin-category">
        <span><Icon :name="c.icon" :size="28" /></span>
        <h3>{{ c.name }}</h3>
        <small>分类编号 #{{ c.id }}</small
        ><RouterLink :to="{ path: '/products', query: { categoryId: c.id } }"
          >查看分类商品 <Icon name="arrow" :size="14"
        /></RouterLink>
      </article>
    </div>
    <div v-else-if="section === 'announcements'" class="admin-announcements">
      <article v-for="a in filtered" :key="a.id" class="panel">
        <header>
          <div>
            <small>{{ dateTime(a.createdAt) }}</small>
            <h3>{{ a.title }}</h3>
          </div>
          <button
            class="icon-button danger-text"
            :disabled="busy"
            aria-label="删除公告"
            @click="remove(a)"
          >
            <Icon name="trash" :size="18" />
          </button>
        </header>
        <p>{{ a.content }}</p>
      </article>
    </div>
    <div v-else-if="section === 'coupons'" class="panel admin-content-table">
      <div class="table-wrap">
        <table class="data-table">
          <thead>
            <tr>
              <th>优惠券名称</th>
              <th>优惠码</th>
              <th>优惠金额</th>
              <th>使用门槛</th>
              <th>有效期至</th>
              <th>状态</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="c in filtered" :key="c.id">
              <td>
                <b>{{ c.name }}</b>
              </td>
              <td>
                <span class="coupon-code">{{ c.code }}</span>
              </td>
              <td class="orange">− ¥{{ money(c.discount) }}</td>
              <td>满 ¥{{ money(c.minAmount) }}</td>
              <td>{{ dateTime(c.expiresAt) }}</td>
              <td>
                <span
                  class="pill"
                  :class="
                    new Date(c.expiresAt) > new Date() ? 'ON_SALE' : 'OFFLINE'
                  "
                  >{{
                    new Date(c.expiresAt) > new Date() ? "发放中" : "已过期"
                  }}</span
                >
              </td>
            </tr>
          </tbody>
        </table>
      </div>
    </div>
    <div v-else-if="section === 'audit'" class="panel admin-content-table">
      <div class="table-wrap">
        <table class="data-table audit-table">
          <thead>
            <tr>
              <th>时间</th>
              <th>操作人</th>
              <th>动作类型</th>
              <th>操作详情</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="log in visibleLogs" :key="log.id">
              <td>{{ dateTime(log.createdAt) }}</td>
              <td>{{ log.username }}</td>
              <td>
                <span class="log-action">{{ log.action }}</span>
              </td>
              <td class="log-detail">{{ log.detail }}</td>
            </tr>
          </tbody>
        </table>
      </div>
      <div v-if="totalPages > 1" class="pagination log-pagination">
        <button :disabled="page === 0" @click="page--">上一页</button
        ><span>第 {{ page + 1 }} / {{ totalPages }} 页</span
        ><button :disabled="page + 1 >= totalPages" @click="page++">
          下一页
        </button>
      </div>
    </div></LoadState
  ><Modal v-if="show" :title="current.label" :busy="busy" @close="show = false"
    ><form id="content-form" @submit.prevent="submit">
      <div v-if="formError" class="inline-error">{{ formError }}</div>
      <template v-if="section === 'categories'"
        ><label class="field"
          ><span>分类名称</span
          ><input
            v-model="form.name"
            required
            minlength="2"
            maxlength="40"
            placeholder="例如：品质家居" /></label
        ><label class="field"
          ><span>分类图标</span
          ><select v-model="form.icon">
            <option value="grid">分类方格</option>
            <option value="home">家居生活</option>
            <option value="box">精选数码</option>
            <option value="sparkle">品质灵感</option>
            <option value="heart">热爱收藏</option>
            <option value="user">时尚穿搭</option>
            <option value="book">图书文创</option>
          </select></label
        ></template
      ><template v-if="section === 'announcements'"
        ><label class="field"
          ><span>公告标题</span
          ><input
            v-model="form.title"
            required
            minlength="2"
            maxlength="120"
            placeholder="请输入清晰简洁的公告标题" /></label
        ><label class="field"
          ><span>公告正文</span
          ><textarea
            v-model="form.content"
            required
            minlength="5"
            maxlength="3000"
            rows="7"
            placeholder="公告将展示给所有商城访客"
          ></textarea></label></template
      ><template v-if="section === 'coupons'"
        ><label class="field"
          ><span>优惠券名称</span
          ><input
            v-model="form.name"
            required
            minlength="2"
            maxlength="80"
            placeholder="例如：美好生活满减券" /></label
        ><label class="field"
          ><span>优惠码</span
          ><input
            v-model="form.code"
            required
            pattern="[A-Za-z0-9_-]{3,32}"
            maxlength="32"
            placeholder="3–32 位字母、数字、下划线或连字符"
        /></label>
        <div class="form-grid">
          <label class="field"
            ><span>优惠金额（元）</span
            ><input
              v-model.number="form.discount"
              required
              type="number"
              min="0.01"
              max="999999"
              step="0.01" /></label
          ><label class="field"
            ><span>最低使用金额（元）</span
            ><input
              v-model.number="form.minAmount"
              required
              type="number"
              :min="form.discount || 0.01"
              max="9999999"
              step="0.01"
          /></label>
        </div>
        <label class="field" style="margin-top: 17px"
          ><span>有效期截止时间</span
          ><input v-model="form.expiresAt" required type="datetime-local"
        /></label>
        <div class="inline-note">
          发布后买家可在领券中心领取。每笔订单限用一张优惠券，服务端会在下单时校验门槛、有效期和领取状态。
        </div></template
      >
    </form>
    <template #footer
      ><button class="btn btn-ghost" :disabled="busy" @click="show = false">
        取消</button
      ><button class="btn" form="content-form" :disabled="busy">
        {{ busy ? "正在发布…" : "确认发布" }}
      </button></template
    ></Modal
  >
</template>
<style scoped>
.admin-category-grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 20px;
}
.admin-category {
  display: flex;
  flex-direction: column;
  align-items: center;
  text-align: center;
  padding: 29px !important;
}
.admin-category > span {
  height: 65px;
  width: 65px;
  border-radius: 15px;
  background: #edf3e5;
  color: #8fa675;
  display: flex;
  align-items: center;
  justify-content: center;
  margin-bottom: 17px;
}
.admin-category h3 {
  font-size: 17px;
}
.admin-category > small {
  font-size: 11px;
  color: #a4b293;
  margin-top: 7px;
}
.admin-category > a {
  font-size: 11px;
  color: #819d69;
  margin-top: 20px;
  display: flex;
  gap: 8px;
  align-items: center;
}
.admin-announcements {
  display: flex;
  flex-direction: column;
  gap: 20px;
}
.admin-announcements header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.admin-announcements header small {
  font-size: 11px;
  color: #a4b293;
}
.admin-announcements h3 {
  font-size: 18px;
  margin-top: 5px;
}
.admin-announcements p {
  white-space: pre-line;
  font-size: 12px;
  color: #8ca078;
  line-height: 2;
  margin-top: 16px;
  max-width: 900px;
}
.admin-content-table {
  padding: 0 !important;
  overflow: hidden;
}
.coupon-code {
  padding: 4px 9px;
  border: 1px solid #e0e8d6;
  background: #f9fbf5;
  border-radius: 4px;
  font-size: 11px;
  color: #8b9e75;
  letter-spacing: 0.5px;
}
.log-action {
  color: #73905f;
  background: #f1f6e9;
  padding: 5px 8px;
  border-radius: 5px;
  font-size: 11px;
}
.audit-table .log-detail {
  white-space: normal;
  min-width: 250px;
  max-width: 600px;
  font-size: 11px;
  color: #8b9f77;
  line-height: 1.8;
  overflow-wrap: anywhere;
}
.log-pagination {
  margin: 20px;
}
.toolbar > .muted {
  font-size: 12px;
}
@media (max-width: 1000px) {
  .admin-category-grid {
    grid-template-columns: repeat(2, 1fr);
  }
}
@media (max-width: 620px) {
  .admin-category-grid {
    gap: 12px;
  }
  .admin-category {
    padding: 23px 12px !important;
  }
  .admin-category > span {
    width: 51px;
    height: 51px;
  }
  .admin-category h3 {
    font-size: 14px;
  }
  .admin-category > a {
    font-size: 11px;
  }
  .admin-announcements h3 {
    font-size: 16px;
  }
  .admin-announcements p {
    font-size: 11px;
  }
  .admin-announcements > .panel {
    padding: 20px !important;
  }
}
</style>
