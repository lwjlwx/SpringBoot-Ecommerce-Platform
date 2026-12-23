<script setup>
import { onMounted, onUnmounted, ref } from "vue";
import Icon from "./Icon.vue";
const props = defineProps({ title: String, wide: Boolean, busy: Boolean });
const emit = defineEmits(["close"]);
const dialog = ref(null);
const key = (e) => {
  if (e.key === "Escape" && !props.busy) emit("close");
  if (e.key === "Tab") {
    const focusable = dialog.value?.querySelectorAll(
      "button:not(:disabled), input:not(:disabled), select:not(:disabled), textarea:not(:disabled), a[href]",
    );
    if (!focusable?.length) return;
    const first = focusable[0],
      last = focusable[focusable.length - 1];
    if (e.shiftKey && document.activeElement === first) {
      e.preventDefault();
      last.focus();
    } else if (!e.shiftKey && document.activeElement === last) {
      e.preventDefault();
      first.focus();
    }
  }
};
let prior;
onMounted(() => {
  prior = document.activeElement;
  document.addEventListener("keydown", key);
  document.body.style.overflow = "hidden";
  setTimeout(() => dialog.value?.querySelector("input,button")?.focus(), 50);
});
onUnmounted(() => {
  document.removeEventListener("keydown", key);
  document.body.style.overflow = "";
  prior?.focus();
});
</script>
<template>
  <Teleport to="body"
    ><div class="modal-overlay" @mousedown.self="!busy && emit('close')">
      <section
        ref="dialog"
        class="modal"
        :class="{ wide }"
        role="dialog"
        aria-modal="true"
        :aria-label="title"
      >
        <header>
          <h2>{{ title }}</h2>
          <button
            class="icon-button"
            aria-label="关闭"
            :disabled="busy"
            @click="emit('close')"
          >
            <Icon name="close" />
          </button>
        </header>
        <div class="modal-body"><slot /></div>
        <footer v-if="$slots.footer"><slot name="footer" /></footer>
      </section></div
  ></Teleport>
</template>
