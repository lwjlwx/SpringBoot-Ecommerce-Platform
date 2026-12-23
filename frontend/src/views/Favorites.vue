<script setup>
import { ref, onMounted } from "vue";
import { api, del } from "../api";
import { toast } from "../store";
import ProductCard from "../components/ProductCard.vue";
import LoadState from "../components/LoadState.vue";
const list = ref([]),
  loading = ref(true),
  error = ref(""),
  busy = ref(false);
async function load() {
  loading.value = true;
  error.value = "";
  try {
    list.value = await api("/favorites");
  } catch (e) {
    error.value = e.message;
  } finally {
    loading.value = false;
  }
}
async function remove(id) {
  busy.value = true;
  try {
    await del(`/favorites/${id}`);
    list.value = list.value.filter((p) => p.id !== id);
    toast("已移出收藏");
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
      <div class="eyebrow">SAVED FOR A GOOD DAY</div>
      <h1>我的心动收藏</h1>
      <p>喜欢的好物，留在这里慢慢挑。</p>
    </div>
    <RouterLink to="/products" class="btn btn-ghost">继续发现好物</RouterLink>
  </div>
  <LoadState
    :loading="loading"
    :error="error"
    :empty="!list.length"
    message="收藏夹里还没有好物"
    @retry="load"
    ><div class="product-grid">
      <div v-for="p in list" :key="p.id">
        <ProductCard :product="p" /><button
          class="remove-favorite"
          :disabled="busy"
          @click="remove(p.id)"
        >
          移出收藏
        </button>
      </div>
    </div></LoadState
  >
</template>
<style scoped>
.remove-favorite {
  display: block;
  text-align: center;
  width: 100%;
  padding: 10px;
  font-size: 11px;
  color: #97a38a;
}
.remove-favorite:hover {
  color: #b67050;
}
</style>
