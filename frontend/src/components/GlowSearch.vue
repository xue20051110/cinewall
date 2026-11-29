<!--
From Uiverse.io by Lakshay-art - https://uiverse.io/Lakshay-art/curvy-earwig-22
MIT License, Copyright (c) Lakshay-art (Lakshay Gupta)
-->
<script setup>
defineProps({
  placeholder: { type: String, default: 'Search...' }
})

const model = defineModel({ type: String, default: '' })
</script>

<template>
  <div class="gs-poda">
    <div class="gs-glow"></div>
    <div class="gs-dark-border"></div>
    <div class="gs-dark-border"></div>
    <div class="gs-dark-border"></div>

    <div class="gs-white"></div>

    <div class="gs-border"></div>

    <div class="gs-main">
      <input v-model="model" class="gs-input" type="text" :placeholder="placeholder" />
      <div class="gs-input-mask"></div>
      <div class="gs-pink-mask"></div>
      <div class="gs-search-icon">
        <svg
          xmlns="http://www.w3.org/2000/svg"
          width="24"
          viewBox="0 0 24 24"
          stroke-width="2"
          stroke-linejoin="round"
          stroke-linecap="round"
          height="24"
          fill="none"
        >
          <circle stroke="url(#gs-search)" r="8" cy="11" cx="11"></circle>
          <line stroke="url(#gs-search-line)" y2="16.65" y1="22" x2="16.65" x1="22"></line>
          <defs>
            <linearGradient gradientTransform="rotate(50)" id="gs-search">
              <stop stop-color="#f8e7f8" offset="0%"></stop>
              <stop stop-color="#b6a9b7" offset="50%"></stop>
            </linearGradient>
            <linearGradient id="gs-search-line">
              <stop stop-color="#b6a9b7" offset="0%"></stop>
              <stop stop-color="#837484" offset="50%"></stop>
            </linearGradient>
          </defs>
        </svg>
      </div>
    </div>
  </div>
</template>

<style scoped>
.gs-poda {
  position: relative;
  display: flex;
  align-items: center;
  justify-content: center;
  width: 314px;
  height: 56px;
  /* 让 z-index:-1 的光晕层留在组件自己的层叠上下文里 */
  isolation: isolate;
}

.gs-white,
.gs-border,
.gs-dark-border,
.gs-glow {
  position: absolute;
  inset: 0;
  margin: auto;
  width: 100%;
  height: 100%;
  max-width: 314px;
  max-height: 70px;
  overflow: hidden;
  z-index: -1;
  border-radius: 12px;
  filter: blur(3px);
}

.gs-input {
  background-color: #010201;
  border: none;
  width: 301px;
  height: 56px;
  border-radius: 10px;
  color: white;
  padding-left: 59px;
  padding-right: 20px;
  font-size: 18px;
}

.gs-input::placeholder {
  color: #c0b9c0;
}

.gs-input:focus {
  outline: none;
}

.gs-main {
  position: relative;
}

.gs-main:focus-within > .gs-input-mask {
  display: none;
}

.gs-input-mask {
  pointer-events: none;
  width: 100px;
  height: 20px;
  position: absolute;
  background: linear-gradient(90deg, transparent, black);
  top: 18px;
  left: 70px;
}

.gs-pink-mask {
  pointer-events: none;
  width: 30px;
  height: 20px;
  position: absolute;
  background: #cf30aa;
  top: 10px;
  left: 5px;
  filter: blur(20px);
  opacity: 0.8;
}

.gs-white {
  max-height: 63px;
  max-width: 307px;
  border-radius: 10px;
  filter: blur(2px);
}

.gs-white::before {
  content: "";
  z-index: -2;
  text-align: center;
  top: 50%;
  left: 50%;
  transform: translate(-50%, -50%) rotate(83deg);
  position: absolute;
  width: 600px;
  height: 600px;
  background-repeat: no-repeat;
  background-position: 0 0;
  filter: brightness(1.4);
  background-image: conic-gradient(
    rgba(0, 0, 0, 0) 0%,
    #a099d8,
    rgba(0, 0, 0, 0) 8%,
    rgba(0, 0, 0, 0) 50%,
    #dfa2da,
    rgba(0, 0, 0, 0) 58%
  );
  transition: all 2s;
}

.gs-border {
  max-height: 59px;
  max-width: 303px;
  border-radius: 11px;
  filter: blur(0.5px);
}

.gs-border::before {
  content: "";
  z-index: -2;
  text-align: center;
  top: 50%;
  left: 50%;
  transform: translate(-50%, -50%) rotate(70deg);
  position: absolute;
  width: 600px;
  height: 600px;
  filter: brightness(1.3);
  background-repeat: no-repeat;
  background-position: 0 0;
  background-image: conic-gradient(#1c191c, #402fb5 5%, #1c191c 14%, #1c191c 50%, #cf30aa 60%, #1c191c 64%);
  transition: all 2s;
}

.gs-dark-border {
  max-height: 65px;
  max-width: 312px;
}

.gs-dark-border::before {
  content: "";
  z-index: -2;
  text-align: center;
  top: 50%;
  left: 50%;
  transform: translate(-50%, -50%) rotate(82deg);
  position: absolute;
  width: 600px;
  height: 600px;
  background-repeat: no-repeat;
  background-position: 0 0;
  background-image: conic-gradient(
    rgba(0, 0, 0, 0),
    #18116a,
    rgba(0, 0, 0, 0) 10%,
    rgba(0, 0, 0, 0) 50%,
    #6e1b60,
    rgba(0, 0, 0, 0) 60%
  );
  transition: all 2s;
}

.gs-glow {
  overflow: hidden;
  filter: blur(30px);
  opacity: 0.4;
  max-height: 130px;
  max-width: 354px;
}

.gs-glow::before {
  content: "";
  z-index: -2;
  text-align: center;
  top: 50%;
  left: 50%;
  transform: translate(-50%, -50%) rotate(60deg);
  position: absolute;
  width: 999px;
  height: 999px;
  background-repeat: no-repeat;
  background-position: 0 0;
  background-image: conic-gradient(#000, #402fb5 5%, #000 38%, #000 50%, #cf30aa 60%, #000 87%);
  transition: all 2s;
}

.gs-search-icon {
  position: absolute;
  left: 20px;
  top: 15px;
}
</style>