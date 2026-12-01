<script setup>
defineProps({
  item: { type: Object, required: true }
})

defineEmits(['open'])
</script>

<template>
  <article class="card" @click="$emit('open', item)">
    <div class="poster">
      <img v-if="item.posterUrl" :src="item.posterUrl" :alt="item.title" loading="lazy" />
      <div v-else class="poster-fallback">{{ item.title }}</div>
      <span v-if="item.fileCount > 1" class="badge">{{ item.fileCount }} 集</span>
      <span v-if="item.status !== 'MATCHED'" class="badge warn">未识别</span>
    </div>
    <h3>{{ item.title }}</h3>
    <p class="meta">
      {{ item.subtitle }}<span v-if="item.rating"> · ★ {{ item.rating.toFixed(1) }}</span>
    </p>
  </article>
</template>