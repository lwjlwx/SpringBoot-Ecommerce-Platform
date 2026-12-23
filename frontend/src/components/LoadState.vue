<script setup>
defineProps({
  loading: Boolean,
  error: String,
  empty: Boolean,
  message: { default: "这里还没有内容" },
});
defineEmits(["retry"]);
</script>
<template>
  <div v-if="loading" class="load-state">
    <span class="spinner"></span>
    <p>正在加载，请稍候…</p>
  </div>
  <div v-else-if="error" class="load-state error-state">
    <span class="state-symbol">!</span>
    <h3>暂时未能加载</h3>
    <p>{{ error }}</p>
    <button class="btn" @click="$emit('retry')">重新加载</button>
  </div>
  <div v-else-if="empty" class="load-state">
    <span class="state-symbol">∅</span>
    <h3>{{ message }}</h3>
    <p>好东西值得期待，去其他地方逛逛吧。</p>
    <slot />
  </div>
  <slot v-else />
</template>
