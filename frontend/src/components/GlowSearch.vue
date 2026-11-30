<script setup>
defineProps({
  placeholder: { type: String, default: '搜索片名…' }
})

const model = defineModel({ type: String, default: '' })
</script>

<template>
  <div class="search-box">
    <svg
      class="search-icon"
      width="18"
      height="18"
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      stroke-width="1.8"
      stroke-linecap="round"
    >
      <circle cx="11" cy="11" r="7" />
      <path d="M16.5 16.5L21 21" />
    </svg>
    <input v-model="model" type="text" :placeholder="placeholder" />
  </div>
</template>

<style scoped>
.search-box {
  display: flex;
  align-items: center;
  gap: 10px;
  width: 100%;
  max-width: 330px;
  height: 44px;
  padding: 0 16px;
  border-radius: 12px;
  background: #191c26;
  border: 1px solid #2a2f3f;
  transition: border-color 0.2s ease, background 0.2s ease;
}

.search-box:hover {
  border-color: #343b4e;
}

.search-box:focus-within {
  background: #1c2030;
  border-color: #3d4560;
}

.search-icon {
  flex: 0 0 auto;
  color: #7b8296;
}

.search-box input {
  flex: 1;
  min-width: 0;
  border: none;
  outline: none;
  background: transparent;
  color: #e5e7eb;
  font-size: 14px;
  font-family: inherit;
}

.search-box input::placeholder {
  color: #7b8296;
}
</style>