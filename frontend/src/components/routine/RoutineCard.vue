<!-- 루틴 카드 — 프로토타입 V.routines 카드: 이름·토글, 출발 장소→도착 장소, 희망 시각, 선택 경로 요약 줄(첫 구간 노선 칩 + "1004 외 1 · 환승 0회"), 알림 시각, 요일 미니칩 (FR-06, FR-07) -->
<script setup>
import TdyToggle from '@/components/common/TdyToggle.vue'
import RouteChips from '@/components/routine/RouteChips.vue'
import DayMini from '@/components/common/DayMini.vue'
import Icon from '@/components/common/Icon.vue'
import IncidentChip from '@/components/incident/IncidentChip.vue'
import { usableRoutes } from '@/stores/routine'
import { minText } from '@/utils/time'
defineProps({ routine: { type: Object, required: true } })
defineEmits(['edit', 'toggle', 'toggle-map', 'incident'])
/** 경로의 첫 대중교통 구간에서 탈 노선 칩 (지하철이면 호선 하나) */
function firstChips(it) {
  const legs = it.itinerary?.legs || []
  const i = legs.findIndex((l) => l.mode !== 'WALK')
  if (i < 0) return []
  const l = legs[i]
  if (l.mode === 'SUBWAY') return [{ routeId: 'sub-' + l.line, number: l.line, type: '간선', typeGroup: 'LOCAL' }]
  return usableRoutes(it, i).map((r) => ({ routeId: r.routeId, number: r.number, type: r.type, typeGroup: r.typeGroup }))
}
</script>

<template>
  <div class="card" style="padding:16px 18px;gap:10px">
    <div class="row" style="justify-content:space-between;gap:8px">
      <button type="button" class="ellipsis" style="flex:1;text-align:left;min-width:0;font-size:17px;font-weight:800;letter-spacing:-.3px" @click="$emit('edit', routine)">{{ routine.name }}</button>
      <button type="button" :aria-label="routine.showOnMap !== false ? '지도에서 숨기기' : '지도에 표시'" :aria-pressed="routine.showOnMap !== false" class="mapbtn" :class="{ on: routine.showOnMap !== false }" @click="$emit('toggle-map', routine, routine.showOnMap === false)"><Icon name="routeMap" :color="routine.showOnMap !== false ? '#fff' : '#66769A'" /></button>
      <TdyToggle :model-value="!!routine.enabled" :label="routine.name + ' 알림'" @update:model-value="$emit('toggle', routine, $event)" />
    </div>
    <!-- 오늘 이 루틴의 탑승 구간이 이례상황 범위에 들어가면 -->
    <IncidentChip v-if="routine.incidents?.length" :incident="routine.incidents[0]" prefix="이 루틴에 이례상황 있음" :count="routine.incidents.length" @click="$emit('incident', routine.incidents[0])" />
    <button type="button" class="col" style="gap:10px;text-align:left;width:100%" @click="$emit('edit', routine)">
      <span class="row" style="gap:6px;font-size:13px;color:var(--body);flex-wrap:wrap">
        <span class="ellipsis" style="font-weight:700;max-width:45%">{{ routine.from?.name }}</span><span style="color:var(--chk-border)">→</span><span class="ellipsis" style="font-weight:500;max-width:45%">{{ routine.to?.name }}</span>
        <span class="num" style="color:var(--sub);margin-left:auto">희망 {{ routine.boardTime }}</span>
      </span>
      <span v-for="it in routine.itineraries || []" :key="it.id" class="row" style="gap:6px;flex-wrap:wrap">
        <RouteChips :routes="firstChips(it)" :active-id="null" />
        <span style="font-size:11px;color:var(--sub)">{{ it.summary }} · {{ minText(it.totalMin) }}<b v-if="it.delayMin" class="num" style="color:var(--route-red);font-weight:800"> + {{ minText(it.delayMin) }}</b></span>
      </span>
      <span class="row" style="justify-content:space-between;padding-top:10px;border-top:1px solid var(--surf);width:100%">
        <span class="row" style="gap:6px;font-size:13px;color:var(--sub)"><Icon name="bell" /><span class="num">{{ routine.alarmTime || '--:--' }} 알림</span></span>
        <DayMini :days="routine.days || []" :enabled="!!routine.enabled" />
      </span>
    </button>
  </div>
</template>

<style scoped>
.mapbtn { width: 32px; height: 32px; border-radius: 9px; background: var(--surf); display: inline-flex; align-items: center; justify-content: center; flex-shrink: 0; }
.mapbtn.on { background: var(--primary); }
</style>
