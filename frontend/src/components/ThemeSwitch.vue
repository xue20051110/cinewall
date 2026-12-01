<script setup>
/**
 * From Uiverse.io by cuzpq - https://uiverse.io/cuzpq/gentle-goat-72
 * MIT License, Copyright (c) cuzpq
 */
defineProps({
  modelValue: { type: String, default: 'dark' }
})

const emit = defineEmits(['update:modelValue'])

function onChange(event) {
  emit('update:modelValue', event.target.checked ? 'dark' : 'light')
}
</script>

<template>
  <!-- From Uiverse.io by cuzpq - https://uiverse.io/cuzpq/gentle-goat-72 -->
  <input
    type="checkbox"
    class="theme-switch"
    :checked="modelValue === 'dark'"
    @change="onChange"
  />
</template>

<style scoped>
/*
 * From Uiverse.io by cuzpq - https://uiverse.io/cuzpq/gentle-goat-72
 * MIT License, Copyright (c) cuzpq
 *
 * 只改了尺寸变量和类名（.theme-checkbox → .theme-switch），
 * 类名加 scoped 后不会和项目里其它样式冲突。
 */
.theme-switch {
  --toggle-size: 12px;
  -webkit-appearance: none;
  -moz-appearance: none;
  appearance: none;
  width: 6.25em;
  height: 3.125em;
  background: linear-gradient(to right, #efefef 50%, #2a2a2a 50%) no-repeat;
  background-size: 205%;
  background-position: 0;
  transition: 0.4s;
  border-radius: 99em;
  position: relative;
  cursor: pointer;
  font-size: var(--toggle-size);
  border: none;
  outline: none;
}

.theme-switch::before {
  content: "";
  width: 2.25em;
  height: 2.25em;
  position: absolute;
  top: 0.438em;
  left: 0.438em;
  background: linear-gradient(to right, #efefef 50%, #2a2a2a 50%) no-repeat;
  background-size: 205%;
  background-position: 100%;
  border-radius: 50%;
  transition: 0.4s;
}

.theme-switch:checked::before {
  left: calc(100% - 2.25em - 0.438em);
  background-position: 0;
}

.theme-switch:checked {
  background-position: 100%;
}

/* 浅色主题下 #efefef 的滑轨几乎看不见，补一条极细的描边（不影响原样式） */
html[data-theme="light"] .theme-switch {
  box-shadow: inset 0 0 0 1px rgba(0, 0, 0, 0.14);
}
</style>