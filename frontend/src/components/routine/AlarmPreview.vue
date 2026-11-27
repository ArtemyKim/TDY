<!-- 예상 알림 박스 — "예상 알림 08:40 · 09:00 이전 마지막 버스 1004 08:55 도착 → 08:45 출발 − 여유 10분" (/routines/preview, 선택 경로별 시간표 기준.
     버스는 탑승 30분 전부터 실시간 도착정보로 다시 정해진다) (FR-07) -->
<script setup>
import { isoToHHMM } from '@/utils/time'
const props = defineProps({
  preview: { type: Object, default: null }, // { targetIndex, targetRouteId, busArrivalAt, departBy, alarmAt, perItinerary:[{index, firstMode, summary, number, busArrivalAt, departBy}] }
  boardTime: { type: String, default: '' },
  walkAdjustMin: { type: [Number, String], default: 0 },
  notifyMin: { type: [Number, String], default: 0 },
  loading: { type: Boolean, default: false },
})
const hhmm = (v) => (!v ? '--:--' : /^\d{2}:\d{2}$/.test(v) ? v : isoToHHMM(v) || '--:--')
function target(p) {
  return p?.perItinerary?.find((x) => x.index === p.targetIndex) || null
}
</script>

<template>
  <div class="col" style="gap:6px;padding:10px 14px;border-radius:12px;background:var(--accent-soft)">
    <div class="row" style="justify-content:space-between">
      <span class="row" style="gap:10px">
        <span style="font-size:12px">예상 알림</span>
        <b class="num" style="font-size:18px;font-weight:800">{{ loading ? '…' : hhmm(preview?.alarmAt) }}</b>
      </span>
      <span class="num" style="font-size:11px;text-align:right;line-height:1.35">
        <template v-if="preview && target(preview)">{{ boardTime }} 이전 {{ target(preview).firstMode === 'SUBWAY' ? '열차' : '마지막 버스 ' + (target(preview).number || '') }} {{ hhmm(preview.busArrivalAt) }} 도착<br />→ {{ hhmm(preview.departBy) }} 출발{{ Number(walkAdjustMin) ? ` (도보 ${Number(walkAdjustMin) > 0 ? '+' : ''}${walkAdjustMin}분)` : '' }} − 여유 {{ notifyMin }}분</template>
        <template v-else>경로를 고르면<br />알림 시각을 계산해요</template>
      </span>
    </div>
    <!-- 경로가 여럿이면 경로별 출발 시각 (가장 늦은 것이 기본 대상) -->
    <div v-if="preview && preview.perItinerary?.length > 1" class="col" style="gap:2px;font-size:11px;color:var(--body)">
      <span v-for="p in preview.perItinerary" :key="p.index" class="row" style="justify-content:space-between">
        <span class="ellipsis" :style="p.index === preview.targetIndex ? 'font-weight:800' : ''">{{ p.summary }}</span>
        <span class="num">{{ hhmm(p.busArrivalAt) }} 도착 · {{ hhmm(p.departBy) }} 출발{{ p.index === preview.targetIndex ? ' ★' : '' }}</span>
      </span>
    </div>
  </div>
</template>
