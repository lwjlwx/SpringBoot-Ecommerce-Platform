<script setup>
import { ref, onMounted } from "vue";
import { api, dateTime } from "../api";
import LoadState from "../components/LoadState.vue";
import Icon from "../components/Icon.vue";
const list = ref([]),
  loading = ref(true),
  error = ref("");
async function load() {
  loading.value = true;
  error.value = "";
  try {
    list.value = await api("/announcements");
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
      <div class="eyebrow">NEWS FROM YUNJI</div>
      <h1>商城公告</h1>
      <p>新鲜消息与贴心提醒，都在这里。</p>
    </div>
    <Icon name="bell" :size="31" />
  </div>
  <LoadState
    :loading="loading"
    :error="error"
    :empty="!list.length"
    message="暂时没有公告"
    @retry="load"
    ><div class="announcement-list">
      <article v-for="a in list" :key="a.id" class="panel">
        <div class="eyebrow">YUNJI NOTICE · {{ dateTime(a.createdAt) }}</div>
        <h2>{{ a.title }}</h2>
        <p>{{ a.content }}</p>
      </article>
    </div></LoadState
  >
</template>
<style scoped>
.announcement-list {
  max-width: 1000px;
  display: flex;
  flex-direction: column;
  gap: 20px;
}
.announcement-list > .panel {
  padding: 28px 33px;
}
.announcement-list h2 {
  font-size: 19px;
}
.announcement-list .eyebrow {
  font-size: 11px;
  letter-spacing: 1px;
}
.announcement-list p {
  white-space: pre-line;
  font-size: 13px;
  line-height: 2;
  color: #839373;
  margin-top: 18px;
}
@media (max-width: 620px) {
  .announcement-list > .panel {
    padding: 23px;
  }
  .announcement-list h2 {
    font-size: 17px;
  }
}
</style>
