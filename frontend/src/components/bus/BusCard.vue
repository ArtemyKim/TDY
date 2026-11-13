<!-- 버스 카드 — 프로토타입 busCard: 배지 + 유형/종점/위치 + ETA 20px, 좌석 막대(현재 navy/예측 accent) + 예측 pill, 만석 경고 (FR-04, FR-05) -->
<script setup>
import { computed } from 'vue'
import RouteBadge from '@/components/common/RouteBadge.vue'
import SeatBar from '@/components/common/SeatBar.vue'
import PredictSeat from '@/components/common/PredictSeat.vue'
import Icon from '@/components/common/Icon.vue'
import { etaText, nextText, whereText, isArriving } from '@/utils/format'

const props = defineProps({ arrival: { type: Object, required: true } })
defineEmits(['click'])
const a = computed(() => props.arrival)
const eta = computed(() => (isArriving(a.value) ? etaText(a.value.arrivalSec) : '도착정보 없음'))
const hasSeat = computed(() => a.value.remainSeat !== null && a.value.remainSeat !== undefined)
const warnText = computed(() => {
  const parts = []
  if (a.value.nextArrivalSec != null) parts.push(`다음 ${a.value.number}번(${Math.max(1, Math.round(a.value.nextArrivalSec / 60))}분)`)
  for (const alt of a.value.alternatives || []) parts.push(`${alt.number}번(${Math.max(1, Math.round((alt.arrivalSec || 0) / 60))}분)`)
  return `도착 시 만석 가능성이 높아요.${parts.length ? ' ' + parts.join(' 또는 ') + '을 추천해요.' : ''}`
})
</script>

<template>
  <button type="button" class="card" @click="$emit('click', arrival)">
    <div class="row" style="justify-content:space-between">
      <div class="row" style="gap:10px;min-width:0">
        <RouteBadge :route="a" />
        <span class="col" style="gap:1px;min-width:0">
          <span class="ellipsis" style="font-size:13px;font-weight:500"><span style="color:var(--sub);font-size:11px">{{ a.type }}</span> {{ a.destination }}</span>
          <span style="font-size:11px;color:var(--sub)">{{ whereText(a) }}</span>
        </span>
      </div>
      <div class="col" style="align-items:flex-end;gap:1px;flex-shrink:0">
        <span class="num" style="font-size:20px;font-weight:800;line-height:1.1" :style="`color:${eta === '곧 도착' ? '#10294E' : '#4472B8'}`">{{ eta }}</span>
        <span style="font-size:11px;color:var(--sub)">{{ nextText(a.nextArrivalSec) }}</span>
      </div>
    </div>
    <div v-if="hasSeat" class="row" style="gap:10px">
      <!-- 현재 좌석/총 좌석 (예: 33/45석). 총 좌석은 차종 기준, 모르면 45 -->
      <span style="display:flex;align-items:baseline;gap:1px;min-width:84px;flex-shrink:0"><b class="num" style="font-size:20px;font-weight:800">{{ a.remainSeat }}</b><span class="num" style="font-size:15px;font-weight:600;color:var(--sub)">/{{ a.capacity || 45 }}</span><small style="font-size:12px;color:var(--sub);margin-left:2px">석</small></span>
      <SeatBar :now="a.remainSeat" :pred="a.predictedSeat || 0" :capacity="a.capacity || 45" />
      <PredictSeat :seat="a.predictedSeat" />
    </div>
    <div v-else style="font-size:12px;color:var(--cap)">일반버스 · 좌석 정보 미제공 (혼잡도만 제공)</div>
    <div v-if="a.warn" class="row" style="gap:6px;padding:8px 10px;border-radius:10px;background:var(--warn-soft);font-size:12px;font-weight:500">
      <Icon name="warn" /><span>{{ warnText }}</span>
    </div>
  </button>
</template>
