<!-- 지도 위 플로팅 버튼 — 프로토타입 .floatbtn: 48×48 radius 14, shadow-float (FR-01) -->
<script setup>
defineProps({ label: { type: String, default: '' }, btnStyle: { type: String, default: '' } })
defineEmits(['click'])
</script>

<template>
  <button type="button" class="floatbtn" :aria-label="label" :title="label" :style="btnStyle" @click="$emit('click')"><slot /></button>
</template>
