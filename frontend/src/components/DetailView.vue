<script setup>
import { computed, ref } from 'vue'

const props = defineProps({
  detail: { type: Object, required: true },
  genres: { type: Array, default: () => [] },
  rematching: { type: Boolean, default: false }
})

const emit = defineEmits(['close', 'play', 'rematch', 'fix', 'locate'])

const activeSeason = ref(null)
const fixing = ref(false)
const fixTitle = ref('')

const card = computed(() => props.detail.card)
const files = computed(() => props.detail.files || [])

const seasons = computed(() => {
  const set = new Set()
  for (const f of files.value) {
    set.add(f.season ?? 0)
  }
  return [...set].sort((a, b) => a - b)
})

const multiSeason = computed(() => seasons.value.length > 1)

/** 多季时默认展开第一季 */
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

function seasonCount(season) {
  return files.value.filter((f) => (f.season ?? 0) === season).length
}

function selectSeason(season) {
  activeSeason.value = season
}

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
  emit('fix', title)
}
</script>

<template>
  <div class="dv">
    <button class="dv-back" @click="emit('close')">
      <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor"
           stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
        <path d="M15 18l-6-6 6-6" />
      </svg>
      返回
    </button>

    <div class="dv-hero" :style="heroStyle">
      <div class="dv-hero-fade"></div>
    </div>

    <div class="dv-content">
      <h1 class="dv-title">{{ card.title }}</h1>

      <div class="dv-meta">
        <span v-if="card.rating" class="dv-score">★ {{ card.rating.toFixed(1) }}</span>
        <span v-for="(m, i) in metaLine" :key="i">{{ m }}</span>
      </div>

      <div class="dv-actions">
        <button class="dv-play" :disabled="!files.length" @click="emit('play', visibleFiles[0] || files[0])">
          <svg width="15" height="15" viewBox="0 0 24 24" fill="currentColor"><path d="M8 5v14l11-7z" /></svg>
          播放
        </button>
        <button class="dv-ghost" :disabled="rematching" @click="emit('rematch')">
          {{ rematching ? '识别中…' : '重新识别' }}
        </button>
        <button class="dv-ghost" @click="fixing = !fixing">{{ fixing ? '收起' : '手动修改' }}</button>
      </div>

      <div v-if="fixing" class="dv-fix">
        <input
          v-model="fixTitle"
          type="text"
          placeholder="输入正确的片名，可带年份，如：乔家的儿女 2021"
          @keyup.enter="submitFix"
        />
        <button class="dv-ok" :disabled="rematching || !fixTitle.trim()" @click="submitFix">确定</button>
      </div>

      <p class="dv-overview">{{ card.overview || '暂无简介' }}</p>

      <template v-if="files.length">
        <div v-if="multiSeason" class="dv-seasons">
          <button
            v-for="s in seasons"
            :key="s"
            class="dv-season"
            :class="{ active: s === currentSeason }"
            @click="selectSeason(s)"
          >
            {{ s === 0 ? '其他' : `第 ${s} 季` }}
            <span class="dv-count">{{ seasonCount(s) }}</span>
          </button>
        </div>

        <div class="dv-episodes">
          <div v-for="file in visibleFiles" :key="file.id" class="dv-ep-cell">
            <button class="dv-episode" @click="emit('play', file)">
              <span class="dv-ep-poster">{{ epLabel(file) }}</span>
              <span class="dv-ep-name">{{ file.fileName }}</span>
            </button>
            <button class="dv-ep-locate" title="查看文件位置" @click.stop="emit('locate', file)">
              位置
            </button>
          </div>
        </div>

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
  </div>
</template>

<style scoped>
.dv {
  position: relative;
  padding-bottom: 60px;
}

.dv-back {
  position: absolute;
  top: 14px;
  left: 20px;
  z-index: 3;
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 34px;
  padding: 0 14px 0 10px;
  border: none;
  border-radius: 17px;
  background: rgba(0, 0, 0, 0.45);
  backdrop-filter: blur(6px);
  color: #f2f3f5;
  font-size: 13px;
  cursor: pointer;
}

.dv-back:hover {
  background: rgba(0, 0, 0, 0.65);
}

/* 大幅背景图：和封面竖版海报不是同一张 */
.dv-hero {
  position: relative;
  height: 440px;
  margin: -22px -34px 0;
  background-size: cover;
  background-position: center 28%;
  background-color: #12101a;
}

.dv-hero-fade {
  position: absolute;
  inset: 0;
  background: linear-gradient(180deg, rgba(10, 9, 15, 0.2) 0%, rgba(10, 9, 15, 0.6) 55%, var(--wall-bg) 100%);
}

.dv-content {
  position: relative;
  margin-top: -110px;
  max-width: 1180px;
}

.dv-title {
  margin: 0 0 10px;
  font-size: 32px;
  line-height: 1.2;
  color: var(--text);
}

.dv-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 16px;
  margin-bottom: 20px;
  font-size: 13px;
  color: var(--muted);
}

.dv-score {
  color: #4ade80;
  font-weight: 600;
}

.dv-actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
  margin-bottom: 18px;
}

.dv-play {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  height: 42px;
  padding: 0 30px;
  border: none;
  border-radius: 8px;
  background: #0b0b0f;
  color: #fff;
  font-size: 14px;
  font-weight: 600;
  cursor: pointer;
}

.dv-play:hover:not(:disabled) {
  background: #1b1b22;
}

.dv-play:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}

.dv-ghost {
  height: 42px;
  padding: 0 16px;
  border-radius: 8px;
  border: 1px solid var(--line);
  background: transparent;
  color: var(--muted);
  font-size: 13px;
  cursor: pointer;
}

.dv-ghost:hover {
  color: var(--text);
  border-color: rgba(255, 176, 46, 0.45);
}

.dv-fix {
  display: flex;
  gap: 10px;
  margin-bottom: 16px;
  max-width: 640px;
}

.dv-fix input {
  flex: 1;
  height: 38px;
  padding: 0 12px;
  border-radius: 8px;
  border: 1px solid var(--line);
  background: rgba(255, 255, 255, 0.05);
  color: var(--text);
  font-size: 13px;
  outline: none;
}

.dv-ok {
  height: 38px;
  padding: 0 18px;
  border: none;
  border-radius: 8px;
  background: var(--accent);
  color: #1a1206;
  font-weight: 700;
  cursor: pointer;
}

.dv-overview {
  max-width: 920px;
  margin: 0 0 28px;
  font-size: 13.5px;
  line-height: 1.9;
  color: #b9bdc8;
}

.dv-seasons {
  display: flex;
  flex-wrap: wrap;
  gap: 24px;
  margin-bottom: 22px;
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

.dv-episodes {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(180px, 1fr));
  gap: 18px;
  margin-bottom: 30px;
}

.dv-ep-cell {
  position: relative;
}

.dv-episode {
  display: flex;
  flex-direction: column;
  gap: 8px;
  width: 100%;
  padding: 0;
  border: none;
  background: none;
  text-align: left;
  cursor: pointer;
}

.dv-ep-poster {
  display: flex;
  align-items: center;
  justify-content: center;
  aspect-ratio: 16 / 9;
  border-radius: 8px;
  background: linear-gradient(135deg, #241f33, #16131f);
  border: 1px solid var(--line);
  color: #d6d9e2;
  font-size: 15px;
  font-weight: 700;
  letter-spacing: 0.04em;
  transition: border-color 0.2s, transform 0.2s;
}

.dv-episode:hover .dv-ep-poster {
  border-color: rgba(255, 176, 46, 0.6);
  transform: translateY(-2px);
}

.dv-ep-name {
  font-size: 12px;
  color: var(--muted);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.dv-ep-locate {
  position: absolute;
  top: 6px;
  right: 6px;
  padding: 3px 8px;
  border-radius: 6px;
  border: 1px solid rgba(255, 255, 255, 0.16);
  background: rgba(10, 9, 15, 0.72);
  color: #c9ccd6;
  font-size: 11px;
  opacity: 0;
  cursor: pointer;
  transition: opacity 0.18s;
}

.dv-ep-cell:hover .dv-ep-locate {
  opacity: 1;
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

@media (max-width: 680px) {
  .dv-hero {
    height: 250px;
  }

  .dv-content {
    margin-top: -70px;
  }

  .dv-title {
    font-size: 22px;
  }
}
</style>