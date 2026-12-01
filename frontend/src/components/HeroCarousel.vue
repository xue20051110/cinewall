<script setup>
import { onBeforeUnmount, onMounted, ref } from 'vue'

defineProps({
  items: { type: Array, default: () => [] }
})

const emit = defineEmits(['open'])

const track = ref(null)
const paused = ref(false)
let timer = null

const GAP = 16

function step() {
  const el = track.value
  if (!el || paused.value || el.scrollWidth <= el.clientWidth) {
    return
  }
  const card = el.querySelector('.hero-card')
  const delta = card ? card.offsetWidth + GAP : 320
  const max = el.scrollWidth - el.clientWidth
  if (el.scrollLeft >= max - 8) {
    el.scrollTo({ left: 0, behavior: 'smooth' })
  } else {
    el.scrollBy({ left: delta, behavior: 'smooth' })
  }
}

onMounted(() => {
  timer = setInterval(step, 2200)
  // 必须手动注册并声明 passive:false，否则 Chrome 会把 wheel 当被动监听，preventDefault 无效
  track.value?.addEventListener('wheel', onWheel, { passive: false })
})

onBeforeUnmount(() => {
  clearInterval(timer)
  track.value?.removeEventListener('wheel', onWheel)
})

/** 鼠标滚轮在横幅上时，横向滚动而不是滚动页面 */
function onWheel(event) {
  const el = track.value
  if (!el || el.scrollWidth <= el.clientWidth) return
  event.preventDefault()
  // deltaMode=1 时单位是"行"，要换算成像素
  const delta = event.deltaMode === 1 ? event.deltaY * 16 : event.deltaY
  el.scrollLeft += delta
}
</script>

<template>
  <section class="hero" @mouseenter="paused = true" @mouseleave="paused = false">
    <div ref="track" class="hero-track">
      <article
        v-for="item in items"
        :key="item.id"
        class="hero-card"
        @click="emit('open', item)"
      >
        <img :src="item.backdropUrl || item.posterUrl" :alt="item.title" loading="lazy" />
        <div class="hero-shade"></div>
        <div class="hero-info">
          <h2>{{ item.title }}</h2>
          <p>
            <span v-if="item.year">{{ item.year }}</span>
            <span v-if="item.rating"> · ★ {{ item.rating.toFixed(1) }}</span>
            <span v-if="item.type === 'SHOW'"> · {{ item.subtitle }}</span>
          </p>
        </div>
      </article>
    </div>
  </section>
</template>

<style scoped>
.hero {
  margin-bottom: 32px;
}

.hero-track {
  display: flex;
  gap: 16px;
  overflow-x: auto;
  /* 不用 scroll-snap：它会在滚轮滚动后把位置吸回去，表现就是"滚不动" */
  scrollbar-width: none;
  padding-bottom: 4px;
}

.hero-track::-webkit-scrollbar {
  display: none;
}

.hero-card {
  position: relative;
  flex: 0 0 36%;
  aspect-ratio: 16 / 9;
  border-radius: 14px;
  overflow: hidden;
  cursor: pointer;
  scroll-snap-align: start;
  background: #101018;
  border: 1px solid var(--line);
  transition: transform 0.28s ease, border-color 0.28s ease;
}

.hero-card:hover {
  transform: translateY(-3px);
  border-color: rgba(255, 255, 255, 0.28);
}

.hero-card img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}

.hero-shade {
  position: absolute;
  inset: 0;
  background: linear-gradient(180deg, rgba(0, 0, 0, 0) 32%, rgba(0, 0, 0, 0.45) 68%, rgba(0, 0, 0, 0.9) 100%);
}

.hero-info {
  position: absolute;
  left: 18px;
  right: 18px;
  bottom: 14px;
}

.hero-info h2 {
  margin: 0;
  font-size: 17px;
  font-weight: 700;
  /* 标题始终压在图片上，浅色主题下也必须是白色 */
  color: #fff;
  text-shadow: 0 2px 10px rgba(0, 0, 0, 0.65);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.hero-info p {
  margin: 4px 0 0;
  font-size: 12px;
  color: rgba(255, 255, 255, 0.75);
}

@media (max-width: 680px) {
  .hero {
    margin-bottom: 22px;
  }

  .hero-card {
    flex-basis: 78%;
  }
}
</style>