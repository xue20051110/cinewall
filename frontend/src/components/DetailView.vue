<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'

const props = defineProps({
  detail: { type: Object, required: true },
  genres: { type: Array, default: () => [] },
  rematching: { type: Boolean, default: false },
  /** { enabled, command } —— 本机播放器信息 */
  externalPlayer: { type: Object, default: null }
})

const emit = defineEmits(['close', 'external', 'rematch', 'fix', 'locate'])

const activeSeason = ref(null)
const fixing = ref(false)
const fixTitle = ref('')
const showOverview = ref(false)

const card = computed(() => props.detail.card)
const files = computed(() => props.detail.files || [])
/** 简介在 detail 顶层，不在 card 上 */
const overview = computed(() => props.detail.overview || '')

/** 简介是否真的被两行截断（按实际渲染高度判断，而不是字数） */
const overviewEl = ref(null)
const overflows = ref(false)

function measureOverview() {
  const el = overviewEl.value
  overflows.value = !!el && el.scrollHeight > el.clientHeight + 1
}

onMounted(() => nextTick(measureOverview))
watch(() => props.detail, () => nextTick(measureOverview))

const seasons = computed(() => {
  const set = new Set()
  for (const f of files.value) {
    set.add(f.season ?? 0)
  }
  return [...set].sort((a, b) => a - b)
})

const multiSeason = computed(() => seasons.value.length > 1)

const currentSeason = computed(() => {
  if (activeSeason.value !== null) {
    return activeSeason.value
  }
  return multiSeason.value ? seasons.value[0] : null
})

const visibleFiles = computed(() => {
  if (currentSeason.value === null) {
    return files.value
  }
  return files.value.filter((f) => (f.season ?? 0) === currentSeason.value)
})

const anchorFile = computed(() => visibleFiles.value[0] || files.value[0] || null)

const heroStyle = computed(() => {
  const url = card.value.backdropUrl || card.value.posterUrl
  return url ? { backgroundImage: `url(${url})` } : {}
})

const metaLine = computed(() => {
  const parts = []
  if (card.value.year) parts.push(card.value.year)
  if (card.value.type === 'SHOW') parts.push(`共 ${files.value.length} 集`)
  if (props.genres.length) parts.push(props.genres.slice(0, 3).join(' / '))
  return parts
})

function epLabel(file) {
  const s = file.season
  const e = file.episode
  if (e == null) return '正片'
  return s ? `S${s}E${e}` : `第 ${e} 集`
}

function fmtSize(bytes) {
  if (!bytes) return ''
  const gb = bytes / 1024 / 1024 / 1024
  return gb >= 1 ? gb.toFixed(1) + ' GB' : Math.round(bytes / 1024 / 1024) + ' MB'
}

function submitFix() {
  const title = fixTitle.value.trim()
  if (!title) return
  fixing.value = false
  emit('fix', title)
}

/* ---------- 单集横条：滚轮横向滚动 ---------- */
const strip = ref(null)

function onWheel(event) {
  const el = strip.value
  if (!el || el.scrollWidth <= el.clientWidth) return
  event.preventDefault()
  const delta = event.deltaMode === 1 ? event.deltaY * 16 : event.deltaY
  el.scrollLeft += delta
}

// 切换季时横条会重建，所以要跟着重新挂监听
watch(strip, (el, old) => {
  old?.removeEventListener('wheel', onWheel)
  el?.addEventListener('wheel', onWheel, { passive: false })
}, { flush: 'post' })

onBeforeUnmount(() => {
  strip.value?.removeEventListener('wheel', onWheel)
})

function openFix() {
  fixing.value = true
  fixTitle.value = card.value.title || ''
}
</script>

<template>
  <div class="dv">
    <div class="dv-hero" :style="heroStyle">
      <div class="dv-hero-fade"></div>

      <div class="dv-head">
        <h1 class="dv-title">{{ card.title }}</h1>
        <div class="dv-meta">
          <span v-if="card.rating" class="dv-score">★ {{ card.rating.toFixed(1) }}</span>
          <span v-for="(m, i) in metaLine" :key="i">{{ m }}</span>
        </div>
      </div>
    </div>

    <div class="dv-main">
      <div class="dv-row">
        <button class="dv-play" :disabled="!files.length" @click="emit('external', visibleFiles[0] || files[0])">
          <svg width="14" height="14" viewBox="0 0 24 24" fill="currentColor"><path d="M8 5v14l11-7z" /></svg>
          播放
        </button>

        <div class="dv-overview-wrap">
          <p ref="overviewEl" class="dv-overview">{{ overview || '暂无简介' }}</p>
          <button v-if="overflows" class="dv-more" @click="showOverview = true">更多</button>
        </div>

        <div class="dv-tools">
          <button class="dv-fix-btn" @click="openFix">手动修改</button>
        </div>
      </div>

      <div v-if="fixing" class="dv-dialog" @click.self="fixing = false">
        <div class="dv-dialog-card dv-fix-card">
          <div class="dv-dialog-head">
            <span>手动修改片名</span>
            <button class="dv-dialog-close" @click="fixing = false">×</button>
          </div>
          <p class="dv-fix-tip">建议输入电影名和年份，结果更准确</p>
          <div class="dv-fix-row">
            <input
              v-model="fixTitle"
              type="text"
              placeholder="例如：肖申克的救赎 1994"
              @keyup.enter="submitFix"
            />
            <button class="dv-ok" :disabled="rematching || !fixTitle.trim()" @click="submitFix">
              {{ rematching ? '识别中…' : '确定' }}
            </button>
          </div>
          <button class="dv-auto" :disabled="rematching" @click="emit('rematch')">
            不知道叫什么？按现有文件名自动再识别一次
          </button>
        </div>
      </div>

      <template v-if="files.length">
        <div v-if="multiSeason" class="dv-seasons">
          <button
            v-for="s in seasons"
            :key="s"
            class="dv-season"
            :class="{ active: s === currentSeason }"
            @click="activeSeason = s"
          >
            {{ s === 0 ? '其他' : `第 ${s} 季` }}
            <span class="dv-count">{{ files.filter((f) => (f.season ?? 0) === s).length }}</span>
          </button>
        </div>

        <Transition name="ep" mode="out-in">
          <div ref="strip" class="dv-episodes" :key="currentSeason ?? 'all'">
            <div v-for="file in visibleFiles" :key="file.id" class="dv-ep-cell">
              <button class="dv-episode" @click="emit('external', file)">
                <span class="dv-ep-thumb" :style="heroStyle">
                  <span class="dv-ep-mask"></span>
                  <span class="dv-ep-no">{{ epLabel(file) }}</span>
                </span>
                <span class="dv-ep-name">{{ file.fileName }}</span>
              </button>
              <button class="dv-ep-locate" title="查看文件位置" @click.stop="emit('locate', file)">
                位置
              </button>
            </div>
          </div>
        </Transition>

        <div v-if="anchorFile" class="dv-file-info">
          <p class="dv-file-name">{{ anchorFile.fileName }}</p>
          <p class="dv-file-path">{{ anchorFile.path }}</p>
          <p class="dv-file-meta">
            共 {{ files.length }} 个文件 · {{ fmtSize(anchorFile.size) }}
            <a v-if="anchorFile.locationUrl" :href="anchorFile.locationUrl" target="_blank" rel="noreferrer">
              在 OpenList 打开
            </a>
          </p>
        </div>
      </template>
    </div>

    <div v-if="showOverview" class="dv-dialog" @click.self="showOverview = false">
      <div class="dv-dialog-card">
        <div class="dv-dialog-head">
          <span>{{ card.title }}</span>
          <button class="dv-dialog-close" @click="showOverview = false">×</button>
        </div>
        <p class="dv-dialog-text">{{ overview }}</p>
      </div>
    </div>
  </div>
</template>

<style scoped>
.dv {
  position: relative;
  padding-bottom: 60px;
}

/* 大幅背景图：占满上部，尽量不压暗 */
.dv-hero {
  position: relative;
  height: 78vh;
  min-height: 420px;
  margin: 0 -34px 0;
  background-size: cover;
  background-position: center 22%;
  background-color: #12101a;
}

.dv-hero-fade {
  position: absolute;
  inset: 0;
  background: linear-gradient(
    180deg,
    rgba(0, 0, 0, 0) 0%,
    rgba(0, 0, 0, 0) 52%,
    rgba(0, 0, 0, 0.45) 78%,
    var(--wall-bg) 100%
  );
}

/* 标题压在图上，左边距和下方播放按钮对齐 */
.dv-head {
  position: absolute;
  left: 0;
  right: 0;
  bottom: 26px;
  padding: 0 34px;
}

.dv-title {
  margin: 0 0 8px;
  font-size: 34px;
  line-height: 1.15;
  color: #fff;
  text-shadow: 0 2px 16px rgba(0, 0, 0, 0.75);
}

.dv-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 14px;
  font-size: 13px;
  color: rgba(255, 255, 255, 0.82);
  text-shadow: 0 1px 10px rgba(0, 0, 0, 0.7);
}

.dv-score {
  color: #4ade80;
  font-weight: 600;
}

.dv-main {
  position: relative;
  padding-top: 4px;
}

/* 播放按钮 + 简介同一行 */
.dv-row {
  display: flex;
  align-items: flex-start;
  gap: 22px;
  margin: 0 0 22px;
}

/* 播放按钮：深色主题用白底黑字，浅色主题用黑底白字 */
.dv-play {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 10px;
  flex: 0 0 auto;
  width: 210px;
  height: 40px;
  border: none;
  border-radius: 6px;
  background: #ffffff;
  color: #0b0b0f;
  font-size: 14px;
  font-weight: 700;
  cursor: pointer;
  transition: background 0.2s, color 0.2s;
}

.dv-play:hover:not(:disabled) {
  background: #e6e6ec;
}

html[data-theme="light"] .dv-play {
  background: #0b0b0f;
  color: #ffffff;
}

html[data-theme="light"] .dv-play:hover:not(:disabled) {
  background: #22222a;
}

/* mpv 播放按钮：和「播放」同款配色，深色主题白底、浅色主题黑底 */
.dv-external {
  flex: 0 0 auto;
  height: 40px;
  padding: 0 26px;
  border-radius: 6px;
  border: none;
  background: #ffffff;
  color: #0b0b0f;
  font-size: 14px;
  font-weight: 700;
  cursor: pointer;
  white-space: nowrap;
  transition: background 0.2s, color 0.2s;
}

.dv-external:hover:not(:disabled) {
  background: #e6e6ec;
}

html[data-theme="light"] .dv-external {
  background: #0b0b0f;
  color: #ffffff;
}

html[data-theme="light"] .dv-external:hover:not(:disabled) {
  background: #22222a;
}

.dv-external:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}

.dv-play:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}

/* 简介：两行截断 + 右下角“更多” */
.dv-overview-wrap {
  position: relative;
  flex: 1;
  min-width: 0;
}

.dv-overview {
  margin: 2px 0 0;
  font-size: 13px;
  line-height: 1.75;
  color: var(--text);
  display: -webkit-box;
  -webkit-line-clamp: 2;
  line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

/* 没装播放器时的提示条 */
.dv-player-warn {
  margin: 0 0 20px;
  padding: 10px 14px;
  border-radius: 8px;
  border: 1px solid rgba(255, 176, 46, 0.45);
  background: rgba(255, 176, 46, 0.1);
  color: #f0d9a8;
  font-size: 12.5px;
  line-height: 1.7;
}

.dv-player-warn code {
  background: rgba(0, 0, 0, 0.25);
  padding: 1px 5px;
  border-radius: 4px;
}

.dv-player-warn a {
  color: var(--accent);
  margin-left: 6px;
}

.dv-more {
  position: absolute;
  right: 0;
  bottom: 0;
  padding: 0 0 0 26px;
  border: none;
  background: linear-gradient(90deg, rgba(0, 0, 0, 0) 0%, var(--wall-bg) 45%);
  color: var(--accent);
  font-size: 13px;
  cursor: pointer;
}

.dv-tools {
  display: flex;
  gap: 8px;
  flex: 0 0 auto;
}

/* 手动修改：加边框和浅色底，让它显眼一点 */
.dv-fix-btn {
  height: 40px;
  padding: 0 16px;
  border-radius: 6px;
  border: 1px solid rgba(255, 176, 46, 0.55);
  background: rgba(255, 176, 46, 0.12);
  color: var(--accent);
  font-size: 13px;
  font-weight: 600;
  cursor: pointer;
  white-space: nowrap;
  transition: background 0.2s;
}

.dv-fix-btn:hover {
  background: rgba(255, 176, 46, 0.22);
}

/* 手动修改弹窗 */
.dv-fix-card {
  width: min(520px, 100%);
}

.dv-fix-tip {
  margin: 0 0 14px;
  font-size: 12.5px;
  line-height: 1.7;
  color: var(--muted);
}

.dv-fix-row {
  display: flex;
  gap: 10px;
}

.dv-fix-row input {
  flex: 1;
  height: 40px;
  padding: 0 12px;
  border-radius: 8px;
  border: 1px solid var(--line);
  background: rgba(255, 255, 255, 0.05);
  color: var(--text);
  font-size: 13px;
  outline: none;
}

.dv-fix-row input:focus {
  border-color: rgba(255, 176, 46, 0.6);
}

.dv-ok {
  height: 40px;
  padding: 0 20px;
  border: none;
  border-radius: 8px;
  background: var(--accent);
  color: #1a1206;
  font-weight: 700;
  font-size: 13px;
  cursor: pointer;
  white-space: nowrap;
}

.dv-ok:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}

.dv-auto {
  margin-top: 14px;
  padding: 0;
  border: none;
  background: none;
  color: var(--muted);
  font-size: 12px;
  text-decoration: underline;
  cursor: pointer;
}

.dv-auto:hover {
  color: var(--text);
}

.dv-seasons {
  display: flex;
  flex-wrap: wrap;
  gap: 24px;
  margin-bottom: 20px;
  border-bottom: 1px solid var(--line);
  padding-bottom: 12px;
}

.dv-season {
  position: relative;
  padding: 4px 0 12px;
  border: none;
  background: none;
  color: var(--muted);
  font-size: 14px;
  cursor: pointer;
}

.dv-season.active {
  color: var(--text);
  font-weight: 600;
}

.dv-season.active::after {
  content: '';
  position: absolute;
  left: 0;
  right: 0;
  bottom: -13px;
  height: 2px;
  background: var(--accent);
}

.dv-count {
  margin-left: 5px;
  font-size: 11px;
  opacity: 0.65;
}

/* 单集：横向长条，铺到界面最右边 */
.dv-episodes {
  display: flex;
  gap: 14px;
  overflow-x: auto;
  scrollbar-width: none;
  padding: 6px 0 10px;
  margin: 0 -34px 26px 0;
  padding-right: 34px;
}

.dv-episodes::-webkit-scrollbar {
  display: none;
}

/* 切换季：整排从右侧滑入 */
.ep-enter-active {
  transition: transform 0.38s cubic-bezier(0.22, 0.61, 0.36, 1), opacity 0.38s ease;
}

.ep-leave-active {
  transition: opacity 0.14s ease;
}

.ep-enter-from {
  transform: translateX(90px);
  opacity: 0;
}

.ep-leave-to {
  opacity: 0;
}

.dv-ep-cell {
  position: relative;
  flex: 0 0 158px;
  width: 158px;
  max-width: 158px;
  overflow: hidden;
}

.dv-episode {
  display: flex;
  flex-direction: column;
  gap: 6px;
  width: 158px;
  padding: 0;
  border: none;
  background: none;
  text-align: left;
  cursor: pointer;
}

.dv-ep-thumb {
  position: relative;
  display: flex;
  align-items: flex-end;
  justify-content: flex-start;
  width: 158px;
  height: 89px;
  border-radius: 7px;
  background-size: cover;
  background-position: center;
  overflow: hidden;
  border: 1px solid rgba(255, 255, 255, 0.1);
  transition: transform 0.18s ease, border-color 0.18s ease;
}

.dv-ep-mask {
  position: absolute;
  inset: 0;
  background: linear-gradient(180deg, rgba(0, 0, 0, 0.05) 0%, rgba(0, 0, 0, 0.55) 100%);
  transition: opacity 0.18s ease;
}

.dv-ep-no {
  position: relative;
  z-index: 1;
  margin: 0 0 7px 8px;
  padding: 1px 7px;
  border-radius: 4px;
  background: rgba(0, 0, 0, 0.6);
  font-size: 11px;
  font-weight: 700;
  color: #fff;
  letter-spacing: 0.03em;
}

/* 悬浮：只轻微放大并高亮描边，不做位移 */
.dv-ep-cell:hover .dv-ep-thumb {
  transform: scale(1.035);
  border-color: rgba(255, 176, 46, 0.85);
}

.dv-ep-cell:hover .dv-ep-mask {
  opacity: 0.55;
}

.dv-ep-name {
  font-size: 11.5px;
  color: var(--muted);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.dv-ep-locate {
  position: absolute;
  top: 5px;
  right: 5px;
  z-index: 2;
  padding: 2px 7px;
  border-radius: 4px;
  border: none;
  background: rgba(0, 0, 0, 0.66);
  color: #e5e7eb;
  font-size: 10.5px;
  opacity: 0;
  cursor: pointer;
  transition: opacity 0.18s, background 0.18s;
}

.dv-ep-cell:hover .dv-ep-locate {
  opacity: 1;
}

.dv-ep-locate:hover {
  background: rgba(255, 176, 46, 0.9);
  color: #1a1206;
}

.dv-file-info {
  padding-top: 18px;
  border-top: 1px solid var(--line);
}

.dv-file-name {
  margin: 0 0 4px;
  font-size: 12.5px;
  color: #c9ccd6;
  word-break: break-all;
}

.dv-file-path {
  margin: 0 0 4px;
  font-size: 12px;
  color: #6b7280;
  word-break: break-all;
}

.dv-file-meta {
  margin: 0;
  font-size: 12px;
  color: #6b7280;
}

.dv-file-meta a {
  margin-left: 10px;
  color: var(--accent);
  text-decoration: none;
}

/* 简介弹框 */
.dv-dialog {
  position: fixed;
  inset: 0;
  z-index: 60;
  background: rgba(0, 0, 0, 0.55);
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 24px;
}

.dv-dialog-card {
  width: min(620px, 100%);
  max-height: 70vh;
  overflow-y: auto;
  background: var(--bg-soft);
  border: 1px solid var(--line);
  border-radius: 12px;
  padding: 20px 22px;
  box-shadow: 0 30px 70px rgba(0, 0, 0, 0.55);
}

.dv-dialog-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 12px;
  font-size: 15px;
  font-weight: 600;
}

.dv-dialog-close {
  width: 26px;
  height: 26px;
  border: none;
  border-radius: 50%;
  background: rgba(255, 255, 255, 0.08);
  color: inherit;
  font-size: 16px;
  cursor: pointer;
}

.dv-dialog-text {
  margin: 0;
  font-size: 13px;
  line-height: 1.9;
  color: var(--text);
}

@media (max-width: 1024px) {
  .dv-hero {
    height: 52vh;
  }

  .dv-row {
    flex-wrap: wrap;
  }

  .dv-play {
    width: 100%;
  }
}
</style>