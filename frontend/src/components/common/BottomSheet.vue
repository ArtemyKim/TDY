<!-- 바텀 시트 — 프로토타입 .sheet: radius 24 24 0 0, max-height 70%, 핸들 40×4 (NFR-04) -->
<script setup>
defineProps({ gap: { type: Number, default: 14 }, sheetStyle: { type: String, default: '' } })
</script>

<template>
  <div class="sheet" :style="`gap:${gap}px;${sheetStyle}`">
    <span class="handle"></span>
    <slot />
  </div>
</template>
