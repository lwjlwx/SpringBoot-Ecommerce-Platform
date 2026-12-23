<script setup>
import { ref } from "vue";
import { useRouter } from "vue-router";
import { money, post } from "../api";
import { state, toast, refreshCart } from "../store";
import Icon from "./Icon.vue";
import { productImage } from "../media";
const props = defineProps({ product: Object });
const router = useRouter();
const busy = ref(false);
async function add() {
  if (!state.user)
    return router.push({
      path: "/login",
      query: { redirect: `/products/${props.product.id}` },
    });
  if (state.user.role !== "BUYER")
    return toast("请使用买家账号加入购物车。", "error");
  busy.value = true;
  try {
    await post("/cart", { productId: props.product.id, quantity: 1 });
    await refreshCart();
    toast("已加入购物袋");
  } catch (e) {
    toast(e.message, "error");
  } finally {
    busy.value = false;
  }
}
</script>
<template>
  <article class="product-card">
    <RouterLink :to="`/products/${product.id}`" class="product-image"
      ><img
        :src="productImage(product.image)"
        :alt="product.name"
        loading="lazy"
        decoding="async"
      /><span v-if="product.sales > 200" class="product-tag">人气好物</span
      ><span
        v-else-if="product.originalPrice > product.price"
        class="product-tag"
        >精选特惠</span
      ></RouterLink
    >
    <div class="product-content">
      <div class="product-meta">
        <span>{{ product.categoryName }}</span
        ><span>已售 {{ product.sales }}</span>
      </div>
      <RouterLink :to="`/products/${product.id}`" class="product-name">{{
        product.name
      }}</RouterLink>
      <p class="product-subtitle">{{ product.subtitle }}</p>
      <div class="product-store">
        <RouterLink :to="`/shops/${product.merchantId}`" :aria-label="`查看${product.merchantName}店铺`">{{ product.merchantName }}</RouterLink
        ><small v-if="product.stock < 1">暂时售罄</small
        ><small v-else-if="product.stock <= 10"
          >仅剩 {{ product.stock }} 件</small
        >
      </div>
      <div class="product-bottom">
        <div>
          <b><small>¥</small>{{ money(product.price) }}</b
          ><del v-if="product.originalPrice > product.price"
            >¥{{ money(product.originalPrice) }}</del
          >
        </div>
        <button
          class="add-cart"
          :disabled="busy || product.stock < 1"
          :aria-label="`将${product.name}加入购物袋`"
          @click="add"
        >
          <Icon :name="busy ? 'clock' : 'plus'" />
        </button>
      </div>
    </div>
  </article>
</template>
<style scoped>
.product-image {
  background: #f6f6f3;
  aspect-ratio: 1.14;
}
.product-image img {
  object-fit: contain;
}
.product-store {
  display: flex;
  gap: 6px;
  justify-content: space-between;
  align-items: center;
  color: #87917d;
  font-size: 10px;
  margin: 8px 0 13px;
}
.product-store > span {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.product-store small {
  color: #ac784f;
  white-space: nowrap;
  font-size: 10px;
}
</style>

<style scoped>
.product-image {
  background: #f3f4ef;
}
.product-image img {
  object-fit: contain;
  background: #f3f4ef;
}
.product-card:hover .product-image img {
  transform: scale(1.025);
}
</style>
