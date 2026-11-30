<script setup>
import { computed, onMounted, ref } from 'vue'
import GlowSearch from './components/GlowSearch.vue'
import HeroCarousel from './components/HeroCarousel.vue'
import AiSettingsModal from './components/AiSettingsModal.vue'

const items = ref([])
const loading = ref(true)
const scanning = ref(false)
const query = ref('')
const detail = ref(null)
const playing = ref(null)
const toast = ref('')
const config = ref({ tmdbEnabled: true, libraryRoot: '' })
const showAi = ref(false)
const locationFile = ref(null)

const filtered = computed(() => {
  const q = query.value.trim().toLowerCase()
  if (!q) return items.value
  return items.value.filter((m) => (m.title || '').toLowerCase().includes(q))
})

/** 首屏横版大图：最多 6 部 */
const heroItems = computed(() => items.value.slice(0, 6))

const showHero = computed(() => !query.value.trim() && items.value.length > 3)

/** 大图区之外的片子，按海报墙继续排 */
const gridItems = computed(() => {
  if (query.value.trim()) return filtered.value
  return items.value.length > 6 ? items.value.slice(6) : items.value
})

/** 没识别出来的条目数：只有 >0 时才在导航栏显示「AI 识别」 */
const unmatchedCount = computed(() => items.value.filter((i) => i.status !== 'MATCHED').length)

onMounted(async () => {
  await Promise.all([loadConfig(), loadLibrary()])
  loading.value = false
})

async function loadConfig() {
  try {
    config.value = await (await fetch('/api/config')).json()
  } catch (e) {
    /* 后端没起来时静默 */
  }
}

async function loadLibrary() {
  try {
    const res = await fetch('/api/library')
    items.value = await res.json()
  } catch (e) {
    toast.value = '无法连接后端，请确认 8080 端口已启动'
  }
}

async function scan() {
  scanning.value = true
  try {
    const res = await fetch('/api/scan', { method: 'POST' })
    const result = await res.json()
    toast.value = result.message
    await loadLibrary()
  } catch (e) {
    toast.value = '扫描失败：' + e.message
  } finally {
    scanning.value = false
    setTimeout(() => (toast.value = ''), 6000)
  }
}

async function open(item) {
  playing.value = null
  try {
    detail.value = await (await fetch(`/api/media/${item.id}`)).json()
  } catch (e) {
    toast.value = '加载详情失败'
  }
}

function close() {
  detail.value = null
  playing.value = null
}

function play(file) {
  if (file) playing.value = file
}

async function copyName(name) {
  if (!name) return
  try {
    await navigator.clipboard.writeText(name)
    toast.value = '已复制：' + (name.length > 28 ? name.slice(0, 28) + '…' : name)
  } catch (e) {
    toast.value = '复制失败，请手动选择文本'
  }
  setTimeout(() => (toast.value = ''), 4000)
}

function fmtSize(bytes) {
  if (!bytes) return ''
  const gb = bytes / 1024 / 1024 / 1024
  return gb >= 1 ? gb.toFixed(1) + ' GB' : (bytes / 1024 / 1024).toFixed(0) + ' MB'
}

function epLabel(file) {
  if (file.season == null && file.episode == null) return ''
  const s = file.season == null ? '' : 'S' + String(file.season).padStart(2, '0')
  const e = file.episode == null ? '' : 'E' + String(file.episode).padStart(2, '0')
  return s + e
}
</script>

<template>
  <div class="app">
    <header class="topbar">
      <div class="brand">
        <div class="brand-text">
          <h1>小雪影视墙</h1>
          <p>网盘影视墙 · Java + AI</p>
        </div>
      </div>
      <div class="topbar-search">
        <GlowSearch v-model="query" placeholder="搜索片名…" />
      </div>
      <button v-if="unmatchedCount > 0" class="ai-btn" @click="showAi = true">
        AI 识别<span class="ai-badge">{{ unmatchedCount }}</span>
      </button>
      <button class="scan" :disabled="scanning" @click="scan">
        {{ scanning ? '扫描中…' : '扫描媒体库' }}
      </button>
    </header>

    <div v-if="!config.tmdbEnabled && items.some((i) => i.status !== 'MATCHED')" class="notice">
      未配置 <code>TMDB_API_KEY</code>，当前使用本地文件名解析（海报为自动生成）。配置后重新扫描即可获取真实海报与评分。
    </div>

    <transition name="fade">
      <div v-if="toast" class="toast">{{ toast }}</div>
    </transition>

    <main class="content">
      <div v-if="loading" class="hint">加载中…</div>

      <div v-else-if="items.length === 0" class="empty">
        <h2>影视墙还是空的</h2>
        <p>把视频放进 <code>{{ config.libraryRoot }}</code>，然后点右上角「扫描媒体库」。</p>
        <p class="muted">没有片源？先跑一下 <code>scripts\fetch-sample-media.ps1</code> 拉几个示例视频。</p>
      </div>

      <template v-else>
        <HeroCarousel v-if="showHero" :items="heroItems" @open="open" />

        <section class="grid">
          <article v-for="item in gridItems" :key="item.id" class="card" @click="open(item)">
          <div class="poster">
            <img v-if="item.posterUrl" :src="item.posterUrl" :alt="item.title" loading="lazy" />
            <div v-else class="poster-fallback">{{ item.title }}</div>
            <span v-if="item.fileCount > 1" class="badge">{{ item.fileCount }} 集</span>
            <span v-if="item.status === 'UNMATCHED'" class="badge warn">未匹配</span>
          </div>
          <h3>{{ item.title }}</h3>
          <p class="meta">
            {{ item.subtitle }}<span v-if="item.rating"> · ★ {{ item.rating.toFixed(1) }}</span>
          </p>
        </article>
        </section>
      </template>
    </main>

    <AiSettingsModal v-if="showAi" :unmatched="unmatchedCount" @close="showAi = false" @saved="showAi = false" @refresh="loadLibrary" />

    <div v-if="locationFile" class="loc-dialog" @click.self="locationFile = null">
      <div class="loc-sheet">
        <div class="loc-head">
          <h4>文件位置</h4>
          <button class="loc-close" @click="locationFile = null">×</button>
        </div>
        <p class="loc-path">{{ locationFile.path }}</p>
        <div class="loc-actions">
          <button class="loc-btn" @click="copyName(locationFile.path)">复制路径</button>
          <button class="loc-btn" @click="copyName(locationFile.fileName)">复制文件名</button>
          <a
            v-if="locationFile.locationUrl"
            class="loc-btn"
            :href="locationFile.locationUrl"
            target="_blank"
            rel="noreferrer"
          >在 OpenList 打开</a>
        </div>
        <p class="loc-tip">复制文件名后到夸克搜索框粘贴即可定位；路径可用于手动逐层查找。</p>
      </div>
    </div>

    <div v-if="detail" class="modal" @click.self="close">
      <div class="sheet">
        <button class="close" @click="close">×</button>

        <div class="sheet-body">
          <div class="sheet-poster">
            <img v-if="detail.card.posterUrl" :src="detail.card.posterUrl" :alt="detail.card.title" />
          </div>
          <div class="sheet-info">
            <h2>{{ detail.card.title }}</h2>
            <p class="meta">
              {{ detail.card.year || '' }}
              <span v-if="detail.card.rating"> · ★ {{ detail.card.rating.toFixed(1) }}</span>
              <span v-if="detail.originalTitle"> · {{ detail.originalTitle }}</span>
            </p>
            <p class="overview">{{ detail.overview || '暂无简介' }}</p>
            <button class="play" :disabled="!detail.files.length" @click="play(detail.files[0])">
              ▶ 播放
            </button>
          </div>
        </div>

        <video v-if="playing" class="player" :src="playing.streamUrl" controls autoplay playsinline />

        <ul class="files">
          <li
            v-for="f in detail.files"
            :key="f.id"
            :class="{ active: playing && playing.id === f.id }"
            @click="play(f)"
          >
            <span class="ep">{{ epLabel(f) || '正片' }}</span>
            <span class="name">{{ f.fileName }}</span>
            <button class="locate" title="查看文件位置" @click.stop="locationFile = f">
              <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8"
                   stroke-linecap="round" stroke-linejoin="round">
                <path d="M3 7a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V7z"/>
              </svg>
              <span>位置</span>
            </button>
            <span class="size">{{ fmtSize(f.size) }}</span>
          </li>
        </ul>
      </div>
    </div>
  </div>
</template>