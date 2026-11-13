<!-- 위젯·알림 — 프로토타입 V.notification: 네이비 배경, 날짜/큰 시각, 통합 카드(루틴명·갱신, "n분 내 출발하세요", 진행 위치, 현재/예측, 대안 추천, 정류장 보기/출발했어요), 탑승 확인 카드.
     /routines/{id}/status 30초 폴링. 후보 = 선택 경로(candidates[]) 와 그 첫 버스 구간의 노선(routes[]) — 칩을 누르면 오늘만 대상 경로/노선 변경 (/target) (FR-07, FR-11) -->
<script setup>
import { ref, computed, onMounted, onBeforeUnmount } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import Icon from '@/components/common/Icon.vue'
import RouteBadge from '@/components/common/RouteBadge.vue'
import Pill from '@/components/common/Pill.vue'
import IncidentChip from '@/components/incident/IncidentChip.vue'
import { useRoutineStore } from '@/stores/routine'
import { useSearchStore, MY_LOCATION } from '@/stores/search'
import { useToast } from '@/composables/useToast'
import { useAlightWatcher } from '@/composables/useAlightWatcher'
import { useGeolocation } from '@/composables/useGeolocation'
import * as routineApi from '@/api/routine'
import { koreanDate, clockText, isoToHHMM, agoText } from '@/utils/time'
import { etaText, isArriving } from '@/utils/format'

const router = useRouter()
const route = useRoute()
const routines = useRoutineStore()
const search = useSearchStore()
const geo = useGeolocation()
const { toast } = useToast()

const id = computed(() => route.params.routineId)
const status = ref(null) // RoutineStatus
const now = ref(new Date())
const boarded = ref(null) // '탔어요' | '못 탔어요' | '안 탔어요'
const busy = ref(false)
let clock = null
let poll = null

const rt = computed(() => status.value?.routine || null)
const phase = computed(() => status.value?.phase || 'IDLE')
const departed = computed(() => ['DEPARTED', 'ARRIVING', 'BOARDING_CHECK', 'DONE'].includes(phase.value))
const cands = computed(() => status.value?.candidates || [])
/** 오늘의 대상 경로 */
const targetIt = computed(() => cands.value.find((c) => c.isTarget) || cands.value[0] || null)
/** 대상 경로의 대상 노선 (지하철 시작 경로면 null) */
const target = computed(() => (targetIt.value?.routes || []).find((r) => r.isTarget) || (targetIt.value?.routes || [])[0] || null)
/** 추천: 어느 경로든 recommended 노선 (대상이 만석 임박일 때) */
const alt = computed(() => {
  for (const c of cands.value) for (const r of c.routes || []) if (r.recommended && !r.isTarget) return { ...r, itineraryId: c.itineraryId }
  return null
})
// routes[].arrival 이 NO_BUS 행이면 null 로 취급 (arrivalSec/stopsBefore 가 null)
const arrival = computed(() => (isArriving(target.value?.arrival) ? target.value.arrival : null))
/** 대상 경로 스냅샷(루틴에서) — 승차 정류장 이름·ID, 하차 지점 */
const targetSnap = computed(() => (rt.value?.itineraries || []).find((it) => String(it.id) === String(status.value?.targetItineraryId)) || rt.value?.itineraries?.[0] || null)
const firstLeg = computed(() => (targetSnap.value?.itinerary?.legs || []).find((l) => l.mode !== 'WALK') || null)
const boardName = computed(() => firstLeg.value?.from?.name || '')
const boardStopId = computed(() => firstLeg.value?.from?.stopId || null)
const hhmm = (v) => (!v ? '--:--' : /^\d{2}:\d{2}$/.test(v) ? v : isoToHHMM(v))
/** 남은 분 (음수면 0) — now 를 읽어 1초마다 갱신 */
function minsUntil(iso) {
  if (!iso) return null
  return Math.max(0, Math.round((new Date(iso).getTime() - now.value.getTime()) / 60000))
}
const departMin = computed(() => minsUntil(status.value?.departBy))
const busMin = computed(() => minsUntil(status.value?.busArrivalAt))
const headline = computed(() => {
  if (phase.value === 'DONE') return '오늘 루틴을 마쳤어요'
  if (departed.value) return `잘 다녀오세요 — ${hhmm(status.value?.busArrivalAt)} 도착 예정`
  if (departMin.value === null) return '출발 시각을 계산하는 중'
  return departMin.value <= 0 ? '지금 출발하세요' : `${departMin.value}분 내 출발하세요`
})
const subline = computed(() => {
  if (target.value) return `${target.value.number} · ${boardName.value} ${hhmm(status.value?.busArrivalAt)} 도착 · ${busMin.value ?? '-'}분 남음`
  if (targetIt.value) return `${targetIt.value.summary} · ${boardName.value} ${hhmm(status.value?.busArrivalAt)} 열차 (시간표 기준)`
  return ''
})
/** 진행 막대: 남은 정거장이 적을수록 길게 (10정거장 이상 10%) */
const progress = computed(() => {
  const n = arrival.value?.stopsBefore
  if (n == null) return 0
  return Math.max(10, Math.min(95, 100 - n * 9))
})
const updated = computed(() => {
  void now.value
  return status.value?.updatedAt ? agoText(status.value.updatedAt) + ' 갱신' : '갱신 중'
})
const advice = computed(() => {
  const t = target.value
  if (!t) return targetIt.value ? '첫 구간이 지하철이라 실시간·좌석 정보 없이 배차 간격으로 계산한 시각이에요.' : ''
  const p = t.arrival?.predictedSeat
  if (alt.value) return `${t.number}는 도착 시 예상 ${p ?? '-'}석이라 ${alt.value.number}을(를) 타는 게 여유로워요.`
  if (p != null && p <= 3) return `${t.number}는 도착 시 예상 ${p}석이라 만석일 수 있어요. 다음 차도 확인해 주세요.`
  return p != null ? `${t.number}는 도착 시 예상 ${p}석이에요.` : `${t.number}는 일반버스라 혼잡도(${t.arrival?.congestion || '보통'})만 제공돼요.`
})
useAlightWatcher(status)

async function load() {
  try {
    status.value = await routines.fetchStatus(id.value)
  } catch (e) {
    if (!status.value) toast(e?.message || '루틴 상태를 불러오지 못했어요')
  }
}
/** 경로 칩 → 오늘만 대상 경로 변경 / 노선 칩 → 대상 경로의 노선 변경 */
async function pickTarget(c, r = null) {
  if ((r ? r.isTarget : c.isTarget) || busy.value) return
  busy.value = true
  try {
    status.value = await routineApi.setTarget(id.value, c.itineraryId, r ? r.routeId : null)
    toast(r ? `오늘은 ${r.number}번을 기준으로 알려드릴게요` : `오늘은 "${c.summary}" 경로를 기준으로 알려드릴게요`)
  } catch (e) {
    toast(e?.message || '대상 버스 변경에 실패했어요')
  } finally {
    busy.value = false
  }
}
async function onDeparted() {
  try {
    status.value = await routineApi.departed(id.value)
    toast('출발 확인! 좋은 하루 되세요')
  } catch (e) {
    toast(e?.message || '처리에 실패했어요')
  }
}
const RESULT = { 탔어요: 'BOARDED', '못 탔어요': 'MISSED', '안 탔어요': 'SKIPPED' }
async function onBoarded(label) {
  if (busy.value) return
  busy.value = true
  try {
    const res = await routineApi.boarding(id.value, RESULT[label])
    boarded.value = label
    if (RESULT[label] === 'MISSED' && res.alternative) {
      // 놓침 + 대안 경로: 현재 위치 → 도착 정류장 경로를 경로 화면에 그대로 표시
      const pos = await geo.locate()
      search.setOrigin({ ...MY_LOCATION, lat: pos.lat, lng: pos.lng })
      search.setDest({ name: rt.value.to.name, lat: rt.value.to.lat, lng: rt.value.to.lng, type: 'PLACE' })
      search.setAlternative(res.alternative, { bus: target.value?.number || '', to: rt.value.to.name, name: rt.value.name })
      toast(`놓친 버스 기록 · 지금 위치에서 ${rt.value.to.name}까지 경로를 찾을게요`)
      router.push('/transit')
      return
    }
    toast(`"${label}" 응답을 예측 모델에 보냈어요`)
    load()
  } catch (e) {
    toast(e?.message || '응답 전송에 실패했어요')
  } finally {
    busy.value = false
  }
}
onMounted(() => {
  load()
  poll = setInterval(load, 30000)
  clock = setInterval(() => (now.value = new Date()), 1000)
})
onBeforeUnmount(() => {
  clearInterval(poll)
  clearInterval(clock)
})
</script>

<template>
  <div class="scr noti">
    <div class="blob b1"></div><div class="blob b2"></div>
    <div class="row" style="position:relative;justify-content:space-between;align-items:flex-start">
      <button class="iconbtn" aria-label="뒤로 가기" style="margin-left:-12px" @click="router.push('/routines')"><Icon name="back" color="#fff" /></button>
    </div>
    <div class="col" style="position:relative;align-items:center;gap:2px">
      <span style="font-size:15px;font-weight:500;opacity:.8">{{ koreanDate(now) }}</span>
      <span class="num" style="font-size:72px;font-weight:800;letter-spacing:-2px;line-height:1">{{ clockText(now) }}</span>
    </div>

    <!-- 위젯 + 출발 알림 통합 카드 -->
    <div class="wcard">
      <div class="row" style="justify-content:space-between">
        <span class="row" style="gap:8px"><span style="width:22px;height:22px;border-radius:6px;background:var(--primary);display:flex;align-items:center;justify-content:center"><Icon name="bus" /></span><span style="font-size:13px;font-weight:700">TDY · {{ rt?.name || '루틴' }} 루틴</span></span>
        <span class="row" style="gap:6px;font-size:11px;color:var(--cap)">{{ departed ? '출발 확인함' : '지금 · ' + updated }}{{ status?.stale ? ' · 마지막 정상값' : '' }}</span>
      </div>
      <span v-if="departed" style="font-size:17px;font-weight:800;letter-spacing:-.3px">{{ headline }}</span>
      <span v-else style="font-size:19px;font-weight:800;letter-spacing:-.3px;line-height:1.25">{{ headline }}<br /><span class="num" style="font-size:14px;font-weight:500;color:var(--sub)">{{ subline }}</span></span>
      <!-- 선택 경로 칩: 누르면 오늘만 대상 경로 변경 -->
      <div v-if="cands.length > 1" class="row" style="gap:6px;flex-wrap:wrap">
        <span style="font-size:11px;color:var(--cap)">경로</span>
        <button v-for="c in cands" :key="c.itineraryId" type="button" class="pill" style="height:26px;padding:0 10px;font-size:11px;font-weight:700;border:1px solid var(--surf2)" :style="c.isTarget ? 'background:#10294E;color:#fff' : 'background:#fff;color:#35496B'" @click="pickTarget(c)">{{ c.summary }}</button>
        <span v-if="status?.targetOverridden" style="font-size:10px;color:var(--cap)">오늘만 변경됨</span>
      </div>
      <!-- 대상 경로의 첫 버스 구간 노선 칩: 누르면 그 노선 기준으로 -->
      <div v-if="(targetIt?.routes || []).length > 1" class="row" style="gap:6px;flex-wrap:wrap">
        <span style="font-size:11px;color:var(--cap)">탈 버스</span>
        <RouteBadge v-for="r in targetIt.routes" :key="r.routeId" :route="r" :dim="!r.isTarget" badge-style="font-size:11px;padding:3px 8px;cursor:pointer" @click="pickTarget(targetIt, r)" />
      </div>
      <div class="row" style="justify-content:space-between;gap:12px;padding:10px 12px;border-radius:14px;background:var(--surf)">
        <span class="col" style="gap:4px;flex:1;min-width:0">
          <span style="height:6px;border-radius:3px;background:var(--surf2);position:relative;overflow:hidden"><span style="position:absolute;left:0;top:0;bottom:0;background:var(--accent);border-radius:3px" :style="`width:${progress}%`"></span></span>
          <span style="display:flex;justify-content:space-between;font-size:11px;color:var(--sub)">
            <span>{{ arrival?.whereStopName ? arrival.whereStopName + ' 통과' : arrival ? etaText(arrival.arrivalSec) : '버스 위치 확인 중' }}</span>
            <span>{{ arrival?.stopsBefore != null ? `${boardName}까지 ${arrival.stopsBefore}정거장` : '' }}</span>
          </span>
        </span>
        <span v-if="arrival && arrival.remainSeat != null" style="display:flex;gap:6px;flex-shrink:0">
          <span class="col" style="align-items:center;padding:5px 9px;border-radius:10px;background:#fff"><small style="font-size:10px;color:var(--sub)">현재</small><b class="num" style="font-size:18px;font-weight:800;line-height:1.1">{{ arrival.remainSeat }}<span style="font-size:13px;font-weight:600;color:var(--sub)">/{{ arrival.capacity || 45 }}</span></b></span>
          <span class="col" style="align-items:center;padding:5px 9px;border-radius:10px;background:var(--accent-soft)"><small style="font-size:10px">예측</small><b class="num" style="font-size:18px;font-weight:800;line-height:1.1">{{ arrival.predictedSeat ?? '-' }}<span style="font-size:13px;font-weight:600;color:var(--sub)">/{{ arrival.capacity || 45 }}</span></b></span>
        </span>
        <Pill v-else-if="arrival" bg="#FFDEB3" dot="#FFBE87" pill-style="flex-shrink:0">{{ arrival.congestion || '보통' }}</Pill>
      </div>
      <IncidentChip v-if="status?.incidents?.length" :incident="status.incidents[0]" @click="router.push(`/transit/incident/${status.incidents[0].incidentId}`)" />
      <template v-if="!departed">
        <div v-if="alt" class="row" style="gap:8px;padding:8px 12px;border-radius:12px;background:#FFF8DF;font-size:13px">
          <RouteBadge :route="alt" :size="12" />
          <span style="flex:1;color:var(--body)">같은 구간 · <b class="num">{{ isArriving(alt.arrival) ? etaText(alt.arrival.arrivalSec) : hhmm(alt.busArrivalAt) }}</b> 뒤 도착 · 예측 <b class="num">{{ alt.arrival?.predictedSeat ?? '-' }}석</b></span>
          <Pill bg="#C0D4B6" dot="#7A8771">추천</Pill>
        </div>
        <span style="font-size:13px;color:var(--sub);line-height:1.5">{{ advice }}</span>
        <div style="display:grid;grid-template-columns:1fr 1fr;gap:8px">
          <button type="button" class="btn s" style="height:40px;border-radius:10px;font-size:13px" :disabled="!boardStopId" @click="boardStopId && router.push(`/stops/${boardStopId}`)">정류장 보기</button>
          <button type="button" class="btn p" style="height:40px;border-radius:10px;font-size:13px" @click="onDeparted">출발했어요</button>
        </div>
      </template>
    </div>

    <!-- 탑승 확인 카드 -->
    <div class="dark-note" style="margin-top:12px;gap:8px">
      <span style="font-size:13px;font-weight:700">탑승 확인 <span style="font-weight:400;opacity:.7">· {{ phase === 'BOARDING_CHECK' ? '지금 답해 주세요' : hhmm(status?.busArrivalAt) + '에 발송 예정' }}</span></span>
      <span style="font-size:14px">{{ boarded || phase === 'DONE' ? '답변 고마워요. 예측 모델 학습에 반영돼요.' : (target?.number || '버스') + '번에 타셨나요? 답하면 좌석 예측이 더 정확해져요.' }}</span>
      <div style="display:flex;gap:8px">
        <button v-for="t in ['탔어요', '못 탔어요', '안 탔어요']" :key="t" type="button" class="nb" :class="{ on: boarded === t }" :disabled="busy" @click="onBoarded(t)">{{ t }}</button>
      </div>
    </div>
    <div style="position:relative;margin-top:auto;text-align:center;font-size:11px;opacity:.6">PWA 푸시 알림 · 잠금화면 위젯 (NFR-05)</div>
  </div>
</template>

<style scoped>
.noti { background: var(--navy); color: #fff; padding: calc(var(--safe-top) + 6px) 16px calc(40px + var(--safe-bottom)); overflow: hidden; }
.blob { position: absolute; border-radius: 50%; opacity: .8; }
.b1 { left: -80px; top: -60px; width: 320px; height: 320px; background: #1B3A6B; }
.b2 { right: -120px; bottom: 80px; width: 380px; height: 380px; background: #163157; }
.wcard { position: relative; margin-top: 28px; background: #fff; color: var(--navy); border-radius: 22px; padding: 14px 16px; display: flex; flex-direction: column; gap: 10px; box-shadow: 0 8px 30px rgba(0,0,0,.25); }
</style>
