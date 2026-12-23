<script setup>
import { ref, onMounted, computed } from "vue";
import { useRoute, useRouter } from "vue-router";
import { api, post, del, money, dateTime } from "../api";
import { state, toast, refreshCart } from "../store";
import Icon from "../components/Icon.vue";
import LoadState from "../components/LoadState.vue";
import Modal from "../components/Modal.vue";
import ProductCard from "../components/ProductCard.vue";
import RecentProducts from "../components/RecentProducts.vue";
import { rememberProduct } from "../recent";
const route = useRoute(),
  router = useRouter(),
  product = ref(null),
  reviews = ref([]),
  loading = ref(true),
  error = ref(""),
  quantity = ref(1),
  favorite = ref(false),
  busy = ref(false);
const preview = ref(false),
  related = ref([]);
const rating = computed(() =>
  reviews.value.length
    ? (
        reviews.value.reduce((n, r) => n + r.rating, 0) / reviews.value.length
      ).toFixed(1)
    : "暂无",
);
async function load() {
  loading.value = true;
  error.value = "";
  try {
    const r = await Promise.all([
      api(`/products/${route.params.id}`),
      api(`/products/${route.params.id}/reviews`),
    ]);
    product.value = r[0];
    reviews.value = r[1];
    rememberProduct(product.value.id, state.user?.id);
    api(`/products?categoryId=${product.value.categoryId}&sort=sales&size=6`)
      .then((data) => {
        related.value = data.content
          .filter((item) => item.id !== product.value.id)
          .slice(0, 4);
      })
      .catch(() => {
        related.value = [];
      });
    if (state.user?.role === "BUYER") {
      const f = await api("/favorites");
      favorite.value = f.some((p) => p.id === product.value.id);
    }
  } catch (e) {
    error.value = e.message;
  } finally {
    loading.value = false;
  }
}
function requireBuyer() {
  if (!state.user) {
    router.push({ path: "/login", query: { redirect: route.fullPath } });
    return false;
  }
  if (state.user.role !== "BUYER") {
    toast("请使用买家账号购物。", "error");
    return false;
  }
  return true;
}
async function add(go = false) {
  if (!requireBuyer()) return;
  if (
    !Number.isInteger(quantity.value) ||
    quantity.value < 1 ||
    quantity.value > Math.min(product.value.stock, 99)
  )
    return toast("请选择有效的购买数量。", "error");
  busy.value = true;
  try {
    await post("/cart", {
      productId: product.value.id,
      quantity: quantity.value,
    });
    await refreshCart();
    toast("已加入购物袋");
    if (go)
      router.push({ path: "/cart", query: { product: product.value.id } });
  } catch (e) {
    toast(e.message, "error");
  } finally {
    busy.value = false;
  }
}
async function toggleFavorite() {
  if (!requireBuyer()) return;
  busy.value = true;
  try {
    if (favorite.value) await del(`/favorites/${product.value.id}`);
    else await post(`/favorites/${product.value.id}`);
    favorite.value = !favorite.value;
    toast(favorite.value ? "已收藏这份心动" : "已取消收藏");
  } catch (e) {
    toast(e.message, "error");
  } finally {
    busy.value = false;
  }
}
onMounted(load);
</script>
<template>
  <div class="breadcrumb">
    <RouterLink to="/">首页</RouterLink><span>/</span
    ><RouterLink to="/products">全部好物</RouterLink><span>/</span
    ><span>商品详情</span>
  </div>
  <LoadState :loading="loading" :error="error" @retry="load"
    ><template v-if="product"
      ><section class="detail-main">
        <button
          class="detail-image"
          aria-label="放大查看商品照片"
          @click="preview = true"
        >
          <img :src="product.image" :alt="product.name" />
          <span class="photo-zoom"
            ><Icon name="search" :size="16" />点击放大查看</span
          >
        </button>
        <div class="detail-info">
          <div class="eyebrow">
            {{ product.categoryName }} / {{ product.merchantName }}
          </div>
          <h1>{{ product.name }}</h1>
          <p class="detail-subtitle">{{ product.subtitle }}</p>
          <div class="detail-rating">
            <span>★</span>{{ rating }}<i></i>{{ reviews.length }} 条真实评价<i
            ></i>已售 {{ product.sales }}
          </div>
          <div class="detail-price">
            <strong><small>¥</small>{{ money(product.price) }}</strong
            ><del v-if="product.originalPrice > product.price"
              >¥{{ money(product.originalPrice) }}</del
            ><span v-if="product.originalPrice > product.price">精选好价</span>
          </div>
          <div class="detail-perks">
            <span><Icon name="shield" :size="16" /> 品质严选</span
            ><span><Icon name="return" :size="16" /> 售后可追踪</span
            ><span><Icon name="truck" :size="16" /> 安心配送</span>
          </div>
          <div class="purchase-quantity">
            <label>购买数量</label>
            <div class="quantity">
              <button
                :disabled="quantity <= 1"
                aria-label="减少数量"
                @click="quantity--"
              >
                −</button
              ><input
                v-model.number="quantity"
                type="number"
                min="1"
                :max="Math.min(product.stock, 99)"
                aria-label="购买数量"
              /><button
                :disabled="quantity >= Math.min(product.stock, 99)"
                aria-label="增加数量"
                @click="quantity++"
              >
                +
              </button>
            </div>
            <small>库存 {{ product.stock }} 件</small>
          </div>
          <div class="purchase-actions">
            <button
              class="btn"
              :disabled="
                busy || product.stock < 1 || product.status !== 'ON_SALE'
              "
              @click="add(true)"
            >
              {{ product.stock < 1 ? "暂时售罄" : "立即购买" }}</button
            ><button
              class="btn btn-ghost"
              :disabled="
                busy || product.stock < 1 || product.status !== 'ON_SALE'
              "
              @click="add(false)"
            >
              <Icon name="cart" :size="18" />加入购物袋</button
            ><button
              class="detail-favorite icon-button"
              :class="{ selected: favorite }"
              :disabled="busy"
              :aria-label="favorite ? '取消收藏' : '收藏商品'"
              @click="toggleFavorite"
            >
              <Icon name="heart" :size="21" />
            </button>
          </div>
          <div class="store-card">
            <span class="store-icon"><Icon name="home" :size="23" /></span>
            <div>
              <RouterLink :to="`/shops/${product.merchantId}`" class="store-link">{{ product.merchantName }} <Icon name="arrow" :size="14" /></RouterLink
              ><small>云集入驻商家 · 用心经营每一份喜欢</small>
            </div>
            <span class="pill">认证商家</span>
          </div>
        </div>
      </section>
      <section class="detail-bottom">
        <div class="panel">
          <div class="eyebrow">DETAILS & INSPIRATION</div>
          <h2>关于这件好物</h2>
          <p class="product-description">{{ product.description }}</p>
          <p class="photo-note">
            商品摄影为展示示意，请以商品名称、规格与说明为准。
          </p>
          <div class="spec-list">
            <div>
              <span>所属分类</span><b>{{ product.categoryName }}</b>
            </div>
            <div>
              <span>销售商家</span><b>{{ product.merchantName }}</b>
            </div>
            <div>
              <span>商品编号</span
              ><b>YJ-{{ String(product.id).padStart(6, "0") }}</b>
            </div>
            <div>
              <span>上架时间</span
              ><b>{{ dateTime(product.createdAt).split(" ")[0] }}</b>
            </div>
          </div>
        </div>
        <div class="panel">
          <div class="panel-title">
            <div>
              <div class="eyebrow">CUSTOMER STORIES</div>
              <h2>
                买家评价 <small class="muted">({{ reviews.length }})</small>
              </h2>
            </div>
            <span class="review-average">{{ rating }} <small>★</small></span>
          </div>
          <div v-if="!reviews.length" class="review-empty">
            还没有评价，期待你的第一份使用感受。
          </div>
          <article v-for="r in reviews" :key="r.id" class="review-item">
            <div class="row">
              <span class="avatar">{{ r.username?.slice(0, 1) }}</span>
              <div>
                <b>{{ r.username }}</b
                ><small>{{ dateTime(r.createdAt) }}</small>
              </div>
              <span class="stars"
                >{{ "★".repeat(r.rating) }}{{ "☆".repeat(5 - r.rating) }}</span
              >
            </div>
            <p>{{ r.content }}</p>
          </article>
        </div>
      </section>
      <section v-if="related.length" class="related-section">
        <div class="section-heading">
          <div>
            <div class="eyebrow">MORE TO DISCOVER</div>
            <h2>同类好物，一起看看</h2>
          </div>
          <RouterLink
            :to="{
              path: '/products',
              query: { categoryId: product.categoryId },
            }"
            >查看这一分类 <Icon name="arrow" :size="15"
          /></RouterLink>
        </div>
        <div class="product-grid">
          <ProductCard v-for="item in related" :key="item.id" :product="item" />
        </div>
      </section>
      <RecentProducts :exclude="product.id" />
      <Modal
        v-if="preview"
        :title="product.name + ' · 商品照片'"
        wide
        @close="preview = false"
        ><img
          class="photo-preview"
          :src="product.image"
          :alt="product.name + '放大照片'"
        />
        <p class="photo-note">
          摄影示意图 · 按 Esc 或点击关闭返回商品详情
        </p></Modal
      >
    </template></LoadState
  >
</template>
<style scoped>
.detail-main {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 55px;
  background: white;
  padding: 26px;
  border: 1px solid var(--line);
  border-radius: 15px;
}
.detail-image {
  background: #eeefe7;
  border-radius: 12px;
  overflow: hidden;
  position: relative;
  min-height: 440px;
  display: flex;
  align-items: center;
  justify-content: center;
  border: none;
  padding: 0;
  cursor: zoom-in;
  max-height: 540px;
  aspect-ratio: 1;
}
.detail-image img {
  width: 100%;
  height: 100%;
  object-fit: contain;
}
.detail-image > span {
  position: absolute;
  bottom: 25px;
  left: 0;
  right: 0;
  text-align: center;
  font-size: 11px;
  letter-spacing: 2px;
  color: #425b42;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  background: #ffffffdd;
  border-radius: 20px;
  width: max-content;
  margin: auto;
  padding: 10px 14px;
}
.photo-preview {
  display: block;
  width: 100%;
  max-height: 65vh;
  object-fit: contain;
  background: #f5f6f2;
  border-radius: 8px;
}
.photo-note {
  font-size: 11px;
  line-height: 1.8;
  color: #89917f;
  margin-top: 14px;
}
.related-section {
  margin-top: 40px;
}
.detail-info {
  padding: 17px 13px 17px 0;
}
.detail-info h1 {
  font-size: 30px;
  letter-spacing: -0.6px;
}
.detail-info .eyebrow {
  font-size: 11px;
  letter-spacing: 1.5px;
}
.detail-subtitle {
  color: #94a18c;
  margin-top: 12px;
  font-size: 13px;
}
.detail-rating {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 11px;
  color: #9ba58f;
  margin: 17px 0 22px;
}
.detail-rating > span {
  color: #d09b57;
}
.detail-rating i {
  width: 1px;
  height: 10px;
  background: #dce4d3;
  margin: 0 5px;
}
.detail-price {
  display: flex;
  align-items: center;
  gap: 13px;
  padding: 18px 0;
  border-top: 1px solid var(--line);
  border-bottom: 1px solid var(--line);
}
.detail-price strong {
  font-size: 36px;
  font-weight: 700;
  letter-spacing: -1px;
}
.detail-price strong small {
  font-size: 19px;
  margin-right: 4px;
}
.detail-price del {
  font-size: 13px;
  color: #a3ac96;
}
.detail-price > span {
  font-size: 11px;
  background: #f7eee0;
  color: #b88c51;
  padding: 4px 8px;
  border-radius: 4px;
}
.detail-perks {
  display: flex;
  gap: 19px;
  margin: 18px 0 25px;
  color: #8e9a82;
  font-size: 11px;
}
.detail-perks > span {
  display: flex;
  align-items: center;
  gap: 6px;
}
.purchase-quantity {
  display: flex;
  align-items: center;
  gap: 18px;
  font-size: 12px;
}
.purchase-quantity small {
  font-size: 11px;
  color: #a0a991;
}
.purchase-actions {
  display: flex;
  align-items: center;
  gap: 11px;
  margin-top: 24px;
}
.purchase-actions > .btn {
  flex: 1;
  padding: 13px 18px;
  font-size: 13px;
}
.detail-favorite {
  background: #f4f5ef;
  border-radius: 9px;
  width: 44px;
  height: 44px;
}
.detail-favorite.selected {
  color: #d57c5a;
  background: #fff1e8;
}
.detail-favorite.selected :deep(svg) {
  fill: #d57c5a22;
}
.store-card {
  display: flex;
  align-items: center;
  gap: 12px;
  background: #f7f8f3;
  padding: 13px;
  border-radius: 9px;
  margin-top: 24px;
}
.store-card b {
  font-size: 11px;
  font-weight: 600;
}
.store-card small {
  display: block;
  font-size: 11px;
  color: #a2aa94;
  margin-top: 2px;
}
.store-card > .pill {
  font-size: 11px;
  margin-left: auto;
}
.store-icon {
  color: #7b9169;
}
.detail-bottom {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 25px;
  margin-top: 27px;
}
.detail-bottom h2 {
  font-size: 20px;
}
.product-description {
  white-space: pre-line;
  color: #819073;
  font-size: 13px;
  line-height: 2.2;
  margin: 20px 0;
}
.spec-list {
  background: #f7f8f4;
  border-radius: 9px;
  padding: 7px 15px;
}
.spec-list > div {
  display: flex;
  justify-content: space-between;
  padding: 10px 0;
  border-bottom: 1px solid var(--line);
  font-size: 11px;
  color: #9aa68a;
}
.spec-list > div:last-child {
  border: 0;
}
.spec-list b {
  font-weight: 500;
  color: #687c58;
}
.review-average {
  font-size: 28px;
  color: #657d50;
  font-weight: 700;
}
.review-average small {
  color: #cb9a57;
  font-size: 17px;
}
.review-empty {
  padding: 40px 0;
  text-align: center;
  color: var(--muted);
  font-size: 12px;
}
.review-item {
  padding: 18px 0;
  border-top: 1px solid var(--line);
}
.review-item b {
  font-size: 11px;
}
.review-item small {
  display: block;
  font-size: 11px;
  color: #9daa8e;
  margin-top: 3px;
}
.review-item .stars {
  color: #cea267;
  font-size: 12px;
  margin-left: auto;
}
.review-item p {
  font-size: 12px;
  line-height: 1.9;
  color: #7d8d6f;
  margin: 13px 0 0 47px;
}
@media (max-width: 1000px) {
  .detail-main {
    gap: 28px;
    padding: 21px;
  }
  .detail-info h1 {
    font-size: 25px;
  }
  .detail-perks {
    gap: 10px;
    font-size: 11px;
  }
  .detail-info {
    padding-right: 0;
  }
  .detail-image {
    min-height: 380px;
  }
  .purchase-actions > .btn {
    padding: 12px 10px;
    font-size: 11px;
  }
  .detail-bottom {
    gap: 20px;
  }
}
@media (max-width: 740px) {
  .detail-main {
    grid-template-columns: 1fr;
    gap: 23px;
    padding: 17px;
  }
  .detail-image {
    min-height: 0;
    aspect-ratio: 1.2;
  }
  .detail-info {
    padding: 0 3px 4px;
  }
  .detail-bottom {
    grid-template-columns: 1fr;
  }
  .detail-info h1 {
    font-size: 25px;
  }
  .detail-price strong {
    font-size: 32px;
  }
  .detail-perks {
    font-size: 11px;
    justify-content: space-between;
  }
  .purchase-actions > .btn {
    font-size: 12px;
  }
  .detail-info .eyebrow {
    font-size: 11px;
  }
  .detail-bottom .panel {
    padding: 22px;
  }
}
</style>
