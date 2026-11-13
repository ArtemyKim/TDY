<!-- 알약 라벨 — 프로토타입 .pill: padding 4 9, radius 999, 11px/700. 점(dot) 색을 주면 앞에 6px 원 (NFR-04) -->
<script setup>
defineProps({
  bg: { type: String, default: 'var(--surf2)' },
  color: { type: String, default: 'var(--navy)' },
  dot: { type: String, default: '' },
  pillStyle: { type: String, default: '' },
})
</script>

<template>
  <span class="pill" :style="`background:${bg};color:${color};${pillStyle}`">
    <span v-if="dot" class="dot6" :style="`background:${dot}`"></span>
    <slot />
  </span>
</template>
