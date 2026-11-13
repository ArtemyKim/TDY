<!-- 요일 미니 칩 — 프로토타입 .daymini: 22 원형, on = primary, 루틴 off 면 line 색 (FR-06) -->
<script setup>
import { computed } from 'vue'
import { DAY_LABELS, daysToFlags } from '@/utils/format'
const props = defineProps({ days: { type: Array, default: () => [] }, enabled: { type: Boolean, default: true } })
const flags = computed(() => daysToFlags(props.days))
</script>

<template>
  <span style="display:flex;gap:4px">
    <span v-for="(d, i) in DAY_LABELS" :key="d" class="daymini" :class="{ on: flags[i], off: !enabled }">{{ d }}</span>
  </span>
</template>
