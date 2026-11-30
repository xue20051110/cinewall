<script setup>
import { computed, onMounted, ref } from 'vue'

const props = defineProps({
  unmatched: { type: Number, default: 0 }
})
const emit = defineEmits(['close', 'saved', 'refresh'])

const PRESETS = [
  { id: 'deepseek', name: 'DeepSeek', baseUrl: 'https://api.deepseek.com', model: 'deepseek-chat',
    hint: '便宜，中文好', signup: 'https://platform.deepseek.com' },
  { id: 'glm', name: '智谱 GLM', baseUrl: 'https://open.bigmodel.cn/api/paas/v4', model: 'glm-4-flash',
    hint: '有免费模型', signup: 'https://open.bigmodel.cn' },
  { id: 'qwen', name: '通义千问', baseUrl: 'https://dashscope.aliyuncs.com/compatible-mode/v1', model: 'qwen-plus',
    hint: '有免费额度', signup: 'https://bailian.console.aliyun.com' },
  { id: 'ollama', name: 'Ollama 本地', baseUrl: 'http://localhost:11434', model: 'qwen2.5:1.5b',
    hint: '离线，不花钱', signup: 'https://ollama.com' },
  { id: 'custom', name: '自定义', baseUrl: '', model: '', hint: '任何 OpenAI 兼容服务', signup: '' }
]

const loading = ref(true)
const current = ref({ configured: false })
const preset = ref('deepseek')
const form = ref({ baseUrl: PRESETS[0].baseUrl, model: PRESETS[0].model, apiKey: '' })
const testing = ref(false)
const testResult = ref(null)
const saving = ref(false)
const error = ref('')
const showKey = ref(false)
const rematching = ref(false)
const rematchResult = ref(null)

const activePreset = computed(() => PRESETS.find((p) => p.id === preset.value) || PRESETS[0])

onMounted(load)

async function load() {
  try {
    current.value = await (await fetch('/api/ai/settings')).json()
    if (current.value.configured && current.value.source === 'db') {
      preset.value = 'custom'
      form.value.baseUrl = current.value.baseUrl || ''
      form.value.model = current.value.model || ''
    }
  } catch (e) {
    error.value = '无法读取配置'
  } finally {
    loading.value = false
  }
}

function choosePreset(p) {
  preset.value = p.id
  testResult.value = null
  error.value = ''
  if (p.id !== 'custom') {
    form.value.baseUrl = p.baseUrl
    form.value.model = p.model
  }
}

async function test() {
  testing.value = true
  testResult.value = null
  error.value = ''
  try {
    const res = await fetch('/api/ai/test', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ provider: preset.value, ...form.value })
    })
    testResult.value = await res.json()
  } catch (e) {
    testResult.value = { ok: false, message: '请求失败：' + e.message }
  } finally {
    testing.value = false
  }
}

async function save() {
  saving.value = true
  error.value = ''
  try {
    const res = await fetch('/api/ai/settings', {
      method: 'PUT',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ provider: preset.value, ...form.value })
    })
    if (!res.ok) {
      const body = await res.json().catch(() => ({}))
      throw new Error(body.message || '保存失败')
    }
    current.value = await res.json()
    form.value.apiKey = ''
    emit('saved')
  } catch (e) {
    error.value = e.message
  } finally {
    saving.value = false
  }
}

async function rematch() {
  rematching.value = true
  rematchResult.value = null
  error.value = ''
  try {
    const res = await fetch('/api/library/rematch', { method: 'POST' })
    if (!res.ok) throw new Error('重新识别失败')
    rematchResult.value = await res.json()
    emit('refresh')
  } catch (e) {
    error.value = e.message
  } finally {
    rematching.value = false
  }
}

async function clear() {
  await fetch('/api/ai/settings', { method: 'DELETE' })
  current.value = { configured: false }
  form.value.apiKey = ''
  testResult.value = null
  emit('saved')
}
</script>

<template>
  <div class="modal" @click.self="emit('close')">
    <div class="sheet">
      <button class="close" @click="emit('close')">×</button>

      <h2>AI 识别</h2>
      <p class="lead">
        还有 <strong>{{ unmatched }}</strong> 部影片没识别出来。文件名被改乱了（比如「P 瑞R和R蒂」），
        规则认不出来；接一个大模型可以还原片名，再去 TMDB 找海报。
      </p>
      <ul class="facts">
        <li>只在识别失败时调用，正常的片子不花钱</li>
        <li>Key 加密存在你这台电脑上，不会上传</li>
        <li>不配也能用，只是这些片子没有海报</li>
      </ul>

      <div v-if="loading" class="hint">读取配置中…</div>

      <template v-else>
        <div v-if="current.configured" class="configured">
          <span class="dot"></span>
          已配置：{{ current.source === 'env' ? '来自环境变量' : current.model }}
          <code v-if="current.maskedKey">{{ current.maskedKey }}</code>
          <button class="link" @click="clear">清除</button>
        </div>

        <div v-if="current.configured" class="rematch-box">
          <button class="primary wide" :disabled="rematching" @click="rematch">
            {{ rematching ? '识别中，请稍候…' : `用 AI 重新识别这 ${unmatched} 部` }}
          </button>
          <p v-if="rematchResult" class="test ok">
            ✓ 处理 {{ rematchResult.processed }} 部，新识别 {{ rematchResult.matched }} 部
          </p>
        </div>

        <div class="presets">
          <button
            v-for="p in PRESETS"
            :key="p.id"
            class="preset"
            :class="{ active: preset === p.id }"
            @click="choosePreset(p)"
          >
            <strong>{{ p.name }}</strong>
            <span>{{ p.hint }}</span>
          </button>
        </div>

        <div class="field">
          <label>Base URL</label>
          <input v-model="form.baseUrl" placeholder="https://api.deepseek.com" />
        </div>
        <div class="field">
          <label>模型</label>
          <input v-model="form.model" placeholder="deepseek-chat" />
        </div>
        <div class="field">
          <label>
            API Key
            <a v-if="activePreset.signup" :href="activePreset.signup" target="_blank" rel="noreferrer">去申请 →</a>
          </label>
          <div class="key-row">
            <input v-model="form.apiKey" :type="showKey ? 'text' : 'password'" placeholder="sk-..." />
            <button class="eye" @click="showKey = !showKey">{{ showKey ? '隐藏' : '显示' }}</button>
          </div>
        </div>

        <p v-if="error" class="error">{{ error }}</p>
        <p v-if="testResult" class="test" :class="{ ok: testResult.ok }">
          {{ testResult.ok ? '✓ ' : '✗ ' }}{{ testResult.message }}（{{ testResult.latencyMs }}ms）
        </p>

        <div class="actions">
          <button class="ghost" :disabled="testing" @click="test">
            {{ testing ? '测试中…' : '测试连接' }}
          </button>
          <button class="primary" :disabled="saving" @click="save">
            {{ saving ? '保存中…' : '保存' }}
          </button>
        </div>
        <p class="tip">保存后需要重新扫描一次，才会用 AI 重新识别这些影片。</p>
      </template>
    </div>
  </div>
</template>

<style scoped>
.modal {
  position: fixed;
  inset: 0;
  z-index: 60;
  background: rgba(0, 0, 0, 0.72);
  backdrop-filter: blur(6px);
  display: flex;
  align-items: flex-start;
  justify-content: center;
  padding: 60px 20px;
  overflow-y: auto;
}

.sheet {
  position: relative;
  width: min(560px, 100%);
  background: #15111f;
  border: 1px solid rgba(255, 255, 255, 0.08);
  border-radius: 18px;
  padding: 26px;
  box-shadow: 0 30px 80px rgba(0, 0, 0, 0.6);
}

.close {
  position: absolute;
  top: 12px;
  right: 14px;
  width: 32px;
  height: 32px;
  border: none;
  border-radius: 50%;
  background: rgba(255, 255, 255, 0.08);
  color: #f2f3f5;
  font-size: 20px;
  cursor: pointer;
}

h2 {
  margin: 0 0 8px;
  font-size: 20px;
}

.lead {
  margin: 0 0 12px;
  font-size: 13.5px;
  line-height: 1.7;
  color: #c9ccd6;
}

.facts {
  margin: 0 0 18px;
  padding-left: 18px;
  font-size: 12.5px;
  color: #8b90a0;
  line-height: 1.8;
}

.configured {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 14px;
  padding: 10px 12px;
  border-radius: 10px;
  background: rgba(74, 222, 128, 0.08);
  border: 1px solid rgba(74, 222, 128, 0.25);
  font-size: 13px;
  color: #bbf7d0;
}

.dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: #4ade80;
}

.configured code {
  background: rgba(255, 255, 255, 0.1);
  padding: 1px 6px;
  border-radius: 5px;
  font-size: 12px;
}

.link {
  margin-left: auto;
  border: none;
  background: none;
  color: #8b90a0;
  font-size: 12px;
  cursor: pointer;
  text-decoration: underline;
}

.presets {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(100px, 1fr));
  gap: 8px;
  margin-bottom: 16px;
}

.preset {
  display: flex;
  flex-direction: column;
  gap: 2px;
  padding: 10px;
  border-radius: 10px;
  border: 1px solid rgba(255, 255, 255, 0.1);
  background: rgba(255, 255, 255, 0.03);
  color: #e5e7eb;
  font-size: 12px;
  cursor: pointer;
  text-align: left;
}

.preset strong {
  font-size: 13px;
}

.preset span {
  color: #8b90a0;
  font-size: 11px;
}

.preset.active {
  border-color: rgba(255, 176, 46, 0.7);
  background: rgba(255, 176, 46, 0.1);
}

.field {
  margin-bottom: 12px;
}

.field label {
  display: flex;
  justify-content: space-between;
  margin-bottom: 6px;
  font-size: 12px;
  color: #9ca3af;
}

.field label a {
  color: #ffb02e;
  text-decoration: none;
}

.field input {
  width: 100%;
  height: 38px;
  padding: 0 12px;
  border-radius: 9px;
  border: 1px solid rgba(255, 255, 255, 0.12);
  background: rgba(255, 255, 255, 0.04);
  color: #f2f3f5;
  font-size: 13px;
  outline: none;
}

.field input:focus {
  border-color: rgba(255, 176, 46, 0.6);
}

.key-row {
  display: flex;
  gap: 8px;
}

.eye {
  flex: 0 0 62px;
  border-radius: 9px;
  border: 1px solid rgba(255, 255, 255, 0.12);
  background: transparent;
  color: #9ca3af;
  font-size: 12px;
  cursor: pointer;
}

.error {
  color: #fca5a5;
  font-size: 12.5px;
}

.test {
  color: #fca5a5;
  font-size: 12.5px;
}

.test.ok {
  color: #86efac;
}

.actions {
  display: flex;
  gap: 10px;
  margin-top: 16px;
}

.ghost,
.primary {
  height: 38px;
  padding: 0 18px;
  border-radius: 10px;
  font-size: 13px;
  font-weight: 600;
  cursor: pointer;
}

.ghost {
  border: 1px solid rgba(255, 255, 255, 0.14);
  background: transparent;
  color: #e5e7eb;
}

.primary {
  border: none;
  background: linear-gradient(135deg, #ffb02e, #ff8a3d);
  color: #1a1206;
}

.tip {
  margin: 12px 0 0;
  font-size: 11.5px;
  color: #6b7280;
}

.hint {
  color: #8b90a0;
  font-size: 13px;
}

.rematch-box {
  margin: 0 0 16px;
}

.primary.wide {
  width: 100%;
  height: 42px;
  font-size: 13.5px;
}
</style>