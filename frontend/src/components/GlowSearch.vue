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
      <div class="gs-filter-border"></div>
      <div class="gs-filter-icon">
        <svg preserveAspectRatio="none" height="27" width="27" viewBox="4.8 4.56 14.832 15.408" fill="none">
          <path
            d="M8.16 6.65002H15.83C16.47 6.65002 16.99 7.17002 16.99 7.81002V9.09002C16.99 9.56002 16.7 10.14 16.41 10.43L13.91 12.64C13.56 12.93 13.33 13.51 13.33 13.98V16.48C13.33 16.83 13.1 17.29 12.81 17.47L12 17.98C11.24 18.45 10.2 17.92 10.2 16.99V13.91C10.2 13.5 9.97 12.98 9.73 12.69L7.52 10.36C7.23 10.08 7 9.55002 7 9.20002V7.87002C7 7.17002 7.52 6.65002 8.16 6.65002Z"
            stroke="#d6d6e6"
            stroke-width="1"
            stroke-miterlimit="10"
            stroke-linecap="round"
            stroke-linejoin="round"
          ></path>
        </svg>
      </div>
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
  padding-inline: 59px;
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
  transition: all 2s;
}

.gs-main:hover > .gs-pink-mask {
  opacity: 0;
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

.gs-poda:hover > .gs-dark-border::before {
  transform: translate(-50%, -50%) rotate(-98deg);
}

.gs-poda:hover > .gs-glow::before {
  transform: translate(-50%, -50%) rotate(-120deg);
}

.gs-poda:hover > .gs-white::before {
  transform: translate(-50%, -50%) rotate(-97deg);
}

.gs-poda:hover > .gs-border::before {
  transform: translate(-50%, -50%) rotate(-110deg);
}

.gs-poda:focus-within > .gs-dark-border::before {
  transform: translate(-50%, -50%) rotate(442deg);
  transition: all 4s;
}

.gs-poda:focus-within > .gs-glow::before {
  transform: translate(-50%, -50%) rotate(420deg);
  transition: all 4s;
}

.gs-poda:focus-within > .gs-white::before {
  transform: translate(-50%, -50%) rotate(443deg);
  transition: all 4s;
}

.gs-poda:focus-within > .gs-border::before {
  transform: translate(-50%, -50%) rotate(430deg);
  transition: all 4s;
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

@keyframes gs-rotate {
  100% {
    transform: translate(-50%, -50%) rotate(450deg);
  }
}

.gs-filter-icon {
  position: absolute;
  top: 8px;
  right: 8px;
  display: flex;
  align-items: center;
  justify-content: center;
  z-index: 2;
  max-height: 40px;
  max-width: 38px;
  height: 100%;
  width: 100%;
  isolation: isolate;
  overflow: hidden;
  border-radius: 10px;
  background: linear-gradient(180deg, #161329, black, #1d1b4b);
  border: 1px solid transparent;
}

.gs-filter-border {
  height: 42px;
  width: 40px;
  position: absolute;
  overflow: hidden;
  top: 7px;
  right: 7px;
  border-radius: 10px;
}

.gs-filter-border::before {
  content: "";
  text-align: center;
  top: 50%;
  left: 50%;
  transform: translate(-50%, -50%) rotate(90deg);
  position: absolute;
  width: 600px;
  height: 600px;
  background-repeat: no-repeat;
  background-position: 0 0;
  filter: brightness(1.35);
  background-image: conic-gradient(
    rgba(0, 0, 0, 0),
    #3d3a4f,
    rgba(0, 0, 0, 0) 50%,
    rgba(0, 0, 0, 0) 50%,
    #3d3a4f,
    rgba(0, 0, 0, 0) 100%
  );
  animation: gs-rotate 4s linear infinite;
}

.gs-search-icon {
  position: absolute;
  left: 20px;
  top: 15px;
}
</style>