<script setup>
import { ref, computed, onMounted } from "vue";
import { api, money, orderLabels } from "../api";
import { state } from "../store";
import Icon from "../components/Icon.vue";
import LoadState from "../components/LoadState.vue";
const props = defineProps({ role: String }),
  data = ref(null),
  loading = ref(true),
  error = ref("");
const isAdmin = computed(() => props.role === "ADMIN"),
  base = computed(() => (isAdmin.value ? "/admin" : "/merchant"));
const metrics = computed(() =>
  !data.value
    ? []
    : [
        {
          label: "累计销售收入",
          value: "¥" + money(data.value.revenue),
          icon: "chart",
          note: "已付款且未退款订单金额",
          accent: true,
        },
        {
          label: "全部订单",
          value: data.value.orderCount,
          icon: "file",
          note: "涵盖全部订单状态",
        },
        {
          label: isAdmin.value ? "注册用户" : "在架与库存商品",
          value: isAdmin.value ? data.value.userCount : data.value.productCount,
          icon: isAdmin.value ? "users" : "box",
          note: isAdmin.value ? "平台已注册的全部用户" : "当前商家已发布商品",
        },
        {
          label: "待发货订单",
          value: data.value.pendingShipment,
          icon: "truck",
          note: "已付款，等待安排发货",
        },
      ],
);
const sales = computed(() => data.value?.dailySales || []),
  maxSales = computed(() =>
    Math.max(1, ...sales.value.map((s) => Number(s.amount))),
  );
const points = computed(() =>
  sales.value
    .map(
      (s, i) =>
        `${55 + i * (670 / Math.max(1, sales.value.length - 1))},${230 - (Number(s.amount) / maxSales.value) * 170}`,
    )
    .join(" "),
);
const area = computed(() =>
  sales.value.length
    ? `55,230 ${points.value} ${55 + (sales.value.length - 1) * (670 / Math.max(1, sales.value.length - 1))},230`
    : "",
);
const totalStatus = computed(
  () => data.value?.statusCounts?.reduce((n, s) => n + Number(s.count), 0) || 1,
);
const colors = [
  "#6e9361",
  "#b5cba3",
  "#c9a66f",
  "#88a79c",
  "#d8b796",
  "#b6baa9",
  "#a6b8c4",
];
async function load() {
  loading.value = true;
  error.value = "";
  try {
    data.value = await api(base.value + "/dashboard");
  } catch (e) {
    error.value = e.message;
  } finally {
    loading.value = false;
  }
}
onMounted(load);
</script>
<template>
  <div class="page-heading">
    <div>
      <div class="eyebrow">
        {{ isAdmin ? "PLATFORM OVERVIEW" : "BUSINESS AT A GLANCE" }}
      </div>
      <h1>{{ isAdmin ? "平台经营概览" : "经营数据概览" }}</h1>
      <p>
        你好，{{ state.user?.nickname }}。{{
          isAdmin
            ? "掌握平台脉搏，让每一笔交易值得信赖。"
            : "新的一天，从好好经营开始。"
        }}
      </p>
    </div>
    <button class="btn btn-ghost btn-small" :disabled="loading" @click="load">
      <Icon name="clock" :size="15" />刷新数据
    </button>
  </div>
  <LoadState :loading="loading" :error="error" @retry="load"
    ><template v-if="data"
      ><section class="dashboard-welcome">
        <div>
          <span class="welcome-tag">{{
            isAdmin ? "YUNJI ADMINISTRATION" : "YUNJI MERCHANT CENTER"
          }}</span>
          <h2>
            {{
              isAdmin
                ? "连接好商家，与每一份好生活。"
                : "让你的好物，被更多人看见。"
            }}
          </h2>
          <p>
            {{
              isAdmin
                ? "关注交易履约与商品品质，持续优化平台体验。"
                : "用心的经营，从及时处理每一笔订单开始。"
            }}
          </p>
          <RouterLink :to="base + '/orders'"
            >查看待办订单 <Icon name="arrow" :size="16"
          /></RouterLink>
        </div>
        <div class="welcome-art">
          <Icon name="box" :size="100" /><span>✳</span>
        </div>
      </section>
      <div class="metric-grid">
        <article
          v-for="m in metrics"
          :key="m.label"
          class="metric-card"
          :class="{ accent: m.accent }"
        >
          <div>
            <span>{{ m.label }}</span
            ><i><Icon :name="m.icon" :size="20" /></i>
          </div>
          <strong>{{ m.value }}</strong
          ><small>{{ m.note }}</small>
        </article>
      </div>
      <div class="chart-grid">
        <section class="panel sales-panel">
          <div class="panel-title">
            <div>
              <h3>销售金额趋势</h3>
              <p>最近 {{ sales.length }} 天 · 单位：元</p>
            </div>
            <span class="chart-legend"><i></i>成交金额</span>
          </div>
          <div v-if="sales.length" class="sales-chart">
            <svg
              viewBox="0 0 760 285"
              role="img"
              :aria-label="`最近${sales.length}天销售金额折线图`"
            >
              <defs>
                <linearGradient id="chart-fill" x1="0" y1="0" x2="0" y2="1">
                  <stop offset="0" stop-color="#99b783" stop-opacity=".28" />
                  <stop offset="1" stop-color="#99b783" stop-opacity="0" />
                </linearGradient>
              </defs>
              <g v-for="n in 5" :key="n">
                <line
                  x1="55"
                  :y1="230 - (n - 1) * 42.5"
                  x2="725"
                  :y2="230 - (n - 1) * 42.5"
                  stroke="#e9eee2"
                  stroke-dasharray="4 5"
                />
                <text
                  x="43"
                  :y="234 - (n - 1) * 42.5"
                  text-anchor="end"
                  fill="#a2af92"
                  font-size="10"
                >
                  {{ Math.round((maxSales * (n - 1)) / 4) }}
                </text>
              </g>
              <polygon :points="area" fill="url(#chart-fill)" />
              <polyline
                :points="points"
                fill="none"
                stroke="#6a8e56"
                stroke-width="3"
                stroke-linecap="round"
                stroke-linejoin="round"
              />
              <g v-for="(s, i) in sales" :key="s.date">
                <circle
                  :cx="55 + i * (670 / Math.max(1, sales.length - 1))"
                  :cy="230 - (Number(s.amount) / maxSales) * 170"
                  r="4"
                  fill="#fff"
                  stroke="#6a8e56"
                  stroke-width="2"
                >
                  <title>{{ s.date }}：¥{{ money(s.amount) }}</title>
                </circle>
                <text
                  v-if="
                    sales.length < 10 ||
                    i % Math.ceil(sales.length / 8) === 0 ||
                    i === sales.length - 1
                  "
                  :x="55 + i * (670 / Math.max(1, sales.length - 1))"
                  y="260"
                  text-anchor="middle"
                  fill="#9caa8c"
                  font-size="10"
                >
                  {{ String(s.date).slice(5, 10) }}
                </text>
              </g>
            </svg>
          </div>
          <div v-else class="chart-empty">暂无销售记录</div>
          <details class="chart-data">
            <summary>查看每日销售明细</summary>
            <div v-for="s in sales" :key="s.date">
              <span>{{ s.date }}</span
              ><b>¥{{ money(s.amount) }}</b>
            </div>
          </details>
        </section>
        <section class="panel status-panel">
          <div class="panel-title">
            <div>
              <h3>订单状态分布</h3>
              <p>各环节订单处理进展</p>
            </div>
            <Icon name="grid" :size="18" />
          </div>
          <div class="status-total">
            <strong>{{ data.orderCount }}</strong
            ><span>订单总量</span>
          </div>
          <div class="stacked-bar">
            <span
              v-for="(s, i) in data.statusCounts"
              :key="s.status"
              :style="{
                width: (s.count / totalStatus) * 100 + '%',
                background: colors[i % colors.length],
              }"
              :title="`${orderLabels[s.status]}：${s.count}`"
            ></span>
          </div>
          <div class="status-legend">
            <div v-for="(s, i) in data.statusCounts" :key="s.status">
              <span
                ><i :style="{ background: colors[i % colors.length] }"></i
                >{{ orderLabels[s.status] || s.status }}</span
              ><b>{{ s.count }}</b>
            </div>
          </div>
        </section>
      </div>
      <div class="dashboard-bottom">
        <section class="panel">
          <div class="panel-title">
            <div>
              <h3>需要留意</h3>
              <p>及时处理，让运营更顺畅</p>
            </div>
            <Icon name="bell" :size="19" />
          </div>
          <RouterLink :to="base + '/orders'" class="todo-item"
            ><span class="todo-icon"><Icon name="truck" /></span>
            <div><b>待发货订单</b><small>客户正在期待好物送达</small></div>
            <strong>{{ data.pendingShipment }}</strong
            ><Icon name="arrow" :size="16" /></RouterLink
          ><RouterLink :to="base + '/products'" class="todo-item"
            ><span class="todo-icon orange-icon"><Icon name="box" /></span>
            <div>
              <b>低库存商品</b><small>关注库存变化，及时补充货源</small>
            </div>
            <strong>{{ data.lowStockCount }}</strong
            ><Icon name="arrow" :size="16"
          /></RouterLink>
          <div v-if="isAdmin" class="todo-item">
            <span class="todo-icon"><Icon name="home" /></span>
            <div><b>入驻商家</b><small>平台合作商家账号数量</small></div>
            <strong>{{ data.merchantCount }}</strong>
          </div>
        </section>
        <section class="panel shortcuts">
          <div class="panel-title">
            <div>
              <h3>常用操作</h3>
              <p>把时间留给更重要的事</p>
            </div>
          </div>
          <div class="shortcut-grid">
            <RouterLink :to="base + '/products'"
              ><Icon name="box" :size="25" /><b>{{
                isAdmin ? "商品审核" : "管理商品"
              }}</b
              ><small>{{
                isAdmin ? "把关上架品质" : "更新商品与库存"
              }}</small></RouterLink
            ><RouterLink :to="base + '/orders'"
              ><Icon name="file" :size="25" /><b>订单中心</b
              ><small>履约与售后处理</small></RouterLink
            ><RouterLink :to="isAdmin ? '/admin/users' : '/profile'"
              ><Icon name="users" :size="25" /><b>{{
                isAdmin ? "用户管理" : "账户设置"
              }}</b
              ><small>{{
                isAdmin ? "管理买家与商家" : "维护账户信息"
              }}</small></RouterLink
            ><RouterLink :to="isAdmin ? '/admin/coupons' : '/'"
              ><Icon :name="isAdmin ? 'ticket' : 'home'" :size="25" /><b>{{
                isAdmin ? "营销活动" : "前往商城"
              }}</b
              ><small>{{
                isAdmin ? "发布平台优惠券" : "看看店铺好物"
              }}</small></RouterLink
            >
          </div>
        </section>
      </div></template
    ></LoadState
  >
</template>
<style scoped>
.dashboard-welcome {
  background: #e2ead5;
  border: 1px solid #dce6cf;
  border-radius: 13px;
  padding: 27px 31px;
  display: flex;
  justify-content: space-between;
  align-items: center;
  position: relative;
  overflow: hidden;
  margin-bottom: 24px;
}
.welcome-tag {
  font-size: 11px;
  letter-spacing: 1.8px;
  color: #8ba175;
}
.dashboard-welcome h2 {
  font-size: 25px;
  margin-top: 9px;
  letter-spacing: -0.5px;
}
.dashboard-welcome p {
  color: #879e73;
  font-size: 12px;
  margin-top: 9px;
}
.dashboard-welcome a {
  display: inline-flex;
  gap: 13px;
  align-items: center;
  font-size: 11px;
  font-weight: 600;
  margin-top: 18px;
}
.welcome-art {
  color: #9caf89;
  padding-right: 45px;
  position: relative;
  transform: rotate(-8deg);
}
.welcome-art:before {
  content: "";
  position: absolute;
  width: 155px;
  height: 155px;
  border: 1px solid #c4d3b0;
  border-radius: 50%;
  top: -21px;
  left: -28px;
}
.welcome-art > span {
  position: absolute;
  color: #c39c68;
  right: 18px;
  top: -20px;
  font-size: 35px;
}
.metric-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 19px;
  margin-bottom: 24px;
}
.metric-card {
  background: white;
  border: 1px solid var(--line);
  border-radius: 12px;
  padding: 21px;
}
.metric-card > div {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 12px;
  color: #8fa17d;
  gap: 5px;
}
.metric-card i {
  display: flex;
  padding: 8px;
  background: #f2f6eb;
  border-radius: 9px;
  color: #819d68;
  font-style: normal;
}
.metric-card > strong {
  font-size: 27px;
  letter-spacing: -0.8px;
  display: block;
  margin-top: 17px;
  font-weight: 700;
}
.metric-card > small {
  display: block;
  font-size: 11px;
  color: #a6b197;
  margin-top: 9px;
}
.metric-card.accent {
  background: #254c39;
  border-color: #254c39;
  color: #f0f6e7;
}
.metric-card.accent > div {
  color: #adc49c;
}
.metric-card.accent i {
  background: #365c43;
  color: #b8cf9e;
}
.metric-card.accent > small {
  color: #89a879;
}
.chart-grid {
  display: grid;
  grid-template-columns: minmax(0, 1.75fr) minmax(250px, 1fr);
  gap: 23px;
}
.chart-grid .panel {
  padding: 24px;
}
.chart-grid .panel-title p {
  font-size: 11px;
}
.chart-legend {
  font-size: 11px;
  display: flex;
  align-items: center;
  gap: 6px;
  color: #8b9e78;
}
.chart-legend i {
  display: inline-block;
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: #729558;
}
.sales-chart svg {
  display: block;
  width: 100%;
  min-height: 225px;
}
.chart-empty {
  height: 230px;
  display: flex;
  align-items: center;
  justify-content: center;
  color: #9aa98b;
}
.chart-data {
  font-size: 11px;
  color: #8a9f76;
  margin-top: 7px;
}
.chart-data summary {
  cursor: pointer;
}
.chart-data > div {
  display: flex;
  justify-content: space-between;
  gap: 15px;
  border-bottom: 1px solid var(--line);
  padding: 8px 5px;
}
.chart-data b {
  font-weight: 500;
}
.status-total {
  display: flex;
  align-items: baseline;
  gap: 11px;
  margin-top: 5px;
}
.status-total strong {
  font-size: 33px;
  letter-spacing: -1px;
}
.status-total span {
  font-size: 11px;
  color: #a3b093;
}
.stacked-bar {
  height: 11px;
  display: flex;
  border-radius: 20px;
  overflow: hidden;
  margin-top: 12px;
  background: #f0f4ea;
  gap: 3px;
}
.status-legend {
  margin-top: 22px;
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 17px 20px;
}
.status-legend > div {
  display: flex;
  justify-content: space-between;
  align-items: center;
  font-size: 11px;
  gap: 6px;
}
.status-legend > div > span {
  display: flex;
  align-items: center;
  gap: 6px;
  color: #94a383;
}
.status-legend i {
  height: 7px;
  width: 7px;
  border-radius: 2px;
  display: inline-block;
}
.status-legend b {
  font-size: 11px;
  font-weight: 500;
}
.dashboard-bottom {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 23px;
  margin-top: 24px;
}
.dashboard-bottom .panel-title p {
  font-size: 11px;
}
.todo-item {
  display: flex;
  align-items: center;
  gap: 13px;
  padding: 14px 0;
  border-top: 1px solid var(--line);
}
.todo-icon {
  width: 41px;
  height: 41px;
  display: flex;
  align-items: center;
  justify-content: center;
  color: #7e9867;
  background: #eff4e6;
  border-radius: 9px;
}
.todo-icon.orange-icon {
  background: #f8f0e5;
  color: #c7a06c;
}
.todo-item > div {
  flex: 1;
}
.todo-item b {
  font-size: 12px;
  font-weight: 500;
}
.todo-item small {
  display: block;
  font-size: 11px;
  color: #a4b095;
  margin-top: 3px;
}
.todo-item > strong {
  font-size: 20px;
  font-weight: 600;
}
.todo-item > svg {
  color: #bcc8ad;
  margin-left: 5px;
}
.shortcut-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 13px;
}
.shortcut-grid > a {
  display: grid;
  grid-template-columns: 30px 1fr;
  column-gap: 12px;
  padding: 17px 13px;
  background: #f8faf4;
  border: 1px solid #edf1e5;
  border-radius: 9px;
  align-items: center;
}
.shortcut-grid > a > svg {
  grid-row: 1/3;
  color: #8ca275;
}
.shortcut-grid b {
  font-weight: 500;
  font-size: 11px;
}
.shortcut-grid small {
  font-size: 11px;
  color: #a5b096;
  margin-top: 4px;
}
.shortcut-grid > a:hover {
  background: #eef4e6;
}
@media (max-width: 1200px) {
  .metric-grid {
    gap: 12px;
  }
  .metric-card {
    padding: 18px;
  }
  .metric-card > strong {
    font-size: 23px;
  }
  .metric-card > div {
    font-size: 11px;
  }
  .metric-card > small {
    font-size: 11px;
  }
  .chart-grid {
    grid-template-columns: 1.5fr 1fr;
    gap: 17px;
  }
  .chart-grid .panel {
    padding: 20px;
  }
  .status-legend {
    grid-template-columns: 1fr;
    gap: 10px;
  }
  .status-total strong {
    font-size: 28px;
  }
  .shortcut-grid > a {
    padding: 14px 10px;
    column-gap: 7px;
  }
  .shortcut-grid small {
    font-size: 11px;
  }
  .dashboard-bottom {
    gap: 17px;
  }
}
@media (max-width: 900px) {
  .metric-grid {
    grid-template-columns: repeat(2, 1fr);
  }
  .metric-card > strong {
    font-size: 28px;
  }
  .chart-grid {
    grid-template-columns: 1fr;
  }
  .status-legend {
    grid-template-columns: repeat(4, 1fr);
    gap: 14px;
  }
  .dashboard-bottom {
    grid-template-columns: 1fr;
  }
  .dashboard-welcome h2 {
    font-size: 23px;
  }
  .welcome-art {
    padding-right: 12px;
  }
  .welcome-art > svg {
    width: 80px;
  }
  .welcome-art:before {
    width: 130px;
    height: 130px;
    top: -7px;
    left: -25px;
  }
  .welcome-art > span {
    right: -10px;
  }
}
@media (max-width: 620px) {
  .dashboard-welcome {
    padding: 22px;
  }
  .dashboard-welcome h2 {
    font-size: 19px;
    line-height: 1.6;
    max-width: 250px;
  }
  .dashboard-welcome p {
    font-size: 11px;
    max-width: 230px;
    line-height: 1.8;
  }
  .welcome-tag {
    font-size: 11px;
    letter-spacing: 1px;
  }
  .welcome-art {
    display: none;
  }
  .metric-grid {
    gap: 10px;
  }
  .metric-card {
    padding: 16px;
  }
  .metric-card > strong {
    font-size: 23px;
    margin-top: 13px;
  }
  .metric-card i {
    padding: 6px;
  }
  .metric-card i > svg {
    width: 16px;
  }
  .metric-card > div {
    font-size: 11px;
  }
  .metric-card > small {
    font-size: 11px;
    line-height: 1.6;
    min-height: 28px;
  }
  .chart-grid .panel {
    padding: 18px;
  }
  .status-legend {
    grid-template-columns: 1fr 1fr;
  }
  .chart-grid .panel-title h3 {
    font-size: 15px;
  }
  .sales-chart svg {
    min-height: 150px;
  }
  .chart-legend {
    font-size: 11px;
  }
  .dashboard-bottom .panel {
    padding: 18px;
  }
  .shortcut-grid {
    gap: 10px;
  }
  .shortcut-grid > a {
    padding: 14px 10px;
  }
  .shortcut-grid b {
    font-size: 11px;
  }
  .shortcut-grid small {
    font-size: 11px;
  }
}
</style>
