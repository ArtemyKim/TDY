<!-- 카드 — 프로토타입 .card: radius 18, padding 14 16, shadow-card. 누를 수 있으면 button 으로 (NFR-04) -->
<script setup>
defineProps({
  clickable: { type: Boolean, default: false },
  cardStyle: { type: String, default: '' },
})
defineEmits(['click'])
</script>

<template>
  <button v-if="clickable" type="button" class="card" :style="cardStyle" @click="$emit('click')"><slot /></button>
  <div v-else class="card" :style="cardStyle"><slot /></div>
</template>
