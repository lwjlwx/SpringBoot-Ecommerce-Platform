<script setup>
import { ref, watch, onMounted, computed } from "vue";
import { useRoute, useRouter } from "vue-router";
import { api } from "../api";
import Icon from "../components/Icon.vue";
import ProductCard from "../components/ProductCard.vue";
import LoadState from "../components/LoadState.vue";
import { toast } from "../store";
const route = useRoute(),
  router = useRouter(),
  categories = ref([]),
  result = ref({ content: [], totalElements: 0, totalPages: 0, number: 0 }),
  loading = ref(true),
  error = ref(""),
  q = ref(route.query.q || ""),
  minPrice = ref(route.query.minPrice || ""),
  maxPrice = ref(route.query.maxPrice || ""),
  inStock = ref(route.query.inStock === "true"),
  shop = ref(null);
const shopId = computed(() => route.params.id || null);
let request = 0;
async function load() {
  const requestId = ++request;
  loading.value = true;
  error.value = "";
  q.value = route.query.q || "";
  minPrice.value = route.query.minPrice || "";
  maxPrice.value = route.query.maxPrice || "";
  inStock.value = route.query.inStock === "true";
  try {
    const query = new URLSearchParams({ ...route.query, size: 12 });
    if (shopId.value) query.set("merchantId", shopId.value);
    const [data, shopData] = await Promise.all([
      api(`/products?${query}`),
      shopId.value ? api(`/shops/${shopId.value}`) : Promise.resolve(null),
    ]);
    if (requestId === request) {
      result.value = data;
      shop.value = shopData;
    }
  } catch (e) {
    if (requestId === request) {
      error.value = e.message;
      result.value = { content: [], totalElements: 0, totalPages: 0, number: 0 };
    }
  } finally {
    if (requestId === request) loading.value = false;
  }
}
function filter(key, value) {
  const query = { ...route.query, page: 0 };
  if (value) query[key] = value;
  else delete query[key];
  router.push({ path: route.path, query });
}
function applyAdvanced() {
  const valid = (value) => !value || /^(?:0|[1-9]\d{0,7})(?:\.\d{1,2})?$/.test(value);
  const min = String(minPrice.value).trim(), max = String(maxPrice.value).trim();
  if (!valid(min) || !valid(max) || (min && max && Number(min) > Number(max))) {
    toast("请输入有效价格，最低价不能高于最高价。", "error");
    return;
  }
  const query = { ...route.query, page: 0 };
  for (const key of ["minPrice", "maxPrice", "inStock"]) delete query[key];
  if (min) query.minPrice = min;
  if (max) query.maxPrice = max;
  if (inStock.value) query.inStock = "true";
  router.push({ path: route.path, query });
}
function clearAdvanced() {
  minPrice.value = "";
  maxPrice.value = "";
  inStock.value = false;
  applyAdvanced();
}
watch(() => route.query, load, { immediate: true });
onMounted(async () => {
  try {
    categories.value = await api("/categories");
  } catch {}
});
</script>
<template>
  <div class="breadcrumb">
    <RouterLink to="/">首页</RouterLink><span>/</span><RouterLink v-if="shopId" to="/products">全部好物</RouterLink><span v-if="shopId">/</span><span>{{ shopId ? (shop?.name || "商家店铺") : "全部好物" }}</span>
  </div>
  <div class="catalog-intro">
    <div>
      <div class="eyebrow">FIND YOUR EVERYDAY FAVORITES</div>
      <h1>
        {{
          shopId ? (shop?.name || "商家店铺") : route.query.q ? `搜索「${route.query.q}」` : "每一件，都是心动之选。"
        }}
      </h1>
      <p>{{ shopId ? `这家店有 ${shop?.productCount ?? 0} 件在售好物，按你喜欢的方式慢慢挑。` : "把喜欢带回家，让美好发生在每一天。" }}</p>
    </div>
    <span>good<br /><i>finds.</i></span>
  </div>
  <div class="catalog-filters">
    <div class="tabs">
      <button
        :class="{ active: !route.query.categoryId }"
        @click="filter('categoryId', '')"
      >
        全部好物</button
      ><button
        v-for="c in categories"
        :key="c.id"
        :class="{ active: String(route.query.categoryId) === String(c.id) }"
        @click="filter('categoryId', c.id)"
      >
        {{ c.name }}
      </button>
    </div>
    <div class="catalog-sort">
      <span
        >共 <b>{{ result.totalElements }}</b> 件好物</span
      ><select
        :value="route.query.sort || 'latest'"
        aria-label="商品排序"
        @change="filter('sort', $event.target.value)"
      >
        <option value="latest">最新上架</option>
        <option value="sales">人气优先</option>
        <option value="priceAsc">价格从低到高</option>
        <option value="priceDesc">价格从高到低</option>
      </select>
    </div>
  </div>
  <form class="catalog-search" @submit.prevent="filter('q', q.trim())">
    <Icon name="search" :size="17" /><input
      v-model="q"
      aria-label="筛选关键词"
      placeholder="搜索商品名称、描述…"
    /><button class="text-button">搜索</button
    ><button
      v-if="route.query.q"
      type="button"
      class="text-button muted"
      @click="filter('q', '')"
    >
      清除
    </button>
  </form>
  <form class="advanced-filter" @submit.prevent="applyAdvanced">
    <label>最低价 ¥ <input v-model="minPrice" aria-label="最低价格" inputmode="decimal" placeholder="不限" /></label>
    <span>—</span>
    <label>最高价 ¥ <input v-model="maxPrice" aria-label="最高价格" inputmode="decimal" placeholder="不限" /></label>
    <label class="stock-filter"><input v-model="inStock" type="checkbox" aria-label="只看有货" />只看有货</label>
    <button class="btn btn-small" type="submit">应用筛选</button>
    <button v-if="route.query.minPrice || route.query.maxPrice || route.query.inStock" class="text-button" type="button" @click="clearAdvanced">清除筛选</button>
  </form>
  <LoadState
    :loading="loading"
    :error="error"
    :empty="!result.content.length"
    message="没有找到相关好物"
    @retry="load"
    ><div class="product-grid">
      <ProductCard v-for="p in result.content" :key="p.id" :product="p" />
    </div>
    <div v-if="result.totalPages > 1" class="pagination">
      <button
        :disabled="result.number === 0"
        @click="
          router.push({ query: { ...route.query, page: result.number - 1 } })
        "
      >
        上一页</button
      ><span>第 {{ result.number + 1 }} / {{ result.totalPages }} 页</span
      ><button
        :disabled="result.number + 1 >= result.totalPages"
        @click="
          router.push({ query: { ...route.query, page: result.number + 1 } })
        "
      >
        下一页
      </button>
    </div></LoadState
  >
</template>
<style scoped>
.advanced-filter { display:flex; align-items:center; gap:12px; flex-wrap:wrap; margin:-7px 0 23px; color:#6e8067; font-size:12px; }
.advanced-filter>label:not(.stock-filter) { display:flex; align-items:center; gap:7px; background:#fff; border:1px solid var(--line); border-radius:8px; padding:5px 10px; }
.advanced-filter input:not([type="checkbox"]) { width:82px; border:0; outline:0; padding:5px 0; font-size:12px; }
.stock-filter { display:flex; align-items:center; gap:7px; cursor:pointer; white-space:nowrap; }
.stock-filter input { width:15px; height:15px; accent-color:#58724e; }
.advanced-filter .btn { padding:8px 15px; }
.advanced-filter .text-button { font-size:11px; }
.catalog-intro {
  background: #e9eedf;
  padding: 31px 36px;
  border-radius: 13px;
  display: flex;
  justify-content: space-between;
  overflow: hidden;
  position: relative;
}
.catalog-intro h1 {
  font-size: 29px;
}
.catalog-intro p {
  font-size: 12px;
  color: #8a997d;
  margin-top: 12px;
}
.catalog-intro > span {
  font-family: Georgia, serif;
  font-size: 55px;
  line-height: 0.85;
  color: #c2cfb0;
  margin-right: 30px;
  transform: rotate(-8deg);
}
.catalog-intro > span i {
  font-size: 60px;
}
.catalog-filters {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin: 28px 0 17px;
  gap: 18px;
  flex-wrap: wrap;
}
.catalog-sort {
  display: flex;
  align-items: center;
  gap: 19px;
  font-size: 11px;
  color: var(--muted);
  margin-left: auto;
}
.catalog-sort select {
  width: 145px;
  font-size: 11px;
  padding: 9px 11px;
  background: #fff;
}
.catalog-sort b {
  color: #4d6642;
  font-weight: 600;
}
.catalog-search {
  display: flex;
  align-items: center;
  gap: 9px;
  background: #fff;
  border: 1px solid var(--line);
  border-radius: 8px;
  margin-bottom: 23px;
  padding: 0 12px;
  max-width: 430px;
  color: #8e9a84;
}
.catalog-search input {
  border: 0;
  box-shadow: none;
  font-size: 12px;
  padding: 9px 1px;
}
.catalog-search button {
  white-space: nowrap;
  font-size: 11px;
}
@media (max-width: 620px) {
  .catalog-intro {
    padding: 25px 23px;
  }
  .catalog-intro h1 {
    font-size: 22px;
  }
  .catalog-intro .eyebrow {
    font-size: 11px;
  }
  .catalog-intro > span {
    display: none;
  }
  .catalog-filters {
    margin-top: 20px;
    gap: 15px;
  }
  .catalog-sort {
    width: 100%;
    justify-content: space-between;
  }
  .catalog-search {
    max-width: none;
  }
  .catalog-intro p {
    font-size: 11px;
  }
}
</style>
