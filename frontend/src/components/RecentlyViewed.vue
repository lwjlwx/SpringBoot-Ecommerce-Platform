<script setup>
import { ref, watch, onMounted, onUnmounted, computed } from "vue";
import { state, toast } from "../store";
import { money } from "../api";
import { recentProducts, clearRecentProducts, productImage } from "../media";
const props = defineProps({ exclude: Number });
const items = ref([]);
const visible = computed(() => items.value.filter((item) => item.id !== props.exclude).slice(0, 6));
function refresh() { items.value = recentProducts(state.user?.id); }
function clear() {
  if (clearRecentProducts(state.user?.id)) refresh();
  else toast("浏览器暂时不允许清除本地记录。", "error");
}
watch(() => state.user?.id, refresh, { immediate: true });
onMounted(() => window.addEventListener("yunji-recent-changed", refresh));
onUnmounted(() => window.removeEventListener("yunji-recent-changed", refresh));
</script>
<template>
  <section v-if="visible.length" class="recent-section" aria-label="最近浏览">
    <div class="section-heading">
      <div><div class="eyebrow">RECENTLY VIEWED</div><h2>最近浏览</h2>
        <p>{{ state.user ? "当前账号在本机的浏览记录" : "本机游客浏览记录" }} · 最多保留 12 件</p></div>
      <button class="text-button" @click="clear">清空足迹</button>
    </div>
    <div class="recent-grid">
      <RouterLink v-for="item in visible" :key="item.id" :to="`/products/${item.id}`" class="recent-item">
        <img :src="productImage(item.image)" :alt="item.name" loading="lazy" />
        <div><small>{{ item.categoryName }}</small><b>{{ item.name }}</b><span>¥{{ money(item.price) }}</span></div>
      </RouterLink>
    </div>
  </section>
</template>
<style scoped>
.recent-section { margin-top: 32px; }
.recent-grid { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 12px; }
.recent-item { display: flex; gap: 13px; align-items: center; padding: 12px; background: white; border: 1px solid var(--line); border-radius: 10px; min-width: 0; }
.recent-item img { width: 76px; height: 78px; border-radius: 6px; object-fit: contain; background: #f6f6f3; }
.recent-item div { min-width: 0; }
.recent-item b { display: block; font-size: 12px; line-height: 1.7; overflow: hidden; white-space: nowrap; text-overflow: ellipsis; }
.recent-item small { color: var(--muted); font-size: 10px; }
.recent-item span { display: block; margin-top: 4px; font-size: 12px; }
@media(max-width: 800px) { .recent-grid { grid-template-columns: repeat(2, minmax(0, 1fr)); } }
@media(max-width: 500px) { .recent-grid { grid-template-columns: 1fr; } .recent-item img { width: 65px; height: 65px; } }
</style>
