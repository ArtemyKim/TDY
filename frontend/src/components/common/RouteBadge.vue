<!-- 노선 번호 배지 — 프로토타입 .badge.red/green/blue/yellow: padding 5 10, radius 8, 14px/800, dim 55% (DESIGN.md §2) -->
<script setup>
import { computed } from 'vue'
import { routeClass } from '@/utils/format'

const props = defineProps({
  route: { type: Object, default: null }, // Route | Arrival (type/typeGroup 로 색 결정)
  number: { type: String, default: '' }, // route 가 없을 때 표시할 번호
  dim: { type: Boolean, default: false },
  size: { type: Number, default: 0 }, // 글자 크기 override (칩 12px 등)
  badgeStyle: { type: String, default: '' },
})
const cls = computed(() => routeClass(props.route))
const text = computed(() => props.number || props.route?.number || '')
const style = computed(() => (props.size ? `font-size:${props.size}px;padding:3px 9px;` : '') + props.badgeStyle)
</script>

<template>
  <span class="badge" :class="[cls, { dim }]" :style="style">{{ text }}</span>
</template>
