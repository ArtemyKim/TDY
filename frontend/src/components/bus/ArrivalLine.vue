<!-- 도착 문구 — API.md §3 표시 규칙 "3분 후 도착 (2정거장 전 · 장릉입구)", 60초 미만 "곧 도착" (FR-04) -->
<script setup>
import { computed } from 'vue'
import { etaText, whereText, isArriving, noArrivalText } from '@/utils/format'
const props = defineProps({ arrival: { type: Object, default: null }, short: { type: Boolean, default: false } })
const text = computed(() => {
  const a = props.arrival
  if (!isArriving(a)) return noArrivalText(a) // null 또는 status NO_BUS · DEPOT · NO_INFO · CALL_FAILED
  const eta = etaText(a.arrivalSec)
  const head = eta === '곧 도착' ? '곧 도착' : `${eta} 후 도착`
  return props.short ? head : `${head} (${whereText(a)})`
})
</script>

<template>
  <span class="num">{{ text }}</span>
</template>
