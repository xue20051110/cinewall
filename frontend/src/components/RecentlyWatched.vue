<script setup>
import { onBeforeUnmount, onMounted, ref, watch } from 'vue'

const emit = defineEmits(['open'])

const items = ref([])
const loading = ref(true)
const track = ref(null)
let timer = null

onMounted(() => {
  load()
  // 每 8 秒刷新一次：mpv 每 5 秒写一次进度、后端每 3 秒读一次
  timer = setInterval(load, 8000)
  window.addEventListener('focus', load)
})

// 整块是 v-if 渲染的：数据回来后才出现，所以要在 ref 变化时挂监听
watch(track, (el, old) => {
  old?.removeEventListener('wheel', onWheel)
  el?.addEventListener('wheel', onWheel, { passive: false })
}, { flush: 'post' })

onBeforeUnmount(() => {
  clearInterval(timer)
  window.removeEventListener('focus', load)
  track.value?.removeEventListener('wheel', onWheel)
})

/** 鼠标滚轮横向滚动 */
function onWheel(event) {
  const el = track.value
  if (!el || el.scrollWidth <= el.clientWidth) return
  event.preventDefault()
  const delta = event.deltaMode === 1 ? event.deltaY * 16 : event.deltaY
  el.scrollLeft += delta
}

async function load() {
  try {
    const res = await fetch('/api/history?limit=20')
    if (res.ok) {
      items.value = await res.json()
    }
  } catch (e) {
    /* 忽略：下一次轮询会重试 */
  } finally {
    loading.value = false
  }
}

// 详情页关闭时由父组件调用，立刻刷新
defineExpose({ load })

function percent(item) {
  if (!item.durationMs) return 0
  return Math.min(100, Math.round((item.positionMs / item.durationMs) * 100))
}

function fmt(ms) {
  if (!ms) return '00:00'
  const total = Math.floor(ms / 1000)
  const h = Math.floor(total / 3600)
  const m = Math.floor((total % 3600) / 60)
  const s = total % 60
  const pad = (n) => String(n).padStart(2, '0')
  return h > 0 ? `${h}:${pad(m)}:${pad(s)}` : `${m}:${pad(s)}`
}

function epLabel(item) {
  if (item.episode == null) return ''
  return item.season ? `第 ${item.season} 季 第 ${item.episode} 集` : `第 ${item.episode} 集`
}
</script>

<template>
  <section v-if="!loading && items.length" class="recent">
    <h2 class="recent-title">最近观看</h2>
    <div ref="track" class="recent-track">
      <button
        v-for="item in items"
        :key="item.fileId"
        class="recent-card"
        :title="item.title"
        @click="emit('open', item)"
      >
        <span class="recent-thumb">
          <img v-if="item.backdropUrl" :src="item.backdropUrl" :alt="item.title" loading="lazy" />
          <span v-if="percent(item)" class="recent-bar">
            <span class="recent-bar-fill" :style="{ width: percent(item) + '%' }"></span>
          </span>
        </span>
        <span class="recent-name">{{ item.title }}</span>
        <span class="recent-meta">
          <template v-if="epLabel(item)">{{ epLabel(item) }} · </template>
          看到 {{ fmt(item.positionMs) }}
        </span>
      </button>
    </div>
  </section>
</template>

<style scoped>
.recent {
  margin: 0 0 30px;
}

.recent-title {
  margin: 0 0 14px;
  font-size: 17px;
  font-weight: 600;
  color: var(--text);
}

.recent-track {
  display: flex;
  gap: 16px;
  overflow-x: auto;
  scrollbar-width: none;
  padding-bottom: 6px;
  margin-right: -34px;
  padding-right: 34px;
}

.recent-track::-webkit-scrollbar {
  display: none;
}

.recent-card {
  flex: 0 0 236px;
  padding: 0;
  border: none;
  background: none;
  text-align: left;
  cursor: pointer;
}

.recent-thumb {
  position: relative;
  display: block;
  height: 133px;
  border-radius: 9px;
  overflow: hidden;
  background: #191722;
  border: 1px solid rgba(255, 255, 255, 0.08);
}

.recent-thumb img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  transition: transform 0.25s ease;
}

.recent-card:hover .recent-thumb img {
  transform: scale(1.04);
}

.recent-card:hover .recent-thumb {
  border-color: rgba(255, 176, 46, 0.7);
}

/* 底部进度条 */
.recent-bar {
  position: absolute;
  left: 0;
  right: 0;
  bottom: 0;
  height: 3px;
  background: rgba(255, 255, 255, 0.22);
}

.recent-bar-fill {
  display: block;
  height: 100%;
  background: var(--accent);
}

.recent-name {
  display: block;
  margin-top: 8px;
  font-size: 13px;
  color: var(--text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.recent-meta {
  display: block;
  margin-top: 2px;
  font-size: 11.5px;
  color: var(--muted);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
</style>