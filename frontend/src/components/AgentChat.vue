<script setup>
import { nextTick, ref } from 'vue'

const emit = defineEmits(['open'])

const input = ref('')
const sending = ref(false)
const messages = ref([])
const scroller = ref(null)

const examples = [
  '找几部 8 分以上的科幻片',
  '像《盗火线》那种警匪片',
  '片库里一共有多少部电影？',
  '我上次看到哪了'
]

async function send(text) {
  const message = (text ?? input.value).trim()
  if (!message || sending.value) return
  input.value = ''
  messages.value.push({ role: 'user', text: message })
  sending.value = true
  scrollToBottom()
  try {
    const res = await fetch('/api/agent/chat', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ message })
    })
    const body = await res.json()
    messages.value.push({
      role: 'ai',
      mode: body.mode,
      text: body.answer,
      items: body.items || []
    })
  } catch (e) {
    messages.value.push({ role: 'ai', text: '请求失败：' + e.message, items: [] })
  } finally {
    sending.value = false
    scrollToBottom()
  }
}

function scrollToBottom() {
  nextTick(() => {
    if (scroller.value) {
      scroller.value.scrollTop = scroller.value.scrollHeight
    }
  })
}
</script>

<template>
  <section class="chat">
    <header class="chat-head">
      <h1 class="chat-title">🔍 AI 找剧</h1>
      <p class="chat-sub">
        从你自己的片库里找 —— 可以描述想看什么，也可以问片库的问题（AI 只读工具查到的真实数据）
      </p>
    </header>

    <div ref="scroller" class="chat-body">
      <div v-if="!messages.length" class="chat-hello">
        <p>试试这样问：</p>
        <button v-for="e in examples" :key="e" class="example" @click="send(e)">{{ e }}</button>
      </div>

      <div v-for="(m, i) in messages" :key="i" class="msg" :class="m.role">
        <p class="bubble">{{ m.text }}</p>

        <div v-if="m.items && m.items.length" class="hits">
          <button
            v-for="item in m.items"
            :key="item.id"
            class="hit"
            @click="emit('open', { id: item.id })"
          >
            <span class="hit-poster">
              <img v-if="item.posterUrl" :src="item.posterUrl" :alt="item.title" loading="lazy" />
            </span>
            <span class="hit-info">
              <span class="hit-title">{{ item.title }}</span>
              <span class="hit-meta">
                <span v-if="item.year">{{ item.year }}</span>
                <span v-if="item.rating">· ★ {{ item.rating }}</span>
                <span v-if="item.type === 'MOVIE'">· 电影</span>
              </span>
              <span v-if="item.reason" class="hit-reason">{{ item.reason }}</span>
            </span>
          </button>
        </div>
      </div>

      <p v-if="sending" class="thinking">AI 正在翻你的片库…</p>
    </div>

    <div class="chat-input">
      <input
        v-model="input"
        type="text"
        placeholder="想看点什么样的？或者问片库的问题…"
        :disabled="sending"
        @keyup.enter="send()"
      />
      <button class="send" :disabled="sending || !input.trim()" @click="send()">发送</button>
    </div>
  </section>
</template>

<style scoped>
.chat {
  display: flex;
  flex-direction: column;
  height: calc(100vh - 60px - 40px);
  padding-top: 6px;
}

.chat-head {
  flex: 0 0 auto;
  margin-bottom: 14px;
}

.chat-title {
  margin: 0 0 6px;
  font-size: 24px;
  color: var(--text);
}

.chat-sub {
  margin: 0;
  font-size: 13px;
  color: var(--muted);
}

.chat-body {
  flex: 1;
  overflow-y: auto;
  padding: 6px 4px 16px;
  scrollbar-width: thin;
}

.chat-hello p {
  font-size: 13px;
  color: var(--muted);
  margin: 8px 0 10px;
}

.example {
  display: block;
  margin-bottom: 8px;
  padding: 8px 14px;
  border-radius: 18px;
  border: 1px solid var(--line);
  background: rgba(255, 255, 255, 0.03);
  color: var(--text);
  font-size: 13px;
  cursor: pointer;
}

.example:hover {
  border-color: rgba(255, 176, 46, 0.6);
}

.msg {
  margin-bottom: 18px;
  display: flex;
  flex-direction: column;
}

.msg.user {
  align-items: flex-end;
}

.msg.ai {
  align-items: flex-start;
}

.bubble {
  max-width: 70%;
  margin: 0 0 10px;
  padding: 10px 14px;
  border-radius: 12px;
  font-size: 13.5px;
  line-height: 1.75;
  white-space: pre-wrap;
}

.msg.user .bubble {
  background: var(--accent);
  color: #1a1206;
  border-bottom-right-radius: 4px;
}

.msg.ai .bubble {
  background: rgba(255, 255, 255, 0.06);
  color: var(--text);
  border-bottom-left-radius: 4px;
}

.hits {
  display: flex;
  gap: 12px;
  flex-wrap: wrap;
  max-width: 100%;
}

.hit {
  display: flex;
  gap: 10px;
  width: 270px;
  padding: 8px;
  border-radius: 10px;
  border: 1px solid var(--line);
  background: rgba(255, 255, 255, 0.02);
  text-align: left;
  cursor: pointer;
  transition: border-color 0.18s, transform 0.18s;
}

.hit:hover {
  border-color: rgba(255, 176, 46, 0.7);
  transform: translateY(-2px);
}

.hit-poster {
  flex: 0 0 54px;
  height: 78px;
  border-radius: 6px;
  overflow: hidden;
  background: #191722;
}

.hit-poster img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.hit-info {
  display: flex;
  flex-direction: column;
  gap: 3px;
  min-width: 0;
}

.hit-title {
  font-size: 13px;
  color: var(--text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.hit-meta {
  font-size: 11.5px;
  color: var(--muted);
}

.hit-reason {
  font-size: 11.5px;
  line-height: 1.5;
  color: #9aa0ad;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.thinking {
  margin: 4px 0 0;
  font-size: 12.5px;
  color: var(--muted);
}

.chat-input {
  flex: 0 0 auto;
  display: flex;
  gap: 10px;
  padding: 12px 0 4px;
  border-top: 1px solid var(--line);
}

.chat-input input {
  flex: 1;
  height: 42px;
  padding: 0 14px;
  border-radius: 10px;
  border: 1px solid var(--line);
  background: rgba(255, 255, 255, 0.04);
  color: var(--text);
  font-size: 13.5px;
  outline: none;
}

.chat-input input:focus {
  border-color: rgba(255, 176, 46, 0.6);
}

.send {
  height: 42px;
  padding: 0 22px;
  border-radius: 10px;
  border: none;
  background: var(--accent);
  color: #1a1206;
  font-size: 13.5px;
  font-weight: 700;
  cursor: pointer;
}

.send:disabled {
  opacity: 0.45;
  cursor: not-allowed;
}

@media (max-width: 900px) {
  .bubble {
    max-width: 90%;
  }
  .hit {
    width: 100%;
  }
}
</style>