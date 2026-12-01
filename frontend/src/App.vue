<script setup>
import { computed, onMounted, ref, watch } from 'vue'
import GlowSearch from './components/GlowSearch.vue'
import HeroCarousel from './components/HeroCarousel.vue'
import MediaCard from './components/MediaCard.vue'
import ThemeSwitch from './components/ThemeSwitch.vue'
import AiSettingsModal from './components/AiSettingsModal.vue'

const items = ref([])
const loading = ref(true)
const scanning = ref(false)
const query = ref('')
const category = ref('all')
const genres = ref([])

/** 深色 / 浅色主题，存在 localStorage，刷新后保持 */
const theme = ref(localStorage.getItem('cinewall-theme') || 'dark')
document.documentElement.dataset.theme = theme.value

watch(theme, (value) => {
  document.documentElement.dataset.theme = value
  localStorage.setItem('cinewall-theme', value)
})

function toggleGenre(id) {
  const i = genres.value.indexOf(id)
  if (i >= 0) {
    genres.value.splice(i, 1)
  } else {
    genres.value.push(id)
  }
}
const detail = ref(null)
const playing = ref(null)
const toast = ref('')
const config = ref({ tmdbEnabled: true, libraryRoot: '' })
const showAi = ref(false)
const locationFile = ref(null)

/** 有任何弹层打开时锁住页面滚动，避免滚轮穿透到后面的海报墙 */
const anyOverlay = computed(() => !!(detail.value || playing.value || showAi.value || locationFile.value))

watch(anyOverlay, (open) => {
  document.body.style.overflow = open ? 'hidden' : ''
})
const progress = ref(null)
const rematching = ref(false)
const fixing = ref(false)
const fixTitle = ref('')
const activeSeason = ref(null)

/** 详情页背景用横版剧照（和封面竖版海报不是同一张） */
const sheetBg = computed(() => {
  const card = detail.value?.card
  const url = card?.backdropUrl || card?.posterUrl
  return url ? { backgroundImage: `url(${url})` } : {}
})

/** 这部剧有哪些季（0 表示没解析出季号的正片/特别篇） */
const seasons = computed(() => {
  const set = new Set()
  for (const f of detail.value?.files || []) {
    set.add(f.season ?? 0)
  }
  return [...set].sort((a, b) => a - b)
})

const visibleFiles = computed(() => {
  const files = detail.value?.files || []
  if (activeSeason.value === null) {
    return files
  }
  return files.filter((f) => (f.season ?? 0) === activeSeason.value)
})

function countSeason(season) {
  return (detail.value?.files || []).filter((f) => (f.season ?? 0) === season).length
}
const scanMenuOpen = ref(false)

/** TMDB 类型 id → 中文名（电影、剧集、动漫通用） */
const GENRE_NAMES = {
  28: '动作', 12: '冒险', 16: '动画', 35: '喜剧', 80: '犯罪', 99: '纪录',
  18: '剧情', 10751: '家庭', 14: '奇幻', 36: '历史', 27: '恐怖', 10402: '音乐',
  9648: '悬疑', 10749: '爱情', 878: '科幻', 10770: '电视电影', 53: '惊悚',
  10752: '战争', 37: '西部', 10759: '动作冒险', 10762: '儿童', 10763: '新闻',
  10764: '真人秀', 10765: '科幻奇幻', 10766: '肥皂剧', 10767: '脱口秀', 10768: '战争政治'
}

function isAnime(item) {
  return (item.genres || []).includes(16)
}

const categories = computed(() => {
  const all = items.value
  const anime = all.filter(isAnime)
  const movie = all.filter((i) => !isAnime(i) && i.type === 'MOVIE')
  const show = all.filter((i) => !isAnime(i) && i.type === 'SHOW')
  return [
    { key: 'all', label: '全部', count: all.length },
    { key: 'movie', label: '电影', count: movie.length },
    { key: 'show', label: '剧集', count: show.length },
    { key: 'anime', label: '动漫', count: anime.length }
  ]
})

const categoryItems = computed(() => {
  if (category.value === 'movie') return items.value.filter((i) => !isAnime(i) && i.type === 'MOVIE')
  if (category.value === 'show') return items.value.filter((i) => !isAnime(i) && i.type === 'SHOW')
  if (category.value === 'anime') return items.value.filter(isAnime)
  return items.value
})

const genreChips = computed(() => {
  const counts = new Map()
  for (const item of categoryItems.value) {
    for (const g of item.genres || []) {
      counts.set(g, (counts.get(g) || 0) + 1)
    }
  }
  return [...counts.entries()]
    .filter(([id]) => GENRE_NAMES[id])
    .sort((a, b) => b[1] - a[1])
    .slice(0, 12)
    .map(([id]) => ({ id, name: GENRE_NAMES[id] }))
})

const filtered = computed(() => {
  const q = query.value.trim().toLowerCase()
  return categoryItems.value.filter((m) => {
    if (genres.value.length && !genres.value.some((g) => (m.genres || []).includes(g))) return false
    if (!q) return true
    return (m.title || '').toLowerCase().includes(q)
  })
})

/** 首屏横版大图：只放有横版剧照的、已识别的影片；多放几部，一轮转得久一点 */
const heroItems = computed(() =>
  items.value.filter((i) => i.realPoster && i.backdropUrl && i.status === 'MATCHED').slice(0, 12)
)

const showHero = computed(() =>
  !query.value.trim() && category.value === 'all' && !genres.value.length && items.value.length > 3
)

const gridItems = computed(() => filtered.value)

/** 认出来的和没认出来的分开排：没认出来的单独放最下面一块 */
const matchedItems = computed(() =>
  gridItems.value.filter((i) => i.status === 'MATCHED' && i.realPoster)
)
const unmatchedItems = computed(() =>
  gridItems.value.filter((i) => i.status !== 'MATCHED' && i.realPoster)
)
/** 只有占位图的（包括未识别的），统一放最后 */
const noCoverItems = computed(() => gridItems.value.filter((i) => !i.realPoster))

/** 没识别出来的条目数：只有 >0 时才在导航栏显示「AI 识别」 */
const unmatchedCount = computed(() => items.value.filter((i) => i.status !== 'MATCHED').length)

onMounted(async () => {
  await Promise.all([loadConfig(), loadLibrary()])
  loading.value = false
  // 页面刷新时如果后台正在扫描，继续显示进度
  try {
    const res = await fetch('/api/scan/status')
    progress.value = await res.json()
    if (progress.value.running) {
      scanning.value = true
      pollScan()
    }
  } catch (e) {
    /* 忽略 */
  }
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

async function scan(reset = false) {
  scanMenuOpen.value = false
  scanning.value = true
  toast.value = ''
  try {
    await fetch(`/api/scan?async=true&reset=${reset}`, { method: 'POST' })
    pollScan()
  } catch (e) {
    scanning.value = false
    toast.value = '扫描启动失败：' + e.message
  }
}

/** AI 重新识别在后台跑：关掉弹窗，复用扫描进度条 */
function onAiStarted() {
  showAi.value = false
  scanning.value = true
  setTimeout(pollScan, 800)
}

async function pollScan() {
  try {
    const res = await fetch('/api/scan/status')
    progress.value = await res.json()
  } catch (e) {
    scanning.value = false
    return
  }
  if (progress.value.running) {
    setTimeout(pollScan, 900)
  } else {
    scanning.value = false
    await loadLibrary()
    toast.value = progress.value.message
    setTimeout(() => (toast.value = ''), 6000)
  }
}

/** 用用户输入的名字重新刮削 */
async function applyFix() {
  const id = detail.value?.card?.id
  const title = fixTitle.value.trim()
  if (!id || !title || rematching.value) return
  rematching.value = true
  try {
    const res = await fetch(`/api/media/${id}/rematch?title=${encodeURIComponent(title)}`, { method: 'POST' })
    const body = await res.json()
    await loadLibrary()
    detail.value = await (await fetch(`/api/media/${id}`)).json()
    toast.value = body.ok ? '已按「' + title + '」重新识别' : '没找到这个片名，换个说法试试'
    if (body.ok) {
      fixing.value = false
      fixTitle.value = ''
    }
  } catch (e) {
    toast.value = '修改失败：' + e.message
  } finally {
    rematching.value = false
    setTimeout(() => (toast.value = ''), 4000)
  }
}

/** 详情页里单条重新识别 */
async function rematchCurrent() {
  const id = detail.value?.card?.id
  if (!id || rematching.value) return
  rematching.value = true
  try {
    const res = await fetch(`/api/media/${id}/rematch`, { method: 'POST' })
    const body = await res.json()
    await loadLibrary()
    detail.value = await (await fetch(`/api/media/${id}`)).json()
    toast.value = body.ok ? '重新识别完成' : '还是没认出来，可以试试 AI 识别'
  } catch (e) {
    toast.value = '重新识别失败：' + e.message
  } finally {
    rematching.value = false
    setTimeout(() => (toast.value = ''), 4000)
  }
}

async function open(item) {
  playing.value = null
  try {
    detail.value = await (await fetch(`/api/media/${item.id}`)).json()
    // 多季时默认只看第一季，避免一屏刷出上百集
    const set = new Set((detail.value.files || []).map((f) => f.season ?? 0))
    activeSeason.value = set.size > 1 ? Math.min(...set) : null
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
        </div>
      </div>
      <div class="topbar-search">
        <GlowSearch v-model="query" placeholder="搜索片名…" />
      </div>
      <button v-if="unmatchedCount > 0" class="ai-btn" @click="showAi = true">
        AI 识别<span class="ai-badge">{{ unmatchedCount }}</span>
      </button>
      <div class="scan-group">
        <button class="scan" :disabled="scanning" @click="scan()">
          {{ scanning ? '扫描中…' : '扫描' }}
        </button>
        <button class="scan-caret" :disabled="scanning" title="更多扫描方式" @click.stop="scanMenuOpen = !scanMenuOpen">
          ▾
        </button>
        <div v-if="scanMenuOpen" class="scan-menu" @click.stop>
          <button @click="scan(false)">
            扫描新片
            <small>只处理新增文件，快</small>
          </button>
          <button @click="scan(true)">
            全部重扫
            <small>清空后重新识别，慢但彻底</small>
          </button>
        </div>
        <div v-if="scanMenuOpen" class="menu-backdrop" @click="scanMenuOpen = false"></div>
      </div>
    </header>

    <div v-if="!config.tmdbEnabled && items.some((i) => i.status !== 'MATCHED')" class="notice">
      未配置 <code>TMDB_API_KEY</code>，当前使用本地文件名解析（海报为自动生成）。配置后重新扫描即可获取真实海报与评分。
    </div>

    <transition name="fade">
      <div v-if="toast" class="toast">{{ toast }}</div>
    </transition>

    <div class="body">
      <aside class="sidebar">
        <p class="side-title">分类</p>
        <button
          v-for="c in categories"
          :key="c.key"
          class="side-item"
          :class="{ active: category === c.key }"
          @click="category = c.key; genres = []"
        >
          <span>{{ c.label }}</span>
          <span class="side-count">{{ c.count }}</span>
        </button>

        <template v-if="genreChips.length">
          <div class="side-title-row">
            <p class="side-title">类型</p>
            <button v-if="genres.length" class="side-clear" @click="genres = []">清除</button>
          </div>
          <div class="chips">
            <button
              v-for="g in genreChips"
              :key="g.id"
              class="chip"
              :class="{ active: genres.includes(g.id) }"
              @click="toggleGenre(g.id)"
            >
              <span v-if="genres.includes(g.id)" class="chip-check">✓</span>{{ g.name }}
            </button>
          </div>
        </template>

        <div class="side-footer">
          <span class="theme-label">{{ theme === 'dark' ? '深色' : '浅色' }}</span>
          <ThemeSwitch v-model="theme" />
        </div>
      </aside>

      <main class="content">
      <div v-if="progress && progress.running" class="scan-bar">
        <div
          class="scan-bar-fill"
          :style="{ width: (progress.phase === 'MATCHING' ? Math.max(progress.percent, 2) : 12) + '%' }"
        ></div>
        <div class="scan-bar-text">
          <template v-if="progress.phase === 'LISTING'">正在遍历网盘目录…</template>
          <template v-else>
            识别中 {{ progress.processed }} / {{ progress.total }} · 已入库 {{ progress.added }}
            <span v-if="progress.filtered">· 跳过 {{ progress.filtered }}</span>
          </template>
        </div>
      </div>
      <div v-if="loading" class="hint">加载中…</div>

      <div v-else-if="items.length === 0" class="empty">
        <h2>影视墙还是空的</h2>
        <p>把视频放进 <code>{{ config.libraryRoot }}</code>，然后点右上角「扫描媒体库」。</p>
        <p class="muted">没有片源？先跑一下 <code>scripts\fetch-sample-media.ps1</code> 拉几个示例视频。</p>
      </div>

      <template v-else>
        <HeroCarousel v-if="showHero" :items="heroItems" @open="open" />

        <section class="grid">
          <MediaCard v-for="item in matchedItems" :key="item.id" :item="item" @open="open" />
        </section>

        <section v-if="unmatchedItems.length" class="unmatched-block">
          <h2 class="unmatched-head">其他</h2>
          <div class="grid">
            <MediaCard v-for="item in unmatchedItems" :key="item.id" :item="item" @open="open" />
          </div>
        </section>

        <section v-if="noCoverItems.length" class="unmatched-block">
          <h2 class="unmatched-head">暂无封面</h2>
          <div class="grid">
            <MediaCard v-for="item in noCoverItems" :key="item.id" :item="item" @open="open" />
          </div>
        </section>
      </template>
    </main>
    </div>

    <AiSettingsModal v-if="showAi" :unmatched="unmatchedCount" @close="showAi = false" @saved="showAi = false" @refresh="loadLibrary" @ai-started="onAiStarted" />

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
        <div class="sheet-bg" :style="sheetBg"></div>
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
            <button class="rematch" :disabled="rematching" @click="rematchCurrent">
              {{ rematching ? '识别中…' : '重新识别' }}
            </button>
            <button class="rematch" @click="fixing = !fixing">
              {{ fixing ? '收起' : '手动修改' }}
            </button>

            <div v-if="fixing" class="fix-row">
              <input
                v-model="fixTitle"
                type="text"
                placeholder="输入正确的片名，可带年份，如：乔家的儿女 2021"
                @keyup.enter="applyFix"
              />
              <button class="fix-ok" :disabled="rematching || !fixTitle.trim()" @click="applyFix">
                {{ rematching ? '识别中…' : '确定' }}
              </button>
            </div>
          </div>
        </div>

        <video v-if="playing" class="player" :src="playing.streamUrl" controls autoplay playsinline />

        <div v-if="seasons.length > 1" class="season-tabs">
          <button class="season-tab" :class="{ active: activeSeason === null }" @click="activeSeason = null">
            全部 <span class="season-count">{{ detail.files.length }}</span>
          </button>
          <button
            v-for="s in seasons"
            :key="s"
            class="season-tab"
            :class="{ active: activeSeason === s }"
            @click="activeSeason = s"
          >
            {{ s === 0 ? '其他' : `第 ${s} 季` }}
            <span class="season-count">{{ countSeason(s) }}</span>
          </button>
        </div>

        <ul class="files">
          <li
            v-for="f in visibleFiles"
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