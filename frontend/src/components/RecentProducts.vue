<script setup>
import { ref, watch, onUnmounted } from "vue";
import { api } from "../api";
import { state } from "../store";
import { recentIds, clearRecent } from "../recent";
import ProductCard from "./ProductCard.vue";
const props = defineProps({ exclude: Number });
const products = ref([]);
let sequence = 0;
watch(
  [() => state.user?.id, () => props.exclude],
  async ([userId]) => {
    const current = ++sequence;
    products.value = [];
    const ids = recentIds(userId)
      .filter((id) => id !== props.exclude)
      .slice(0, 4);
    const responses = await Promise.allSettled(
      ids.map((id) => api(`/products/${id}`)),
    );
    if (current !== sequence) return;
    products.value = responses
      .filter((r) => r.status === "fulfilled" && r.value.status === "ON_SALE")
      .map((r) => r.value);
  },
  { immediate: true },
);
function clear() {
  ++sequence;
  clearRecent(state.user?.id);
  products.value = [];
}
onUnmounted(() => {
  ++sequence;
});
</script>
<template>
  <section v-if="products.length" class="recent-section">
    <div class="section-heading">
      <div>
        <div class="eyebrow">PICK UP WHERE YOU LEFT OFF</div>
        <h2>最近看过的好物</h2>
        <p>仅保存在此浏览器，按当前账户区分。</p>
      </div>
      <button class="text-button" @click="clear">清空浏览足迹</button>
    </div>
    <div class="product-grid">
      <ProductCard
        v-for="product in products"
        :key="product.id"
        :product="product"
      />
    </div>
  </section>
</template>
<style scoped>
.recent-section {
  margin-top: 42px;
}
.recent-section .section-heading {
  align-items: flex-end;
}
.recent-section .text-button {
  flex-shrink: 0;
}
@media (max-width: 600px) {
  .recent-section .section-heading {
    align-items: flex-start;
    gap: 10px;
  }
  .recent-section h2 {
    font-size: 20px;
  }
  .recent-section p {
    font-size: 11px;
  }
}
</style>
