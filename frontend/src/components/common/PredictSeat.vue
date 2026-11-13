<!-- 예측 좌석 표시 — 프로토타입 .pred: accent-soft 배경, b 18px/800, "예측 n석" (FR-05) -->
<script setup>
defineProps({ seat: { type: Number, default: null }, label: { type: String, default: '예측' } })
</script>

<template>
  <span class="pred"><small>{{ label }}</small><b class="num">{{ seat ?? '-' }}</b><small>석</small></span>
</template>
