<!-- 체크박스 — 프로토타입 .chk: 22×22 radius 6, on = primary + 흰 체크 (NFR-04) -->
<script setup>
import Icon from '@/components/common/Icon.vue'
defineProps({ on: { type: Boolean, default: false } })
</script>

<template>
  <span class="chk" :class="{ on }"><Icon name="check" /></span>
</template>
