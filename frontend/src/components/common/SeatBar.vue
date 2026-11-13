<!-- 좌석 막대 — 정원(기본 45) 기준 navy(현재) 위에 accent(예측) 겹침 (DESIGN.md §2, FR-05) -->
<script setup>
import { computed } from 'vue'
const props = defineProps({ now: { type: Number, default: 0 }, pred: { type: Number, default: 0 }, capacity: { type: Number, default: 45 } })
const pct = (v) => Math.max(0, Math.min(100, Math.round(((v || 0) / (props.capacity || 45)) * 100)))
const nowPct = computed(() => pct(props.now))
const predPct = computed(() => pct(props.pred))
</script>

<template>
  <span class="bar">
    <span class="fill now" :style="`width:${nowPct}%`"></span>
    <span class="fill pred" :style="`width:${predPct}%`"></span>
  </span>
</template>

<style scoped>
.bar { flex: 1; height: 8px; border-radius: 4px; background: var(--surf); position: relative; overflow: hidden; display: block; }
.fill { position: absolute; left: 0; top: 0; bottom: 0; border-radius: 4px; }
.fill.now { background: var(--navy); }
.fill.pred { background: var(--accent); }
</style>
