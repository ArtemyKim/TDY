<!-- 위젯·알림 — 시안 "TDY 앱 · 메인 화면 시안수정본" 의 잠금화면 위젯을 따른다 (FR-07, NFR-05).
     네이비 배경에 날짜·큰 시각, 그 아래 위젯 하나가 시간에 따라 3단계로 바뀐다.
       ① 출발 전 (지금 < 출발 시각)        : "n분 내 출발하세요"
       ② 출발 시각 ~ 탑승 시각              : "n분 뒤 버스가 도착해요" / "버스가 곧 도착해요"
       ③ 탑승 시각 후 (또는 탑승 확인 단계) : "{버스} · {정류장} {시각} 도착 · 타셨나요?" + [탔어요][못 탔어요]
     ①② 카드: 노선 배지 · 탑승 시각 · 좌석(광역버스면 현재/예측, 일반버스면 혼잡도) + 노선 띠(승차 정류장과 그 앞 3정거장, 버스 아이콘이 남은 정거장만큼 떨어져 있음).
     시안의 "출발 시각 · 버스 n정거장 전" 줄과 "○○ 도착" 글자는 두 단계 모두 뺐다(②처럼).
     /routines/{id}/status 30초 폴링, 화면 시계는 1초. 못 탔어요 + 대안 경로가 있으면 지금 위치 → 도착지 경로 화면으로 -->
<script setup>
import { ref, computed, watch, onMounted, onBeforeUnmount } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import Icon from '@/components/common/Icon.vue'
import RouteBadge from '@/components/common/RouteBadge.vue'
import { useRoutineStore } from '@/stores/routine'
import { useSearchStore, MY_LOCATION } from '@/stores/search'
import { useToast } from '@/composables/useToast'
import { useAlightWatcher } from '@/composables/useAlightWatcher'
import { useGeolocation } from '@/composables/useGeolocation'
import * as routineApi from '@/api/routine'
import { getRoute } from '@/api/route'
import { koreanDate, clockText, isoToHHMM } from '@/utils/time'
import { isArriving, crowdStyle } from '@/utils/format'

const router = useRouter()
const route = useRoute()
const routines = useRoutineStore()
const search = useSearchStore()
const geo = useGeolocation()
const { toast } = useToast()

const id = computed(() => route.params.routineId)
const status = ref(null) // RoutineStatus
const now = ref(new Date())
const boarded = ref(null) // '탔어요' | '못 탔어요'
const busy = ref(false)
let clock = null
let poll = null

const rt = computed(() => status.value?.routine || null)
const phase = computed(() => status.value?.phase || 'IDLE')
const cands = computed(() => status.value?.candidates || [])
/** 오늘의 대상 경로 */
const targetIt = computed(() => cands.value.find((c) => c.isTarget) || cands.value[0] || null)
/** 대상 경로의 대상 노선 (지하철 시작 경로면 null) */
const target = computed(() => (targetIt.value?.routes || []).find((r) => r.isTarget) || (targetIt.value?.routes || [])[0] || null)
// routes[].arrival 이 NO_BUS 행이면 null 로 취급 (arrivalSec/stopsBefore 가 null)
const arrival = computed(() => (isArriving(target.value?.arrival) ? target.value.arrival : null))
/** 광역버스만 좌석(현재/예측)을 준다 — 일반버스는 혼잡도 */
const isExpress = computed(() => target.value?.typeGroup === 'EXPRESS')
/** 대상 경로 스냅샷(루틴에서) — 승차 정류장 이름·ID */
const targetSnap = computed(() => (rt.value?.itineraries || []).find((it) => String(it.id) === String(status.value?.targetItineraryId)) || rt.value?.itineraries?.[0] || null)
const firstLeg = computed(() => (targetSnap.value?.itinerary?.legs || []).find((l) => l.mode !== 'WALK') || null)
const boardName = computed(() => firstLeg.value?.from?.name || '')
const boardStopId = computed(() => firstLeg.value?.from?.stopId || null)
const hhmm = (v) => (!v ? '--:--' : /^\d{2}:\d{2}$/.test(v) ? v : isoToHHMM(v))
/** 남은 분 — 시안처럼 올림 ("1분 내" 는 그 시각이 될 때까지). now 를 읽어 1초마다 갱신 */
function minsUntil(iso) {
  if (!iso) return null
  return Math.max(0, Math.ceil((new Date(iso).getTime() - now.value.getTime()) / 60000))
}
const departMin = computed(() => minsUntil(status.value?.departBy))
const busMin = computed(() => minsUntil(status.value?.busArrivalAt))
/** 버스 도착 정보를 못 얻은 사유 문구 (arrivalInfo: NO_INFO · CALL_FAILED). 알고 있으면(실시간·시간표 추정) 빈 문자열 */
const arrivalNote = computed(() => ({
  NO_INFO: '버스 도착 정보 없음',
  CALL_FAILED: '버스 도착 정보 호출 실패',
}[status.value?.arrivalInfo] || ''))
/** 탈 것 이름 — 버스면 "버스", 지하철로 시작하는 경로면 "열차" */
const rideWord = computed(() => (target.value ? '버스' : '열차'))

/* ---------- 위젯 단계 ① 출발 전 ② 출발 ~ 탑승 ③ 탑승 시각 후 ---------- */
const stage = computed(() => {
  const t = now.value.getTime()
  const board = status.value?.busArrivalAt ? new Date(status.value.busArrivalAt).getTime() : NaN
  const depart = status.value?.departBy ? new Date(status.value.departBy).getTime() : NaN
  if (['BOARDING_CHECK', 'DONE'].includes(phase.value) || (!Number.isNaN(board) && t >= board)) return 3
  if (['DEPARTED', 'ARRIVING'].includes(phase.value) || (!Number.isNaN(depart) && t >= depart)) return 2
  return 1
})

/* ---------- 노선 띠: 승차 정류장과 그 앞 3정거장 + 버스 아이콘 ---------- */
const routeStops = ref([]) // 대상 노선의 정류장 목록 (RouteStop[])
watch(() => target.value?.routeId, async (rid) => {
  routeStops.value = []
  if (!rid) return
  try {
    routeStops.value = (await getRoute(rid)).stops || []
  } catch (e) {
    /* 정류장 목록을 못 받으면 승차 정류장 하나만 그린다 */
  }
}, { immediate: true })
const stripNames = computed(() => {
  const i = routeStops.value.findIndex((s) => String(s.stopId) === String(boardStopId.value))
  if (i < 0) return [boardName.value || '승차 정류장']
  return routeStops.value.slice(Math.max(0, i - 3), i + 1).map((s) => s.name)
})
// 띠 위 위치(%) — 시안(326px)의 32 / 90 / 298px 를 비율로: 점선 시작 · 첫 정류장 · 승차 정류장
const XF = 10, XA = 27.5, X1 = 91.5
const stripStep = computed(() => (stripNames.value.length > 1 ? (X1 - XA) / (stripNames.value.length - 1) : X1 - XA))
const dotX = (i) => (stripNames.value.length > 1 ? XA + i * stripStep.value : X1)
/** 버스 아이콘 위치(%) — 남은 정거장 수만큼 승차 정류장에서 떨어진다. 띠보다 멀면 왼쪽 점선 구간에 머문다 */
const busX = computed(() => {
  const away = arrival.value?.stopsBefore
  if (away == null) return null
  const shown = stripNames.value.length - 1
  if (away > shown) return XA - Math.min(1, (away - shown) / 2) * (XA - XF)
  return X1 - away * stripStep.value
})

useAlightWatcher(status)

async function load() {
  try {
    status.value = await routines.fetchStatus(id.value)
  } catch (e) {
    if (!status.value) toast(e?.message || '루틴 상태를 불러오지 못했어요')
  }
}
const RESULT = { 탔어요: 'BOARDED', '못 탔어요': 'MISSED' }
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
    load()
  } catch (e) {
    toast(e?.message || '응답 전송에 실패했어요')
  } finally {
    busy.value = false
  }
}
/** ③ 응답 뒤 문구 */
const answered = computed(() => !!boarded.value || phase.value === 'DONE')
const answeredText = computed(() => (boarded.value === '탔어요' ? '탔어요 · 탑승을 기록했어요' : boarded.value === '못 탔어요' ? '못 탔어요 · 기록했어요' : '오늘 루틴을 마쳤어요'))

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
    <div class="row" style="position:relative">
      <button class="iconbtn" aria-label="뒤로 가기" style="margin-left:-12px" @click="router.push('/routines')"><Icon name="back" color="#fff" /></button>
    </div>
    <div class="col" style="position:relative;align-items:center;gap:2px">
      <span style="font-size:15px;font-weight:500;opacity:.8">{{ koreanDate(now) }}</span>
      <span class="num" style="font-size:72px;font-weight:800;letter-spacing:-2px;line-height:1">{{ clockText(now) }}</span>
    </div>

    <!-- 잠금화면 위젯 -->
    <div class="lockw">
      <span class="whead"><img src="/brand/tdy-icon.png" alt="" width="20" height="20" /><b>TDY</b><span>{{ rt?.name || '루틴' }} 루틴</span></span>

      <!-- ③ 탑승 시각 후: 타셨나요? -->
      <div v-if="stage === 3" class="wcard">
        <template v-if="answered">
          <span style="font-size:19px;font-weight:800;letter-spacing:-.3px">{{ answeredText }}</span>
          <span style="font-size:13px;color:var(--sub);line-height:1.5">응답은 좌석 예측 학습에 반영돼요.<template v-if="status?.alarmAt"> 내일 {{ hhmm(status.alarmAt) }}에 다시 알려드릴게요.</template></span>
        </template>
        <template v-else>
          <span class="num" style="font-size:13px;color:var(--sub)">{{ target?.number || targetIt?.summary || '버스' }} · {{ boardName }} {{ hhmm(status?.busArrivalAt) }} 도착 · 타셨나요?</span>
          <div style="display:grid;grid-template-columns:1fr 1fr;gap:10px">
            <button type="button" class="bbtn yes" :disabled="busy" @click="onBoarded('탔어요')">탔어요</button>
            <button type="button" class="bbtn no" :disabled="busy" @click="onBoarded('못 탔어요')">못 탔어요</button>
          </div>
        </template>
      </div>

      <!-- ① 출발 전 · ② 출발 ~ 탑승 -->
      <div v-else class="wcard" style="padding:16px 16px 12px">
        <span class="wtitle">
          <template v-if="!status">불러오는 중</template>
          <template v-else-if="stage === 1">
            <template v-if="departMin == null">{{ arrivalNote || '출발 시각을 계산하는 중' }}</template>
            <template v-else-if="departMin <= 0">지금 출발하세요</template>
            <template v-else><span class="num">{{ departMin }}</span>분 내 출발하세요</template>
          </template>
          <template v-else>
            <template v-if="busMin != null && busMin >= 1"><span class="num">{{ busMin }}</span>분 뒤 {{ rideWord }}가 도착해요</template>
            <template v-else-if="busMin == null && arrivalNote">{{ arrivalNote }}</template>
            <template v-else>{{ rideWord }}가 곧 도착해요</template>
          </template>
        </span>

        <!-- 노선 · 탑승 시각 · 좌석(광역) 또는 혼잡도(일반) -->
        <div class="busrow">
          <RouteBadge v-if="target" :route="target" :size="15" badge-style="padding:6px 10px" />
          <span v-else style="font-size:13px;font-weight:700;max-width:40%" class="ellipsis">{{ targetIt?.summary || '' }}</span>
          <b v-if="status?.busArrivalAt || !arrivalNote" class="num btime">{{ hhmm(status?.busArrivalAt) }}</b>
          <span v-else style="font-size:12px;font-weight:700;color:var(--sub)">{{ status?.arrivalInfo === 'CALL_FAILED' ? '호출 실패' : '도착 정보 없음' }}</span>
          <template v-if="target && isExpress">
            <span class="tile"><small>현재</small><b class="num">{{ arrival?.remainSeat ?? '-' }}</b></span>
            <span class="tile pred"><small>예측</small><b class="num">{{ arrival?.predictedSeat ?? '-' }}</b></span>
          </template>
          <span v-else-if="target" class="tile crowd" :style="{ background: arrival?.congestion ? crowdStyle(arrival.congestion)[0] : '#fff' }"><small>혼잡도</small><b>{{ arrival?.congestion || '-' }}</b></span>
        </div>

        <!-- 노선 띠: 승차 정류장과 그 앞 3정거장. 더 멀리 있는 버스는 왼쪽 점선 구간에 머문다 -->
        <div v-if="target" class="strip" role="img" :aria-label="arrival?.stopsBefore != null ? `${target.number}번 ${arrival.stopsBefore}정거장 전` : `${target.number}번 위치 확인 중`">
          <span class="dash" :style="{ left: XF + '%', width: (XA - XF) + '%' }"></span>
          <span class="line" :style="{ left: XA + '%', right: (100 - X1) + '%' }"></span>
          <span v-if="busX != null" class="line done" :style="{ left: XA + '%', width: Math.max(0, busX - XA) + '%' }"></span>
          <template v-for="(nm, i) in stripNames" :key="i">
            <template v-if="i === stripNames.length - 1">
              <span class="dot mine" :style="{ left: `calc(${dotX(i)}% - 11px)` }"></span>
              <span class="lbl mine" :style="{ left: `calc(${dotX(i)}% - 34px)` }">{{ nm }}</span>
            </template>
            <template v-else>
              <span class="dot" :class="{ passed: busX != null && dotX(i) <= busX + 0.3 }" :style="{ left: `calc(${dotX(i)}% - 6px)` }"></span>
              <span class="lbl" :style="{ left: `calc(${dotX(i)}% - 34px)` }">{{ nm }}</span>
            </template>
          </template>
          <!-- 버스 모양 마커 (옆모습, 오른쪽 = 진행 방향). 차체가 정류장 점을 덮는다 -->
          <span v-if="busX != null" class="bus" :style="{ left: `calc(${busX}% - 28px)` }">
            <svg width="56" height="36" viewBox="0 0 56 36" aria-hidden="true">
              <path d="M6 4h38c4.5 0 7.6 2.6 8.6 7l1.4 7v8.5c0 1.9-1.6 3.5-3.5 3.5H6c-2.2 0-4-1.8-4-4V8c0-2.2 1.8-4 4-4z" fill="#4472B8" stroke="#fff" stroke-width="2" />
              <rect x="7" y="8.5" width="8" height="7.5" rx="1.6" fill="#D4E8FA" /><rect x="17.5" y="8.5" width="8" height="7.5" rx="1.6" fill="#D4E8FA" /><rect x="28" y="8.5" width="8" height="7.5" rx="1.6" fill="#D4E8FA" />
              <path d="M39 8.5h4.6c2 0 3.6 1.3 4.1 3.2l1.2 5.3H39z" fill="#D4E8FA" />
              <rect x="2.8" y="19.5" width="50.4" height="2" fill="#fff" opacity=".55" />
              <rect x="50.5" y="23" width="3" height="3" rx="1" fill="#FFDEB3" />
              <circle cx="14" cy="30" r="4.6" fill="#10294E" stroke="#fff" stroke-width="2" /><circle cx="42" cy="30" r="4.6" fill="#10294E" stroke="#fff" stroke-width="2" />
            </svg>
          </span>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.noti { background: var(--navy); color: #fff; padding: calc(var(--safe-top) + 6px) 16px calc(40px + var(--safe-bottom)); overflow: hidden; }
.blob { position: absolute; border-radius: 50%; opacity: .8; }
.b1 { left: -80px; top: -60px; width: 320px; height: 320px; background: #1B3A6B; }
.b2 { right: -120px; bottom: 80px; width: 380px; height: 380px; background: #163157; }
/* 잠금화면 위젯 — 머리줄(로고·TDY·루틴명) + 흰 카드 */
.lockw { position: relative; margin-top: 36px; display: flex; flex-direction: column; }
.whead { display: flex; align-items: center; gap: 6px; margin: 0 4px 8px; }
.whead img { border-radius: 6px; }
.whead b { font-size: 13px; font-weight: 800; letter-spacing: .2px; }
.whead span { font-size: 12px; opacity: .7; }
.wcard { container-type: inline-size; background: #fff; color: var(--navy); border-radius: 22px; padding: 16px; display: flex; flex-direction: column; gap: 12px; box-shadow: 0 8px 30px rgba(0,0,0,.25); }
.wtitle { font-size: 22px; font-weight: 800; letter-spacing: -.4px; line-height: 1.2; }
/* 노선 · 탑승 시각 · 좌석/혼잡도 */
.busrow { display: flex; align-items: center; gap: 10px; padding: 8px 8px 8px 10px; border-radius: 16px; background: var(--surf); }
.btime { flex: 1; min-width: 0; font-size: 22px; font-weight: 800; line-height: 1.1; white-space: nowrap; }
.tile { display: flex; flex-direction: column; align-items: center; justify-content: center; width: 52px; height: 50px; border-radius: 12px; background: #fff; flex-shrink: 0; }
.tile small { font-size: 10px; color: var(--sub); }
.tile b { font-size: 20px; font-weight: 800; line-height: 1.1; }
.tile.pred { background: var(--accent-soft); }
.tile.pred small { color: var(--navy); }
/* 혼잡도는 글자라 칸을 조금 넓히고 글자를 줄인다 */
.tile.crowd { width: 64px; }
.tile.crowd small { color: var(--navy); opacity: .75; }
.tile.crowd b { font-size: 16px; }
/* 카드가 좁을 때(좁은 PC 패널 등): 탑승 시각이 좌석 칸에 가리지 않게 글자·칸을 조금 줄인다 */
@container (max-width: 300px) {
  .busrow { gap: 8px; }
  .btime { font-size: 18px; }
  .tile { width: 46px; }
  .tile b { font-size: 18px; }
  .tile.crowd { width: 56px; }
  .tile.crowd b { font-size: 14px; }
}
/* 노선 띠 */
.strip { position: relative; height: 92px; margin: 0 -2px; }
.strip .dash { position: absolute; top: 54px; height: 0; border-top: 3px dashed var(--line); }
.strip .line { position: absolute; top: 52px; height: 4px; border-radius: 2px; background: var(--surf2); }
.strip .line.done { background: var(--primary); }
.strip .dot { position: absolute; top: 48px; width: 12px; height: 12px; border-radius: 50%; background: #fff; border: 2px solid var(--primary); }
.strip .dot.passed { background: var(--primary); }
.strip .dot.mine { top: 43px; width: 22px; height: 22px; background: var(--accent); border: 4px solid #fff; box-shadow: 0 0 0 2px var(--navy); }
.strip .lbl { position: absolute; top: 76px; width: 68px; text-align: center; font-size: 10px; color: var(--sub); white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.strip .lbl.mine { font-size: 11px; font-weight: 800; color: var(--navy); }
.strip .bus { position: absolute; top: 19px; width: 56px; height: 36px; filter: drop-shadow(0 3px 4px rgba(16,41,78,.3)); }
/* ③ 탑승 확인 버튼 */
.bbtn { height: 64px; border-radius: 16px; font-size: 17px; font-weight: 800; }
.bbtn.yes { background: var(--primary); color: #fff; }
.bbtn.no { background: var(--surf); color: var(--navy); box-shadow: inset 0 0 0 1.5px var(--line); }
</style>
