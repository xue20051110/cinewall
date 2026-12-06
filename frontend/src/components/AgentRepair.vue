<script setup>
import { computed, onMounted, reactive, ref } from 'vue'

const emit = defineEmits(['close', 'repaired'])

const items = ref([])
const plans = reactive({})
const results = reactive({})
const loading = ref(true)
const analyzing = ref(false)
const applying = ref(false)
const progress = ref({ done: 0, total: 0 })
const error = ref('')

onMounted(load)

async function load() {
  loading.value = true
  error.value = ''
  try {
    const res = await fetch('/api/agent/pending?limit=100')
    if (!res.ok) throw new Error('加载失败')
    items.value = await res.json()
  } catch (e) {
    error.value = '加载待修复列表失败：' + e.message
  } finally {
    loading.value = false
  }
}

async function post(url, options = {}) {
  const res = await fetch(url, { method: 'POST', ...options })
  const body = await res.json().catch(() => ({}))
  return body
}

/** 逐条让 agent 给建议（不写库） */
async function analyze() {
  if (analyzing.value || !items.value.length) return
  analyzing.value = true
  progress.value = { done: 0, total: items.value.length }
  for (const item of items.value) {
    if (results[item.id]?.ok) {
      progress.value.done++
      continue
    }
    try {
      const plan = await post(`/api/agent/plan?itemId=${item.id}`)
      plans[item.id] = plan
    } catch (e) {
      plans[item.id] = { usable: false, reason: '调用失败：' + e.message }
    }
    progress.value.done++
  }
  analyzing.value = false
}

async function applyOne(item) {
  const plan = plans[item.id]
  if (!plan || !plan.tmdbId || applying.value) return
  applying.value = true
  try {
    const q = new URLSearchParams({
      itemId: item.id,
      tmdbId: plan.tmdbId,
      title: plan.title || '',
      year: plan.year || '',
      type: (item.type || 'SHOW').toLowerCase(),
      confidence: plan.confidence ?? 0
    })
    results[item.id] = await post('/api/agent/apply?' + q.toString())
    if (results[item.id].ok) emit('repaired')
  } catch (e) {
    results[item.id] = { ok: false, message: '执行失败：' + e.message }
  } finally {
    applying.value = false
  }
}

async function applyAll() {
  for (const item of usableItems.value) {
    if (!results[item.id]?.ok) {
      await applyOne(item)
    }
  }
}

const usableItems = computed(() =>
  items.value.filter((it) => plans[it.id]?.usable && !results[it.id]?.ok)
)

const doneCount = computed(() => Object.values(results).filter((r) => r?.ok).length)

function percent(v) {
  return Math.round((v || 0) * 100)
}

function confidenceClass(v) {
  if (v >= 0.75) return 'high'
  if (v >= 0.5) return 'mid'
  return 'low'
}

function fmtSize(bytes) {
  if (!bytes) return ''
  const gb = bytes / 1024 / 1024 / 1024
  return gb >= 1 ? gb.toFixed(1) + ' GB' : Math.round(bytes / 1024 / 1024) + ' MB'
}
</script>

<template>
  <section class="agent">
    <header class="agent-head">
      <div>
        <h1 class="agent-title">✨ AI 片库管家</h1>
        <p class="agent-sub">
          AI 会逐个分析认不出来的条目，给出建议；<b>你点确认才会写入</b>，写错了也不会改坏片库。
        </p>
      </div>
      <div class="agent-actions">
        <button class="btn ghost" :disabled="analyzing || !items.length" @click="analyze">
          {{ analyzing ? `分析中 ${progress.done}/${progress.total}` : '开始分析' }}
        </button>
        <button
          class="btn primary"
          :disabled="applying || !usableItems.length"
          @click="applyAll"
        >
          全部修复{{ usableItems.length ? `（${usableItems.length}）` : '' }}
        </button>
      </div>
    </header>

    <p v-if="error" class="agent-error">{{ error }}</p>
    <p v-if="loading" class="agent-empty">加载中…</p>
    <p v-else-if="!items.length" class="agent-empty">
      片库里暂时没有需要修复的条目 👍
    </p>

    <ul v-else class="rows">
      <li v-for="item in items" :key="item.id" class="row" :class="{ done: results[item.id]?.ok }">
        <div class="col-file">
          <p class="file-name" :title="item.fileName">{{ item.fileName || item.title }}</p>
          <p class="file-path" :title="item.path">{{ item.path }}</p>
          <p class="file-meta">
            <span>{{ item.type === 'MOVIE' ? '电影' : '剧集' }}</span>
            <span v-if="item.season">· 第 {{ item.season }} 季</span>
            <span v-if="item.episode">第 {{ item.episode }} 集</span>
            <span v-if="item.fileCount > 1">· 共 {{ item.fileCount }} 个文件</span>
            <span v-if="item.size">· {{ fmtSize(item.size) }}</span>
          </p>
        </div>

        <div class="col-plan">
          <template v-if="results[item.id]?.ok">
            <p class="ok-line">✓ 已修复为《{{ results[item.id].title }}》</p>
            <p class="reason">{{ results[item.id].message }}</p>
          </template>
          <template v-else-if="results[item.id]">
            <p class="fail-line">✗ {{ results[item.id].message }}</p>
          </template>
          <template v-else-if="plans[item.id]">
            <p v-if="plans[item.id].usable" class="suggest">
              《{{ plans[item.id].title }}》
              <span v-if="plans[item.id].year" class="year">{{ plans[item.id].year }}</span>
              <span class="conf" :class="confidenceClass(plans[item.id].confidence)">
                {{ percent(plans[item.id].confidence) }}%
              </span>
            </p>
            <p v-else class="fail-line">没把握：{{ plans[item.id].reason || '没有合适候选' }}</p>
            <p class="reason">{{ plans[item.id].reason }}</p>
          </template>
          <p v-else class="waiting">待分析</p>
        </div>

        <div class="col-ops">
          <button
            v-if="plans[item.id]?.usable && !results[item.id]?.ok"
            class="btn small"
            :disabled="applying"
            @click="applyOne(item)"
          >
            确认修复
          </button>
          <button v-if="results[item.id]?.ok" class="btn small ghost" disabled>已完成</button>
        </div>
      </li>
    </ul>

    <p v-if="doneCount" class="agent-foot">本次已修复 {{ doneCount }} 部</p>
  </section>
</template>

<style scoped>
.agent {
  padding: 6px 0 60px;
}

.agent-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 20px;
  margin-bottom: 22px;
}

.agent-title {
  margin: 0 0 6px;
  font-size: 24px;
  color: var(--text);
}

.agent-sub {
  margin: 0;
  font-size: 13px;
  line-height: 1.7;
  color: var(--muted);
}

.agent-actions {
  display: flex;
  gap: 10px;
  flex: 0 0 auto;
}

.btn {
  height: 38px;
  padding: 0 18px;
  border-radius: 7px;
  border: 1px solid var(--line);
  background: transparent;
  color: var(--text);
  font-size: 13px;
  cursor: pointer;
  white-space: nowrap;
}

.btn:disabled {
  opacity: 0.45;
  cursor: not-allowed;
}

.btn.primary {
  border: none;
  background: var(--accent);
  color: #1a1206;
  font-weight: 700;
}

.btn.small {
  height: 32px;
  padding: 0 14px;
  font-size: 12.5px;
}

.btn.ghost:hover:not(:disabled) {
  border-color: rgba(255, 176, 46, 0.6);
}

.rows {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.row {
  display: grid;
  grid-template-columns: 300px 1fr auto;
  gap: 18px;
  align-items: center;
  padding: 12px 14px;
  border: 1px solid var(--line);
  border-radius: 10px;
  background: rgba(255, 255, 255, 0.02);
}

.row.done {
  border-color: rgba(74, 222, 128, 0.45);
}

.file-name {
  margin: 0 0 3px;
  font-size: 13px;
  color: var(--text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.file-path {
  margin: 0 0 4px;
  font-size: 11px;
  color: #6b7280;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.file-meta {
  margin: 0;
  font-size: 11px;
  color: var(--muted);
  display: flex;
  gap: 5px;
  flex-wrap: wrap;
}

.suggest {
  margin: 0 0 4px;
  font-size: 14px;
  color: var(--text);
}

.year {
  margin-left: 4px;
  font-size: 12px;
  color: var(--muted);
}

.conf {
  margin-left: 8px;
  font-size: 11.5px;
  padding: 1px 7px;
  border-radius: 4px;
}

.conf.high {
  background: rgba(74, 222, 128, 0.16);
  color: #4ade80;
}

.conf.mid {
  background: rgba(255, 176, 46, 0.16);
  color: var(--accent);
}

.conf.low {
  background: rgba(248, 113, 113, 0.16);
  color: #f87171;
}

.reason {
  margin: 0;
  font-size: 11.5px;
  line-height: 1.6;
  color: var(--muted);
}

.ok-line {
  margin: 0 0 3px;
  font-size: 13px;
  color: #4ade80;
}

.fail-line {
  margin: 0 0 3px;
  font-size: 12.5px;
  color: #f87171;
}

.waiting {
  margin: 0;
  font-size: 12px;
  color: #5b6070;
}

.agent-empty,
.agent-error,
.agent-foot {
  font-size: 13px;
  color: var(--muted);
}

.agent-error {
  color: #f87171;
}

@media (max-width: 1100px) {
  .row {
    grid-template-columns: 1fr;
  }
}
</style>