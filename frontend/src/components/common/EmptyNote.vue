<!-- 빈 상태 안내 — 프로토타입의 가운데 회색 문구(padding 40, 14px sub) (NFR-04) -->
<script setup>
defineProps({ padding: { type: String, default: '40px 20px' }, size: { type: Number, default: 14 } })
</script>

<template>
  <div :style="`padding:${padding};text-align:center;font-size:${size}px;color:var(--sub);line-height:1.6`"><slot /></div>
</template>
