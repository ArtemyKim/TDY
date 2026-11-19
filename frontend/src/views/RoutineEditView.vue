<!-- 루틴 등록·수정 (v3) — 장소 → 장소 + 카카오 경로 선택.
     ① 출발·도착 장소(장소 검색 패널)  ② "경로 찾기" → 후보 경로 목록(버스 시작 먼저, 지하철 시작은 구분선 아래 "임시"): 경로 체크 + 버스 구간의 탈 노선 체크
     ③ 이름·희망 탑승 시각·도보 보정(±분)·알림 여유·예상 알림(/routines/preview)·요일·위젯/알람 토글
     체크한 경로의 버스 구간에는 "+ 노선 추가"(같은 승·하차 정류장을 지나는 다른 노선, /routes/candidates/legs)로 노선을 더 넣을 수 있다 — 형상은 원래 선 하나.
     저장 시 선택 경로를 스냅샷(itinerary 복사본 + selectedRouteIds)으로 보낸다. 장소를 바꾸면 경로를 다시 찾아야 한다 (FR-06, FR-07, API.md §9) -->
<script setup>
import { ref, computed, watch, onMounted } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import Icon from '@/components/common/Icon.vue'
import Checkbox from '@/components/common/Checkbox.vue'
import TdyToggle from '@/components/common/TdyToggle.vue'
import DayChips from '@/components/common/DayChips.vue'
import Pill from '@/components/common/Pill.vue'
import AlarmPreview from '@/components/routine/AlarmPreview.vue'
import PlacePickerSheet from '@/components/routine/PlacePickerSheet.vue'
import LegList from '@/components/transit/LegList.vue'
import { useRoutineStore } from '@/stores/routine'
import { useToast } from '@/composables/useToast'
import { getCandidates, previewRoutine } from '@/api/routine'
import { getLegCandidates } from '@/api/route'
import RouteBadge from '@/components/common/RouteBadge.vue'
import { daysToFlags, flagsToDays } from '@/utils/format'
import { isoToHHMM } from '@/utils/time'
import { legColor } from '@/composables/useItineraryDraw'

const router = useRouter()
const route = useRoute()
const routines = useRoutineStore()
const { toast } = useToast()

const editId = computed(() => (route.params.id ? String(route.params.id) : null))
const edit = computed(() => !!editId.value)

/** 폼 상태 (RoutineInput) */
const f = ref({
  name: '',
  from: null, // Place { name, lat, lng }
  to: null,
  boardTime: '09:00',
  walkAdjustMin: 0,
  notifyMin: 10,
  days: [true, true, true, true, true, false, false],
  widgetStartTime: '08:30',
  departAlarm: true,
  boardingCheck: true,
  failoverTransit: true,
  alightAlarm: true,
  showOnMap: true,
  enabled: true,
})
const pickPlace = ref(null) // null | 'from' | 'to'
const candidates = ref([]) // Itinerary[] (후보)
const candSource = ref('')
const candLoading = ref(false)
const candKey = ref('') // 후보를 조회한 장소 조합 (바뀌면 다시 찾아야 함)
/** 선택: itinerary.id → { itinerary, selectedRouteIds:{legIdx:[routeId]} } (순서 = 선택 순) */
const chosen = ref(new Map())
const preview = ref(null)
const previewLoading = ref(false)
const saving = ref(false)
const nameEl = ref(null)

const placeKey = computed(() => (f.value.from && f.value.to ? `${f.value.from.lat},${f.value.from.lng}>${f.value.to.lat},${f.value.to.lng}` : ''))
const stale = computed(() => !!placeKey.value && candKey.value !== placeKey.value) // 장소가 바뀌어 경로를 다시 찾아야 함
const busStart = computed(() => candidates.value.filter((it) => it.firstMode !== 'SUBWAY'))
const subwayStart = computed(() => candidates.value.filter((it) => it.firstMode === 'SUBWAY'))
const chosenList = computed(() => [...chosen.value.values()])

/* ---------- ② 경로 찾기 ---------- */
async function findCandidates() {
  if (!f.value.from || !f.value.to) return toast('출발·도착 장소를 먼저 골라 주세요')
  candLoading.value = true
  try {
    const res = await getCandidates(f.value.from, f.value.to)
    candidates.value = res.itineraries || []
    candSource.value = res.source || ''
    candKey.value = placeKey.value
    chosen.value = new Map()
    if (!candidates.value.length) toast('경로를 찾지 못했어요')
  } catch (e) {
    toast(e?.message || '경로를 찾지 못했어요')
  } finally {
    candLoading.value = false
  }
}
/** 첫 버스 구간의 매칭된 노선 ID 들 (기본 선택 = 전부) */
function defaultSelection(it) {
  const sel = {}
  ;(it.legs || []).forEach((l, i) => {
    if (l.mode !== 'BUS') return
    const ids = (l.routes || []).filter((r) => r.routeId).map((r) => String(r.routeId))
    if (ids.length) sel[String(i)] = ids
  })
  return sel
}
const isChosen = (it) => chosen.value.has(it.id)
function toggleItinerary(it) {
  const m = new Map(chosen.value)
  if (m.has(it.id)) m.delete(it.id)
  else {
    const first = (it.legs || []).find((l) => l.mode !== 'WALK')
    if (first?.mode === 'BUS' && !(first.routes || []).some((r) => r.routeId)) return toast('첫 버스 구간의 노선이 우리 데이터에 없어 알림을 계산할 수 없어요')
    // 복사본을 넣어 "+ 노선 추가" 로 수정해도 후보 목록 원본은 그대로
    m.set(it.id, { itinerary: JSON.parse(JSON.stringify(it)), selectedRouteIds: defaultSelection(it) })
  }
  chosen.value = m
}
/* ---------- ② "+ 노선 추가": 같은 승·하차 정류장을 지나는 다른 노선 ---------- */
const addPick = ref(null) // { itId, legIdx, list: LegRoute[], loading }
async function openAddRoute(it, { legIdx, leg }) {
  const c = chosen.value.get(it.id)
  if (!c) return
  addPick.value = { itId: it.id, legIdx, list: [], loading: true }
  try {
    const have = new Set((c.itinerary.legs[legIdx].routes || []).map((r) => String(r.routeId)))
    const list = await getLegCandidates(leg.from.stopId, leg.to.stopId)
    addPick.value.list = (list || []).filter((r) => !have.has(String(r.routeId)))
  } catch (e) {
    toast(e?.message || '추가할 노선을 찾지 못했어요')
    addPick.value = null
  } finally {
    if (addPick.value) addPick.value.loading = false
  }
}
function addRoute(r) {
  const p = addPick.value
  const c = p && chosen.value.get(p.itId)
  if (!c) return
  const leg = c.itinerary.legs[p.legIdx]
  leg.routes = [...(leg.routes || []), { ...r, arrival: null, predictedSeat: null }]
  const key = String(p.legIdx)
  c.selectedRouteIds = { ...c.selectedRouteIds, [key]: [...(c.selectedRouteIds[key] || []), String(r.routeId)] }
  p.list = p.list.filter((x) => String(x.routeId) !== String(r.routeId))
  chosen.value = new Map(chosen.value)
  toast(`${r.number}번을 이 구간에 추가했어요`)
}
/** 화면에 그릴 경로: 체크된 경로는 수정된 복사본, 아니면 후보 원본 */
const shownIt = (it) => chosen.value.get(it.id)?.itinerary || it
function toggleRoute(it, { legIdx, route }) {
  const c = chosen.value.get(it.id)
  if (!c) return toggleItinerary(it)
  const key = String(legIdx)
  const cur = (c.selectedRouteIds[key] || []).map(String)
  const id = String(route.routeId)
  const next = cur.includes(id) ? cur.filter((x) => x !== id) : [...cur, id]
  if (!next.length) return toast('구간마다 노선을 하나 이상 남겨 주세요')
  c.selectedRouteIds = { ...c.selectedRouteIds, [key]: next }
  chosen.value = new Map(chosen.value)
}
function segs(it) {
  return (it.legs || []).map((l) => ({ grow: Math.max(1, (l.min || 1) / 4), color: legColor(l) }))
}
const hhmm = (iso) => (/^\d{2}:\d{2}$/.test(iso || '') ? iso : isoToHHMM(iso))

/* ---------- ③ 예상 알림 미리보기 (400ms 디바운스) ---------- */
let pvTimer = null
watch(
  () => [chosenList.value.map((c) => c.itinerary.id + JSON.stringify(c.selectedRouteIds)).join('|'), f.value.boardTime, f.value.walkAdjustMin, f.value.notifyMin],
  () => {
    clearTimeout(pvTimer)
    if (!chosenList.value.length || !f.value.boardTime) {
      preview.value = null
      return
    }
    previewLoading.value = true
    pvTimer = setTimeout(async () => {
      try {
        preview.value = await previewRoutine(toInput(f.value.name || '미리보기'))
      } catch (e) {
        preview.value = null
      } finally {
        previewLoading.value = false
      }
    }, 400)
  },
)

/* ---------- ① 장소 선택 ---------- */
function openPick(which) {
  pickPlace.value = pickPlace.value === which ? null : which
}
function onPickPlace(p) {
  f.value[pickPlace.value] = p
  pickPlace.value = null
}
function swapPlaces() {
  const a = f.value.from
  f.value.from = f.value.to
  f.value.to = a
}

/* ---------- 저장 · 삭제 ---------- */
function toInput(name) {
  const v = f.value
  return {
    name: (name ?? v.name).trim(),
    from: v.from,
    to: v.to,
    itineraries: chosenList.value.map((c) => ({ itinerary: c.itinerary, selectedRouteIds: c.selectedRouteIds })),
    boardTime: v.boardTime,
    walkAdjustMin: Number(v.walkAdjustMin) || 0,
    notifyMin: Number(v.notifyMin) || 0,
    days: flagsToDays(v.days),
    widgetStartTime: v.widgetStartTime,
    departAlarm: v.departAlarm,
    boardingCheck: v.boardingCheck,
    failoverTransit: v.failoverTransit,
    alightAlarm: v.alightAlarm,
    showOnMap: v.showOnMap,
    enabled: v.enabled,
  }
}
async function save() {
  const v = f.value
  if (!v.name.trim()) {
    toast('루틴 이름을 입력해 주세요')
    nameEl.value?.focus()
    return
  }
  if (!v.from || !v.to) return toast('출발·도착 장소를 골라 주세요')
  if (stale.value) return toast('장소가 바뀌었어요. 경로를 다시 찾아 주세요')
  if (!chosenList.value.length) return toast('경로를 하나 이상 골라 주세요')
  if (!v.days.some(Boolean)) return toast('반복 요일을 하나 이상 골라 주세요')
  saving.value = true
  try {
    const saved = await routines.save(editId.value, toInput())
    toast(edit.value ? '루틴을 저장했어요' : `"${saved.name}" 루틴을 추가했어요 · ${saved.alarmTime || ''} 알림`)
    router.replace('/routines')
  } catch (e) {
    toast(e?.code === 'ROUTINE_NO_ROUTE' ? '선택한 경로의 노선을 우리 데이터에서 찾지 못했어요' : e?.message || '저장에 실패했어요')
  } finally {
    saving.value = false
  }
}
async function remove() {
  try {
    await routines.remove(editId.value)
    toast('루틴을 삭제했어요')
    router.replace('/routines')
  } catch (e) {
    toast(e?.message || '삭제에 실패했어요')
  }
}

onMounted(async () => {
  if (!routines.loaded) await routines.load().catch(() => {})
  if (edit.value) {
    const r = routines.byId(editId.value)
    if (!r) {
      toast('루틴을 찾지 못했어요')
      return router.replace('/routines')
    }
    f.value = {
      name: r.name,
      from: r.from,
      to: r.to,
      boardTime: r.boardTime,
      walkAdjustMin: r.walkAdjustMin || 0,
      notifyMin: r.notifyMin,
      days: daysToFlags(r.days),
      widgetStartTime: r.widgetStartTime || '08:30',
      departAlarm: r.departAlarm !== false,
      boardingCheck: r.boardingCheck !== false,
      failoverTransit: r.failoverTransit !== false,
      alightAlarm: r.alightAlarm !== false,
      showOnMap: r.showOnMap !== false,
      enabled: r.enabled !== false,
    }
    // 저장된 스냅샷을 후보 목록 겸 선택 상태로 (다시 찾기 전까지는 재조회 없음)
    const snaps = (r.itineraries || []).filter((it) => it.itinerary)
    candidates.value = snaps.map((it) => it.itinerary)
    candKey.value = placeKey.value
    candSource.value = '저장된 경로'
    chosen.value = new Map(snaps.map((it) => [it.itinerary.id, { itinerary: JSON.parse(JSON.stringify(it.itinerary)), selectedRouteIds: { ...(it.selectedRouteIds || {}) } }]))
  }
})
const placeBtn = (active) => `gap:10px;height:48px;padding:0 14px;text-align:left;background:${active ? '#F7F7F7' : '#fff'}`
</script>

<template>
  <div class="scr">
    <div class="hdr" style="padding-bottom:8px">
      <button class="iconbtn" aria-label="뒤로 가기" @click="router.push('/routines')"><Icon name="back" /></button>
      <h1>{{ edit ? '루틴 수정' : '루틴 추가' }}</h1>
      <button v-if="edit" type="button" style="margin-left:auto;font-size:13px;font-weight:700;color:var(--navy);background:var(--warn-soft);padding:8px;border-radius:6px" @click="remove">삭제</button>
    </div>
    <form class="scroll col" style="gap:14px;padding:6px 20px 8px" @submit.prevent="save">
      <!-- ① 장소 -->
      <div class="field">
        <span class="row" style="justify-content:space-between"><span style="font-size:13px;font-weight:700;color:var(--body)">① 어디서 어디로</span><button type="button" style="font-size:12px;color:var(--primary);font-weight:700" @click="swapPlaces">↕ 바꾸기</button></span>
        <div class="col" style="border:1.5px solid var(--line);border-radius:12px;overflow:hidden">
          <button type="button" class="row" :style="placeBtn(pickPlace === 'from') + ';border-bottom:1px solid #E8EDF5'" @click="openPick('from')">
            <span class="dot8" style="background:#4472B8"></span><span style="font-size:12px;color:var(--sub);width:36px;flex-shrink:0">출발</span>
            <span class="ellipsis" style="flex:1;font-size:15px;font-weight:700" :style="f.from ? '' : 'color:#66769A;font-weight:500'">{{ f.from?.name || '출발 장소 선택 (집 등)' }}</span><Icon name="chev" />
          </button>
          <button type="button" class="row" :style="placeBtn(pickPlace === 'to')" @click="openPick('to')">
            <span class="dot8" style="background:#FFBE87"></span><span style="font-size:12px;color:var(--sub);width:36px;flex-shrink:0">도착</span>
            <span class="ellipsis" style="flex:1;font-size:15px;font-weight:700" :style="f.to ? '' : 'color:#66769A;font-weight:500'">{{ f.to?.name || '도착 장소 선택 (회사 등)' }}</span><Icon name="chev" />
          </button>
        </div>
        <PlacePickerSheet v-if="pickPlace" :which="pickPlace" :current="f[pickPlace]" @select="onPickPlace" />
        <button type="button" class="btn p" style="height:46px;border-radius:12px;font-size:14px" :disabled="candLoading || !f.from || !f.to" @click="findCandidates">
          {{ candLoading ? '경로를 찾는 중…' : stale || candidates.length ? '경로 찾기' : '② 경로 찾기' }}
        </button>
      </div>

      <!-- ② 후보 경로 -->
      <div v-if="candidates.length && !stale" class="field" style="gap:8px">
        <span class="row" style="justify-content:space-between">
          <span style="font-size:13px;font-weight:700;color:var(--body)">② 늘 타는 경로 선택 <span style="font-weight:400;color:var(--sub)">· 여러 개 가능</span></span>
          <span style="font-size:11px;color:var(--cap)">{{ chosenList.length }}개 선택 · {{ candSource === 'KAKAO' ? '카카오맵' : candSource }}</span>
        </span>
        <p style="font-size:12px;color:var(--sub);line-height:1.5;margin:0">버스 구간에 노선이 여러 개면 <b>타고 싶은 노선</b>을 눌러 고르세요. 실제로는 그중 먼저 오는 버스로 알려드려요.</p>
        <template v-for="(group, gi) in [busStart, subwayStart]" :key="gi">
          <div v-if="gi === 1 && group.length" class="row" style="gap:8px;font-size:12px;color:var(--sub)"><span style="flex:1;height:1px;background:var(--line)"></span>첫 구간이 지하철 · 임시(시간표 기반, 실시간 없음)<span style="flex:1;height:1px;background:var(--line)"></span></div>
          <div v-for="it in group" :key="it.id" class="card cand" :class="{ on: isChosen(it) }">
            <button type="button" class="row" style="gap:10px;text-align:left;width:100%" @click="toggleItinerary(it)">
              <Checkbox :on="isChosen(it)" />
              <span class="col" style="flex:1;min-width:0;gap:2px">
                <span style="display:flex;align-items:baseline;gap:6px"><b class="num" style="font-size:18px;font-weight:800">{{ it.totalMin }}</b><span style="font-size:12px;color:var(--sub)">분 · {{ hhmm(it.arriveAt) }} 도착 · 환승 {{ it.transfers }}회{{ it.fare ? ' · ' + it.fare.toLocaleString() + '원' : '' }}</span></span>
                <span class="row" style="gap:3px;height:8px"><span v-for="(s, i) in segs(it)" :key="i" :style="`flex-grow:${s.grow};height:100%;border-radius:4px;background:${s.color}`"></span></span>
              </span>
              <Pill v-if="it.tag" :bg="it.tag === '우회 추천' ? '#E7DFF8' : '#DCE3F0'" :color="it.tag === '우회 추천' ? '#5B3FA6' : '#4472B8'" pill-style="padding:3px 8px;flex-shrink:0">{{ it.tag }}</Pill>
            </button>
            <LegList :legs="shownIt(it).legs" compact :select-mode="isChosen(it)" :selected="chosen.get(it.id)?.selectedRouteIds || {}" @toggle-route="toggleRoute(it, $event)" @add-route="openAddRoute(it, $event)" />
            <!-- 노선 추가 패널: 같은 승·하차 정류장을 순서대로 지나는 우리 DB 노선 -->
            <div v-if="addPick && addPick.itId === it.id" class="col" style="gap:6px;padding:10px 12px;border-radius:10px;background:var(--surf)">
              <span class="row" style="justify-content:space-between;font-size:12px;color:var(--sub)"><span>{{ shownIt(it).legs[addPick.legIdx]?.from?.name }} → {{ shownIt(it).legs[addPick.legIdx]?.to?.name }} 를 지나는 다른 노선</span><button type="button" style="font-weight:700;color:var(--primary)" @click="addPick = null">닫기</button></span>
              <div v-if="addPick.loading" style="font-size:12px;color:var(--sub)">찾는 중…</div>
              <div v-else-if="!addPick.list.length" style="font-size:12px;color:var(--sub)">추가할 수 있는 노선이 더 없어요</div>
              <div v-else style="display:flex;flex-wrap:wrap;gap:6px">
                <button v-for="r in addPick.list" :key="r.routeId" type="button" class="row" style="gap:6px;height:30px;padding:0 10px 0 6px;border-radius:999px;background:#fff;border:1px solid var(--line);font-size:12px" @click="addRoute(r)">
                  <RouteBadge :route="r" :size="11" /><span style="color:var(--body)">{{ r.type }}</span><span style="color:var(--primary);font-weight:700">+</span>
                </button>
              </div>
              <span style="font-size:11px;color:var(--cap)">추가한 노선도 알림·좌석 계산에 들어가요. 지도의 선은 원래 경로 하나로 그려져요.</span>
            </div>
          </div>
        </template>
      </div>
      <div v-else-if="stale && candidates.length" style="padding:14px;border-radius:12px;background:var(--surf);font-size:13px;color:var(--sub);line-height:1.5">장소가 바뀌었어요. 위의 "경로 찾기"를 눌러 주세요.</div>

      <!-- ③ 설정 -->
      <template v-if="chosenList.length">
        <span style="font-size:13px;font-weight:700;color:var(--body)">③ 알림 설정</span>
        <div class="field"><label for="rname">루틴 이름</label><input id="rname" ref="nameEl" v-model="f.name" class="inp" placeholder="예: 출근" style="height:48px" autocomplete="off" /></div>
        <div style="display:grid;grid-template-columns:repeat(3,minmax(0,1fr));gap:8px">
          <div class="field"><label for="rboard" style="font-size:12px">희망 탑승</label><input id="rboard" v-model="f.boardTime" class="inp num" type="time" @click="$event.target.showPicker?.()" style="height:48px;padding:0 10px;font-size:14px" /></div>
          <div class="field"><label for="rwalk" style="font-size:12px">도보 보정</label><div class="row numbox"><input id="rwalk" v-model="f.walkAdjustMin" type="number" min="-60" max="120" /><span style="font-size:12px;color:var(--sub)">±분</span></div></div>
          <div class="field"><label for="rlead" style="font-size:12px">알림 여유시간</label><div class="row numbox"><input id="rlead" v-model="f.notifyMin" type="number" min="0" /><span style="font-size:12px;color:var(--sub)">분</span></div></div>
        </div>
        <p style="font-size:11px;color:var(--cap);margin:-6px 0 0;line-height:1.5">도보 시간은 카카오 도보 경로 값이 기본이고, 빨리/늦게 걷는 만큼 ± 로 보정해요. 지하철 시작 경로의 열차 시각은 배차 간격 가정(임시)이에요.</p>
        <AlarmPreview :preview="preview" :board-time="f.boardTime" :walk-adjust-min="f.walkAdjustMin" :notify-min="f.notifyMin" :loading="previewLoading" />

        <div class="field" style="gap:8px"><span style="font-size:13px;font-weight:700;color:var(--body)">반복 요일</span><DayChips v-model="f.days" /></div>

        <div class="field" style="gap:8px">
          <span style="font-size:13px;font-weight:700;color:var(--body)">위젯 · 알람</span>
          <div class="col" style="border:1.5px solid var(--line);border-radius:12px;overflow:hidden">
            <div class="row optrow" style="border-bottom:1px solid #E8EDF5">
              <label for="rwidget" class="col" style="gap:1px"><span style="font-size:14px;font-weight:500">위젯 표시 시작</span><span style="font-size:11px;color:var(--sub)">이 시각부터 잠금화면에 도착·좌석 표시</span></label>
              <input id="rwidget" v-model="f.widgetStartTime" type="time" class="num" @click="$event.target.showPicker?.()" style="height:34px;padding:0 8px;border:1.5px solid var(--line);border-radius:8px;font-size:13px;background:#fff" />
            </div>
            <div class="row optrow" role="button" tabindex="0" style="border-bottom:1px solid #E8EDF5;text-align:left" @click="f.departAlarm = !f.departAlarm">
              <span class="col" style="gap:1px"><span style="font-size:14px;font-weight:500">출발 알람</span><span style="font-size:11px;color:var(--sub)">알림 시각에 소리·진동</span></span>
              <TdyToggle v-model="f.departAlarm" label="출발 알람" />
            </div>
            <div class="row optrow" role="button" tabindex="0" style="border-bottom:1px solid #E8EDF5;text-align:left" @click="f.boardingCheck = !f.boardingCheck">
              <span class="col" style="gap:1px"><span style="font-size:14px;font-weight:500">탑승 확인</span><span style="font-size:11px;color:var(--sub)">도착 시 탑승 여부 확인 · 예측 학습에 사용</span></span>
              <TdyToggle v-model="f.boardingCheck" label="탑승 확인" />
            </div>
            <div class="row optrow" role="button" tabindex="0" style="border-bottom:1px solid #E8EDF5;text-align:left" @click="f.failoverTransit = !f.failoverTransit">
              <span class="col" style="gap:1px"><span style="font-size:14px;font-weight:500">못 타면 대안 경로</span><span style="font-size:11px;color:var(--sub)">놓쳤을 때 현재 위치에서 도착지까지 경로 안내</span></span>
              <TdyToggle v-model="f.failoverTransit" label="대안 경로" />
            </div>
            <div class="row optrow" role="button" tabindex="0" style="border-bottom:1px solid #E8EDF5;text-align:left" @click="f.showOnMap = !f.showOnMap">
              <span class="col" style="gap:1px"><span style="font-size:14px;font-weight:500">지도에 항상 표시</span><span style="font-size:11px;color:var(--sub)">지도 메인에 이 루틴의 경로를 늘 그려 둠</span></span>
              <TdyToggle v-model="f.showOnMap" label="지도에 항상 표시" />
            </div>
            <div class="row optrow" role="button" tabindex="0" style="text-align:left" @click="f.alightAlarm = !f.alightAlarm">
              <span class="col" style="gap:1px"><span style="font-size:14px;font-weight:500">하차 알림</span><span style="font-size:11px;color:var(--sub)">마지막 하차 정류장 300m 앞에서 "다음 정류장에서 내리세요"</span></span>
              <TdyToggle v-model="f.alightAlarm" label="하차 알림" />
            </div>
          </div>
        </div>
      </template>
    </form>
    <div style="flex-shrink:0;display:grid;grid-template-columns:1fr 2fr;gap:10px;padding:12px 20px calc(24px + var(--safe-bottom));border-top:1px solid var(--surf)">
      <button type="button" class="btn s" @click="router.push('/routines')">취소</button>
      <button type="button" class="btn p" :disabled="saving || !chosenList.length" @click="save">{{ saving ? '저장 중…' : edit ? '변경 저장' : '루틴 저장' }}</button>
    </div>
  </div>
</template>

<style scoped>
.numbox { height: 48px; padding: 0 10px; border: 1.5px solid var(--line); border-radius: 12px; gap: 4px; }
.numbox input { width: 100%; min-width: 0; border: 0; background: transparent; font-size: 14px; outline: none; }
.optrow { justify-content: space-between; gap: 12px; height: 48px; padding: 0 14px; cursor: pointer; }
.cand { padding: 12px 14px; gap: 6px; border: 1.5px solid transparent; }
.cand.on { border-color: var(--primary); background: #F7FAFF; }
</style>
