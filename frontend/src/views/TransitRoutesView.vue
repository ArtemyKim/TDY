<!-- 대중교통 경로 — 프로토타입 V.routes: 출발/도착 요약+스왑, 경로 카드(이례상황이 탑승 구간에 걸리면 카드 위에 "이 경로에 이례상황 있음" 칩)(총 시간·도착·환승·태그·구간 막대·구간 세로 목록(노선 묶음 칩: 대표 전환)·지도에서 보기), 놓친 버스 안내 카드.
     경로는 카카오맵 API(서버 /transit/routes) — 버스 시작 경로 먼저, 지하철 시작은 뒤 (FR-02, FR-06, FR-11) -->
<script setup>
import { computed, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import Icon from '@/components/common/Icon.vue'
import Pill from '@/components/common/Pill.vue'
import IncidentChip from '@/components/incident/IncidentChip.vue'
import EmptyNote from '@/components/common/EmptyNote.vue'
import TdyButton from '@/components/common/TdyButton.vue'
import LegList from '@/components/transit/LegList.vue'
import { useSearchStore } from '@/stores/search'
import { useToast } from '@/composables/useToast'
import { isoToHHMM, minText } from '@/utils/time'
import { legColor } from '@/composables/useItineraryDraw'
import { impactsForItinerary } from '@/utils/incidents'

const router = useRouter()
const search = useSearchStore()
const { toast } = useToast()

const origin = computed(() => search.origin?.name || '')
const dest = computed(() => search.dest?.name || '')
const list = computed(() => search.itineraries)
/** 경로마다: 그 경로의 버스 탑승 구간이 이례상황 범위에 들어가면 카드 위에 "이 경로에 이례상황 있음" */
function incidentsOf(it) {
  return impactsForItinerary(it, search.transitIncidents)
}

/** 태그 색 (프로토타입): 최소 환승 ok-soft / 좌석 여유 accent-soft / 지하철 환승 surf2+primary / 우회 추천 보라 */
function tagStyle(tag) {
  if (tag === '우회 추천') return { bg: '#E7DFF8', color: '#5B3FA6' }
  if (tag === '최소 환승') return { bg: '#C0D4B6', color: '#10294E' }
  if (tag === '좌석 여유') return { bg: '#FFDEB3', color: '#10294E' }
  if (tag === '지하철 환승') return { bg: '#DCE3F0', color: '#4472B8' }
  return { bg: '#F7F7F7', color: '#10294E' }
}
/** 구간 막대: 도보는 line 색, 버스/지하철은 구간 색. 길이는 분/4 (최소 1) */
function segs(it) {
  return (it.legs || []).map((l) => ({ grow: Math.max(1, (l.min || 1) / 4), color: legColor(l) }))
}
/** "지도에서 보기": 선택 index 를 스토어에 두고 경로 지도로 (재조회 없음) */
function showOnMap(i) {
  if (search.selectItinerary(i)) router.push(`/transit/map/${i}`)
}
function hhmm(iso) {
  return /^\d{2}:\d{2}$/.test(iso || '') ? iso : isoToHHMM(iso)
}
/** 도착 시각 — 이례상황으로 더 걸리는 시간(delayMin)이 있으면 그만큼 늦춰서 보여 준다 */
function arriveText(it) {
  const base = hhmm(it.arriveAt)
  const m = /^(\d{2}):(\d{2})$/.exec(base || '')
  if (!m || !it.delayMin) return base
  const t = (Number(m[1]) * 60 + Number(m[2]) + it.delayMin) % 1440
  return `${String(Math.floor(t / 60)).padStart(2, '0')}:${String(t % 60).padStart(2, '0')}`
}
async function swap() {
  if (!search.dest || !search.origin) return
  if (search.origin.type === 'ME') return toast('내 위치는 도착지로 지정할 수 없어요')
  search.swap()
  try {
    await search.findRoutes()
  } catch (e) {
    toast(e?.message || '경로를 찾지 못했어요')
  }
}
function openLeg(l) {
  if (l.mode === 'BUS' && l.routeId) return router.push(`/routes/${l.routeId}`)
  if (l.mode === 'BUS') return toast('우리 데이터에 없는 노선이라 상세를 볼 수 없어요')
  if (l.mode === 'SUBWAY') toast('지하철 구간 상세는 보류 상태예요')
}
/** 노선 묶음 칩 → 그 노선을 대표로 (도착·좌석·지도 색 기준이 바뀜). 재조회 없이 스토어의 경로만 바꾼다 */
function pickRoute(idx, { legIdx, routeIdx }) {
  const it = search.itineraries[idx]
  if (!it?.legs?.[legIdx]) return
  const leg = it.legs[legIdx]
  const r = leg.routes[routeIdx]
  it.legs[legIdx] = { ...leg, representativeIdx: routeIdx, routeId: r.routeId, number: r.number, color: r.color || leg.color, predictedSeat: r.predictedSeat ?? null }
}
const sourceLabel = computed(() => ({ KAKAO: '카카오맵 경로', TMAP: 'TMAP 대중교통 API', MOCK: '시연 데이터' }[search.transitSource] || search.transitSource))
/** 버스 시작 경로 뒤에 지하철 시작 경로가 오는 첫 index (구분선 위치). 없으면 -1 */
/* "첫 구간이 지하철" 구분선 위치 — 버스 시작 경로들 뒤에 오는 첫 지하철 시작 경로. 맨 앞에 붙는 우회 경로(지하철역 경유)는 건너뛴다 */
const subwayStart = computed(() => {
  const lastBus = list.value.findLastIndex((it) => it.firstMode === 'BUS')
  return list.value.findIndex((it, k) => k > lastBus && it.firstMode === 'SUBWAY')
})
/** 서버가 이례상황을 피하는 경로를 앞에 뒀는지 ("우회 추천" 태그) */
const hasDetour = computed(() => list.value.some((it) => it.tag === '우회 추천'))
onMounted(async () => {
  // 직접 들어온 경우: 출발·도착이 있으면 다시 조회, 없으면 검색으로
  if (!list.value.length && search.origin?.lat != null && search.dest) {
    try {
      await search.findRoutes()
    } catch (e) {
      toast(e?.message || '경로를 찾지 못했어요')
    }
  } else if (!list.value.length && !search.dest) router.replace('/directions')
})
</script>

<template>
  <div class="scr gray">
    <div class="col" style="background:#fff;padding:0 16px 14px;gap:10px;border-bottom:1px solid var(--line2)">
      <div class="row" style="gap:4px">
        <button class="iconbtn" aria-label="뒤로 가기" @click="router.push('/directions')"><Icon name="back" /></button>
        <h1 style="font-size:20px;font-weight:800;letter-spacing:-.4px">대중교통 경로</h1>
        <span style="margin-left:auto;font-size:11px;color:var(--cap)">{{ sourceLabel }}</span>
      </div>
      <div style="display:flex;align-items:stretch;gap:8px;padding:0 4px">
        <div class="col" style="flex:1;gap:6px;min-width:0">
          <div class="row" style="gap:10px;height:40px;padding:0 12px;border-radius:10px;background:var(--surf);font-size:13px"><span class="dot8" style="background:#4472B8"></span><span class="ellipsis" style="font-weight:500">{{ origin }}</span></div>
          <div class="row" style="gap:10px;height:40px;padding:0 12px;border-radius:10px;background:var(--surf);font-size:13px"><span class="dot8" style="background:#FFBE87"></span><span class="ellipsis" style="font-weight:500">{{ dest }}</span></div>
        </div>
        <button type="button" aria-label="출발·도착 바꾸기" style="width:44px;border-radius:10px;background:var(--surf);display:flex;align-items:center;justify-content:center" @click="swap"><Icon name="swap" /></button>
      </div>
    </div>
    <div class="scroll col" style="padding:12px 16px 24px;gap:10px">
      <!-- 놓친 버스 안내 (루틴 탑승 실패 → 대안 경로) -->
      <div v-if="search.missed" class="row" style="gap:10px;padding:12px 14px;border-radius:14px;background:var(--accent-soft)">
        <span style="width:34px;height:34px;border-radius:10px;background:#fff;display:flex;align-items:center;justify-content:center;flex-shrink:0"><Icon name="bus" color="#10294E" :size="18" /></span>
        <span class="col" style="gap:2px;flex:1;min-width:0">
          <span style="font-size:14px;font-weight:800">{{ search.missed.bus }}을(를) 놓치셨군요</span>
          <span style="font-size:12px;color:var(--body)">{{ search.missed.name }} 루틴 도착지 <b>{{ search.missed.to }}</b>까지 지금 위치 기준으로 다시 찾았어요</span>
        </span>
        <button type="button" class="iconbtn" aria-label="닫기" style="width:32px;height:32px" @click="search.clearMissed()"><Icon name="x" /></button>
      </div>
      <div class="row" style="justify-content:space-between;padding:0 4px">
        <span style="font-size:13px;font-weight:700;color:var(--sub)">{{ search.missed ? '지금 출발 · 빠른 순' : '추천순' }} · {{ list.length }}개 경로</span>
        <span style="font-size:11px;color:var(--cap)">버스 구간을 누르면 좌석 정보</span>
      </div>
      <EmptyNote v-if="!list.length">{{ search.transitLoading ? '경로를 찾는 중…' : '경로를 찾지 못했어요' }}</EmptyNote>
      <!-- 이례상황 회피 안내: 걸린 경로가 있어 서버가 안전한 경로를 앞에 뒀을 때 -->
      <div v-if="hasDetour" class="row" style="gap:10px;padding:10px 14px;border-radius:14px;background:#E7DFF8">
        <span style="width:30px;height:30px;border-radius:9px;background:#fff;display:flex;align-items:center;justify-content:center;flex-shrink:0"><Icon name="route" color="#5B3FA6" /></span>
        <span class="col" style="gap:1px;flex:1;min-width:0">
          <span style="font-size:13px;font-weight:800;color:#5B3FA6">이례상황 구간을 피하는 경로를 먼저 보여드려요</span>
        </span>
      </div>
      <template v-for="(it, idx) in list" :key="it.id ?? idx">
      <div v-if="idx === subwayStart && idx > 0" class="row" style="gap:8px;padding:4px 4px 0;font-size:12px;color:var(--sub)"><span style="flex:1;height:1px;background:var(--line)"></span>첫 구간이 지하철인 경로 · 실시간 없음<span style="flex:1;height:1px;background:var(--line)"></span></div>
      <div class="card">
        <IncidentChip v-if="incidentsOf(it).length" :incident="incidentsOf(it)[0]" prefix="이 경로에 이례상황 있음" :count="incidentsOf(it).length" @click="router.push(`/transit/incident/${incidentsOf(it)[0].incidentId}`)" />
        <div style="display:flex;align-items:baseline;justify-content:space-between">
          <span style="display:flex;align-items:baseline;gap:6px">
            <template v-if="it.totalMin >= 60">
              <b class="num tt">{{ Math.floor(it.totalMin / 60) }}</b><span style="font-size:12px;color:var(--sub)">시간</span>
              <template v-if="it.totalMin % 60"><b class="num tt" style="margin-left:4px">{{ it.totalMin % 60 }}</b><span style="font-size:12px;color:var(--sub)">분</span></template>
            </template>
            <template v-else><b class="num tt">{{ it.totalMin }}</b><span style="font-size:12px;color:var(--sub)">분</span></template>
            <!-- 이례상황 때문에 더 걸리는 시간: "20분 + 10분" -->
            <b v-if="it.delayMin" class="num" style="font-size:15px;font-weight:800;color:var(--route-red);white-space:nowrap" :aria-label="`이례상황으로 ${minText(it.delayMin)} 더 걸릴 수 있음`">+ {{ minText(it.delayMin) }}</b>
            <span class="num" style="font-size:12px;color:var(--sub);margin-left:4px">{{ arriveText(it) }} 도착 · 환승 {{ it.transfers }}회</span>
          </span>
          <Pill v-if="it.tag" :bg="tagStyle(it.tag).bg" :color="tagStyle(it.tag).color" pill-style="padding:3px 8px">{{ it.tag }}</Pill>
        </div>
        <div class="row" style="gap:3px;height:10px">
          <span v-for="(s, i) in segs(it)" :key="i" :style="`flex-grow:${s.grow};height:100%;border-radius:5px;background:${s.color}`"></span>
        </div>
        <!-- 구간 세로 목록: 한 줄에 구간 하나 -->
        <LegList :legs="it.legs" @leg-click="openLeg" @pick-route="pickRoute(idx, $event)" />
        <TdyButton variant="outline" style="height:40px;border-radius:10px;font-size:13px" @click="showOnMap(idx)">지도에서 보기</TdyButton>
      </div>
      </template>
    </div>
  </div>
</template>

<style scoped>
.tt { font-size: 22px; font-weight: 800; letter-spacing: -.4px; }
/* 경로 하나 = 카드 하나. 흰 바탕 위의 흰 카드라 경계가 안 보여 테두리를 준다 */
.card { border: 1.5px solid var(--line); }
</style>
