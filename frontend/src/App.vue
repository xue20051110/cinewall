<script setup>
import { computed, onMounted, ref, watch } from 'vue'
import GlowSearch from './components/GlowSearch.vue'
import HeroCarousel from './components/HeroCarousel.vue'
import AgentRepair from './components/AgentRepair.vue'
import AgentChat from './components/AgentChat.vue'
import RecentlyWatched from './components/RecentlyWatched.vue'
import MediaCard from './components/MediaCard.vue'
import ThemeSwitch from './components/ThemeSwitch.vue'
import AiSettingsModal from './components/AiSettingsModal.vue'
import DetailView from './components/DetailView.vue'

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
  if (detail.value) {
    close()
  }
}
const detail = ref(null)
const toast = ref('')
const config = ref({ tmdbEnabled: true, libraryRoot: '', externalPlayer: null })
const showAi = ref(false)
const locationFile = ref(null)

/** 有任何弹层打开时锁住页面滚动，避免滚轮穿透到后面的海报墙 */
const anyOverlay = computed(() => !!(showAi.value || locationFile.value))

watch(anyOverlay, (open) => {
  document.body.style.overflow = open ? 'hidden' : ''
})
const progress = ref(null)
const rematching = ref(false)
const recentRef = ref(null)
/** 'wall' 影视墙 | 'agent' AI 片库管家 */
const view = ref('wall')
const pendingCount = ref(0)

async function openChat() {
  view.value = 'chat'
  detail.value = null
}

async function openAgent() {
  view.value = 'agent'
  detail.value = null
  try {
    const list = await (await fetch('/api/agent/pending?limit=100')).json()
    pendingCount.value = list.length
  } catch (e) {
    pendingCount.value = 0
  }
}

// 在详情页里搜索时，自动退回影视墙看结果
watch(query, () => {
  if (detail.value) {
    detail.value = null
  }
})

/** 详情页要展示的类型名 */
const detailGenres = computed(() =>
  (detail.value?.card?.genres || []).map((id) => GENRE_NAMES[id]).filter(Boolean)
)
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
async function applyFix(title) {
  const id = detail.value?.card?.id
  const clean = (title || '').trim()
  if (!id || !clean || rematching.value) return
  rematching.value = true
  toast.value = '正在按「' + clean + '」重新识别…'
  try {
    const res = await fetch(`/api/media/${id}/rematch?title=${encodeURIComponent(clean)}`, { method: 'POST' })
    const body = await res.json()
    await loadLibrary()
    if (!body.ok) {
      toast.value = '没找到这个片名，换个说法试试'
      return
    }
    // 重新识别可能把当前条目合并进另一条（同一条目被删），此时详情接口会 404
    const detailRes = await fetch(`/api/media/${id}`)
    if (!detailRes.ok) {
      detail.value = null
      toast.value = '已按「' + clean + '」识别，条目已合并到同名条目'
      return
    }
    detail.value = await detailRes.json()
    toast.value = '已按「' + clean + '」重新识别'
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
    const detailRes = await fetch(`/api/media/${id}`)
    if (!detailRes.ok) {
      detail.value = null
      toast.value = '已重新识别，条目已合并到同名条目'
      return
    }
    detail.value = await detailRes.json()
    toast.value = body.ok ? '重新识别完成' : '还是没认出来，可以试试手动修改'
  } catch (e) {
    toast.value = '重新识别失败：' + e.message
  } finally {
    rematching.value = false
    setTimeout(() => (toast.value = ''), 4000)
  }
}

async function open(item) {
  try {
    detail.value = await (await fetch(`/api/media/${item.id}`)).json()
    window.scrollTo({ top: 0 })
  } catch (e) {
    toast.value = '加载详情失败'
  }
}

function close() {
  detail.value = null
  // 回到墙上时立刻刷新一次最近观看，再补两次（等后端把 mpv 的进度落库）
  recentRef.value?.load()
  setTimeout(() => recentRef.value?.load(), 4000)
  setTimeout(() => recentRef.value?.load(), 9000)
}

/** 用本机播放器（mpv）打开 */
async function openExternal(file) {
  if (!file) return
  try {
    const res = await fetch(`/api/play/${file.id}/external`, { method: 'POST' })
    const body = await res.json().catch(() => ({}))
    if (!res.ok) {
      throw new Error(body.message || '启动失败')
    }
    const resume = body.resumeSeconds
    toast.value = resume
      ? `已从 ${fmtClock(resume)} 继续播放（${body.player || 'mpv'}）`
      : '已在 ' + (body.player || 'mpv') + ' 中打开'
    // mpv 每 10 秒写一次进度、后端再定时读，25 秒后刷新一次让"最近观看"及时出现
    setTimeout(() => recentRef.value?.load(), 25000)
  } catch (e) {
    toast.value = '打开失败：' + e.message
  }
  setTimeout(() => (toast.value = ''), 5000)
}

function fmtClock(seconds) {
  const s = Math.floor(seconds % 60)
  const m = Math.floor(seconds / 60)
  return `${m}:${String(s).padStart(2, '0')}`
}

/** 从「最近观看」点进来：打开对应条目 */
function openHistory(item) {
  if (item && item.itemId) {
    open({ id: item.itemId })
  }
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
      <button v-if="detail" class="top-back" title="返回影视墙" @click="close">
        <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor"
             stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
          <path d="M15 18l-6-6 6-6" />
        </svg>
      </button>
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
          :class="{ active: category === c.key && view === 'wall' }"
          @click="category = c.key; genres = []; view = 'wall'; close()"
        >
          <span>{{ c.label }}</span>
          <span class="side-count">{{ c.count }}</span>
        </button>

        <p class="side-title">AI</p>
        <button
          class="side-item"
          :class="{ active: view === 'chat' }"
          @click="openChat"
        >
          <span>🔍 AI 找剧</span>
        </button>
        <button
          class="side-item"
          :class="{ active: view === 'agent' }"
          @click="openAgent"
        >
          <span>✨ 片库管家</span>
          <span v-if="pendingCount" class="side-count">{{ pendingCount }}</span>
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

      <AgentRepair v-else-if="view === 'agent'" @close="view = 'wall'" @repaired="loadLibrary" />

      <AgentChat v-else-if="view === 'chat'" @open="open" />

      <div v-else-if="items.length === 0" class="empty">
        <h2>影视墙还是空的</h2>
        <p>把视频放进 <code>{{ config.libraryRoot }}</code>，然后点右上角「扫描媒体库」。</p>
        <p class="muted">没有片源？先跑一下 <code>scripts\fetch-sample-media.ps1</code> 拉几个示例视频。</p>
      </div>

      <template v-else>
        <HeroCarousel v-if="showHero" :items="heroItems" @open="open" />

        <RecentlyWatched v-if="showHero" ref="recentRef" @open="openHistory" />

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

    <Transition name="page">
      <div v-if="detail" class="detail-page">
        <DetailView
          :detail="detail"
          :genres="detailGenres"
          :rematching="rematching"
          :external-player="config.externalPlayer"
          @close="close"
          @external="openExternal"
          @rematch="rematchCurrent"
          @fix="applyFix"
          @locate="locationFile = $event"
        />
      </div>
    </Transition>
  </div>
</template>
