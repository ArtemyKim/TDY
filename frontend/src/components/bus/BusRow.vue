<!-- 정류장 상세 버스 행 — 프로토타입 busRow: 배지(56) + 종점/유형·위치 + ETA 22px, 현재→도착 시 예측 또는 혼잡도, 만석 경고+대안. status NO_BUS 면 "도착정보 없음" + 안내 줄만 (FR-04, FR-05) -->
<script setup>
import { computed } from 'vue'
import RouteBadge from '@/components/common/RouteBadge.vue'
import Pill from '@/components/common/Pill.vue'
import Icon from '@/components/common/Icon.vue'
import { etaText, nextText, whereText, typeLabel, crowdStyle, isArriving } from '@/utils/format'

const props = defineProps({ arrival: { type: Object, required: true } })
defineEmits(['click'])
const a = computed(() => props.arrival)
/** 접근 중인 버스가 없는 노선 행 (서버가 status NO_BUS 로 준다. arrivalSec 등은 null) */
const noBus = computed(() => !isArriving(a.value))
const eta = computed(() => etaText(a.value.arrivalSec))
const hasSeat = computed(() => a.value.remainSeat !== null && a.value.remainSeat !== undefined)
const crowd = computed(() => crowdStyle(a.value.congestion))
/** 만석 경고 문구: 다음 차 + 같은 목적지 대안 ≤2 */
const warnText = computed(() => {
  const parts = []
  if (a.value.nextArrivalSec != null) parts.push(`다음 ${a.value.number}번(${Math.max(1, Math.round(a.value.nextArrivalSec / 60))}분)`)
  for (const alt of a.value.alternatives || []) parts.push(`${alt.number}번(${Math.max(1, Math.round((alt.arrivalSec || 0) / 60))}분)`)
  return parts.length ? `도착 시 만석 가능성이 높아요. ${parts.join(' 또는 ')}을 추천해요.` : '도착 시 만석 가능성이 높아요.'
})
</script>

<template>
  <button type="button" class="card" style="gap:10px;padding:14px 16px" @click="$emit('click', arrival)">
    <div class="row" style="gap:10px">
      <RouteBadge :route="a" badge-style="min-width:56px;text-align:center" />
      <span class="col" style="gap:2px;min-width:0;flex:1">
        <span class="ellipsis" style="font-size:14px;font-weight:700">{{ a.destination }}</span>
        <span style="font-size:12px;color:var(--sub)">{{ typeLabel(a) }}{{ noBus ? '' : ' · ' + whereText(a) }}</span>
      </span>
      <span v-if="noBus" style="flex-shrink:0;font-size:14px;font-weight:700;color:var(--navy)">도착정보 없음</span>
      <span v-else class="col" style="align-items:flex-end;gap:1px;flex-shrink:0">
        <span class="num" style="font-size:22px;font-weight:800;line-height:1.1" :style="`color:${eta === '곧 도착' ? '#10294E' : '#4472B8'}`">{{ eta }}</span>
        <span class="num" style="font-size:11px;color:var(--sub)">{{ nextText(a.nextArrivalSec) }}</span>
      </span>
    </div>
    <!-- NO_BUS/DEPOT: 좌석 줄 대신 안내 한 줄. DEPOT 은 서버가 정류장 순번(1~2)으로 판단 -->
    <div v-if="noBus" style="font-size:12px;color:var(--sub);padding-top:10px;border-top:1px solid var(--surf)">{{ a.status === 'DEPOT' ? '차고지 출발 대기 · 이 정류장이 기점이에요' : '접근 중인 버스 없음 · 운행 전이거나 종료됐을 수 있어요' }}</div>
    <div v-else-if="hasSeat" class="row" style="gap:8px;font-size:13px;padding-top:10px;border-top:1px solid var(--surf)">
      <span style="color:var(--sub)">현재</span><b class="num" style="font-size:18px;font-weight:800">{{ a.remainSeat }}<span style="font-size:14px;font-weight:600;color:var(--sub)">/{{ a.capacity || 45 }}</span>석</b>
      <span style="color:var(--chk-border)">→</span>
      <span style="color:var(--sub)">도착 시 예측</span>
      <b class="num" style="font-size:17px;font-weight:800;padding:1px 8px;border-radius:7px;background:var(--accent-soft)">{{ a.predictedSeat ?? '-' }}석</b>
    </div>
    <div v-else class="row" style="justify-content:space-between;padding-top:10px;border-top:1px solid var(--surf)">
      <span style="font-size:13px;color:var(--sub)">혼잡도</span>
      <Pill :bg="crowd[0]" :dot="crowd[1]">{{ a.congestion || '보통' }}</Pill>
    </div>
    <div v-if="a.warn && !noBus" class="row" style="gap:6px;padding:8px 10px;border-radius:10px;background:var(--warn-soft);font-size:12px;font-weight:500">
      <Icon name="warn" /><span>{{ warnText }}</span>
    </div>
  </button>
</template>
