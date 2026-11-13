<!-- 노선 칩 묶음 — 프로토타입 busChips: 선택(대상) 노선만 진하게, 나머지 dim. 누를 수 있으면 emit select (FR-06, FR-07) -->
<script setup>
import RouteBadge from '@/components/common/RouteBadge.vue'
defineProps({
  routes: { type: Array, default: () => [] }, // Route[] 또는 { routeId, number, typeGroup }[]
  activeId: { type: [String, Number], default: undefined }, // 진하게 표시할 routeId (undefined=첫 번째만, null=전부)
  size: { type: Number, default: 12 },
  selectable: { type: Boolean, default: false },
})
defineEmits(['select'])
</script>

<template>
  <span class="row" style="gap:6px;flex-wrap:wrap">
    <RouteBadge
      v-for="(r, i) in routes"
      :key="r.routeId || r.number"
      :route="r"
      :size="size"
      :dim="activeId === undefined ? i !== 0 : activeId !== null && String(r.routeId) !== String(activeId)"
      :badge-style="selectable ? 'cursor:pointer' : ''"
      @click="selectable && $emit('select', r)"
    />
  </span>
</template>
