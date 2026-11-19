<!-- 루틴 등록·수정 (v3) — 장소 → 장소 + 카카오 경로 선택. **한 화면에 한 단계만** 보여 주는 3단계 화면 (스크롤 대신 [다음]).
     ① 출발·도착 — 칸에 바로 검색어를 치면 아래에 결과(장소·정류장·역). 둘 다 정해져야 [다음]
     ② 탈 노선 — [다음]을 누를 때 경로를 찾아 후보 목록(버스 시작 먼저, 지하철 시작은 구분선 아래 "임시"): 경로 체크 + 버스 구간의 탈 노선 체크
     ③ 이름·희망 탑승 시각 + 도보 보정(±분)·알림 여유·예상 알림(/routines/preview)·요일·위젯/알람 토글 → 저장
     머리에 진행 표시(1/3·2/3·3/3), ← 는 앞 단계로(1단계에서는 목록으로). 수정도 ①부터 연다(장소까지 고칠 수 있게)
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
import { isoToHHMM, minText } from '@/utils/time'
import { legColor } from '@/composables/useItineraryDraw'

const router = useRouter()
const route = useRoute()
const routines = useRoutineStore()
const { toast } = useToast()

const editId = computed(() => (route.params.id ? String(route.params.id) : null))
const edit = computed(() => !!editId.value)

/** 지금 보고 있는 단계 — ① 출발·도착 ② 탈 노선 ③ 이름·탑승 시각·알림 설정 */
const step = ref(1)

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
/* ② 후보 정렬 — 무엇을 아끼고 싶은지로 고른다 (기본: 최소 시간) */
const SORTS = [
  { key: 'time', label: '최소 시간' },
  { key: 'transfer', label: '최소 환승' },
  { key: 'walk', label: '최소 도보' },
]
const sortKey = ref('time')
/** 경로의 도보 시간 합(분) */
const walkMin = (it) => (it.legs || []).filter((l) => l.mode === 'WALK').reduce((s, l) => s + (l.min || 0), 0)
function sortCands(list) {
  const arr = [...list]
  if (sortKey.value === 'transfer') arr.sort((a, b) => a.transfers - b.transfers || a.totalMin - b.totalMin)
  else if (sortKey.value === 'walk') arr.sort((a, b) => walkMin(a) - walkMin(b) || a.totalMin - b.totalMin)
  else arr.sort((a, b) => a.totalMin - b.totalMin || a.transfers - b.transfers)
  return arr
}
const busStart = computed(() => sortCands(candidates.value.filter((it) => it.firstMode !== 'SUBWAY')))
const subwayStart = computed(() => sortCands(candidates.value.filter((it) => it.firstMode === 'SUBWAY')))
const chosenList = computed(() => [...chosen.value.values()])
/** ③ 요약 줄에 보여 줄 "고른 노선 번호" (1004 · 7770) */
const pickedNumbers = computed(() => {
  const out = []
  for (const c of chosenList.value) {
    ;(c.itinerary.legs || []).forEach((l, i) => {
      const sel = (c.selectedRouteIds[String(i)] || []).map(String)
      ;(l.routes || []).forEach((r) => {
        if (sel.includes(String(r.routeId)) && !out.includes(r.number)) out.push(r.number)
      })
    })
  }
  return out
})

/* ---------- ② 경로 찾기 ---------- */
/**
 * @param keepChosen 체크해 둔 경로를 그대로 두고 후보만 새로 받는다 (루틴 수정: 저장한 경로 말고 다른 경로도 보여 주려고).
 *                   새 후보에 없는 저장 경로는 목록 맨 앞에 남겨 둔다
 */
async function findCandidates({ keepChosen = false } = {}) {
  if (!f.value.from || !f.value.to) return toast('출발·도착 장소를 먼저 골라 주세요')
  candLoading.value = true
  try {
    const res = await getCandidates(f.value.from, f.value.to)
    const list = res.itineraries || []
    if (keepChosen && chosen.value.size) {
      const ids = new Set(list.map((it) => String(it.id)))
      const kept = [...chosen.value.values()].map((c) => c.itinerary).filter((it) => !ids.has(String(it.id)))
      candidates.value = [...kept, ...list]
    } else {
      candidates.value = list
      chosen.value = new Map()
    }
    candSource.value = res.source || ''
    candKey.value = placeKey.value
    if (!list.length) toast('경로를 찾지 못했어요')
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

/* ---------- ① 장소 입력 — 칸에 바로 검색어를 치면 아래에 결과가 뜬다 ("출발 선택" 단계 없이) ---------- */
const pickQuery = ref('')
function focusPick(which) {
  if (pickPlace.value === which) return
  pickPlace.value = which
  pickQuery.value = ''
}
function onPickPlace(p) {
  f.value[pickPlace.value] = p
  pickPlace.value = null
  pickQuery.value = ''
}

/* ---------- 단계 이동 — 한 화면에 한 단계만 ---------- */
async function goNext() {
  if (step.value === 1) {
    if (!f.value.from || !f.value.to) return toast('출발·도착을 모두 골라 주세요')
    // 수정으로 들어오면 후보가 "저장된 경로" 뿐이라 다른 경로를 고를 수 없다 → 한 번은 새로 찾되 체크는 유지한다.
    // 장소를 바꿨으면(stale) 체크도 버리고 처음부터 찾는다
    const savedOnly = candSource.value === '저장된 경로'
    if (stale.value || !candidates.value.length || savedOnly) {
      await findCandidates({ keepChosen: !stale.value })
      if (!candidates.value.length) return
    }
    pickPlace.value = null
    step.value = 2
    return
  }
  if (step.value === 2) {
    if (!chosenList.value.length) return toast('탈 노선을 하나 이상 골라 주세요')
    step.value = 3
  }
}
function goBack() {
  if (step.value > 1) {
    step.value -= 1
    return
  }
  router.push('/routines')
}
function onSubmit() {
  if (step.value === 3) save()
  else goNext()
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
</script>

<template>
  <div class="scr">
    <div class="hdr" style="padding-bottom:8px">
      <button class="iconbtn" aria-label="뒤로 가기" @click="goBack"><Icon name="back" /></button>
      <h1>{{ edit ? '루틴 수정' : '루틴 추가' }}</h1>
      <button v-if="edit" type="button" style="margin-left:auto;font-size:13px;font-weight:700;color:var(--navy);background:var(--warn-soft);padding:8px;border-radius:6px" @click="remove">삭제</button>
    </div>
    <!-- 진행 표시 — 지금 몇 번째 단계인지 (1/3 · 2/3 · 3/3) -->
    <div class="row steps3" aria-label="진행 단계">
      <span class="num sno">{{ step }} / 3</span>
      <span v-for="n in 3" :key="n" class="sbar" :class="{ on: step >= n }"></span>
    </div>
    <form class="scroll col" style="gap:14px;padding:6px 20px 8px" @submit.prevent="onSubmit">
      <!-- 2·3단계 머리: 앞 단계에서 정한 것 (시안의 요약 줄) -->
      <div v-if="step > 1" class="row sum">
        <span class="dot8" style="background:#4472B8;flex-shrink:0"></span><span class="ellipsis">{{ f.from?.name }}</span>
        <Icon name="arrow" />
        <span class="dot8" style="background:#FFBE87;flex-shrink:0"></span><span class="ellipsis">{{ f.to?.name }}</span>
        <span v-if="step === 3 && pickedNumbers.length" class="num snum">· {{ pickedNumbers.join(' · ') }}</span>
      </div>
      <!-- ① 출발·도착 — 칸에 바로 입력하면 아래에 결과가 뜬다 -->
      <div v-if="step === 1" class="field">
        <span class="row" style="justify-content:space-between"><span class="qtitle">어디서 어디로 가세요?</span><button type="button" style="font-size:12px;color:var(--primary);font-weight:700" @click="swapPlaces">↕ 바꾸기</button></span>
        <div class="col" style="border:1.5px solid var(--line);border-radius:12px;overflow:hidden">
          <div class="row placerow" :class="{ on: pickPlace === 'from' }" style="border-bottom:1px solid #E8EDF5">
            <span class="dot8" style="background:#4472B8;flex-shrink:0"></span><span class="plabel">출발</span>
            <input :value="pickPlace === 'from' ? pickQuery : f.from?.name || ''" placeholder="출발 장소 · 정류장 · 역 검색" autocomplete="off" @focus="focusPick('from')" @input="pickQuery = $event.target.value" />
            <Icon v-if="f.from && pickPlace !== 'from'" name="check" color="#4472B8" :size="16" />
          </div>
          <div class="row placerow" :class="{ on: pickPlace === 'to' }">
            <span class="dot8" style="background:#FFBE87;flex-shrink:0"></span><span class="plabel">도착</span>
            <input :value="pickPlace === 'to' ? pickQuery : f.to?.name || ''" placeholder="도착 장소 · 정류장 · 역 검색" autocomplete="off" @focus="focusPick('to')" @input="pickQuery = $event.target.value" />
            <Icon v-if="f.to && pickPlace !== 'to'" name="check" color="#4472B8" :size="16" />
          </div>
        </div>
        <PlacePickerSheet v-if="pickPlace" :which="pickPlace" :current="f[pickPlace]" :query="pickQuery" @select="onPickPlace" />
      </div>

      <!-- ② 탈 노선 고르기 -->
      <div v-else-if="step === 2 && candidates.length" class="field" style="gap:8px">
        <span class="qtitle">어떤 버스를 타세요?</span>
        <span class="row" style="justify-content:space-between">
          <span style="font-size:13px;font-weight:700;color:var(--body)">늘 타는 경로 <span style="font-weight:400;color:var(--sub)">· 여러 개 가능</span></span>
          <span style="font-size:11px;color:var(--cap)">{{ chosenList.length }}개 선택 · {{ candSource === 'KAKAO' ? '카카오맵' : candSource }}</span>
        </span>
        <!-- 무엇을 아끼고 싶은지로 후보를 정렬한다 (고른 경로는 그대로 유지) -->
        <div class="row sorts" role="group" aria-label="경로 정렬">
          <button v-for="s in SORTS" :key="s.key" type="button" class="sortchip" :aria-pressed="sortKey === s.key" @click="sortKey = s.key">{{ s.label }}</button>
        </div>
        <p style="font-size:12px;color:var(--sub);line-height:1.5;margin:0">버스 구간에 노선이 여러 개면 <b>타고 싶은 노선</b>을 눌러 고르세요. 실제로는 그중 먼저 오는 버스로 알려드려요.</p>
        <template v-for="(group, gi) in [busStart, subwayStart]" :key="gi">
          <div v-if="gi === 1 && group.length" class="row" style="gap:8px;font-size:12px;color:var(--sub)"><span style="flex:1;height:1px;background:var(--line)"></span>첫 구간이 지하철 · 임시(시간표 기반, 실시간 없음)<span style="flex:1;height:1px;background:var(--line)"></span></div>
          <div v-for="it in group" :key="it.id" class="card cand" :class="{ on: isChosen(it) }">
            <button type="button" class="row" style="gap:10px;text-align:left;width:100%" @click="toggleItinerary(it)">
              <Checkbox :on="isChosen(it)" />
              <span class="col" style="flex:1;min-width:0;gap:2px">
                <span style="display:flex;align-items:baseline;gap:6px"><b class="num" style="font-size:18px;font-weight:800;white-space:nowrap">{{ minText(it.totalMin) }}</b><span style="font-size:12px;color:var(--sub)">· {{ hhmm(it.arriveAt) }} 도착 · 환승 {{ it.transfers }}회 · 도보 {{ walkMin(it) }}분{{ it.fare ? ' · ' + it.fare.toLocaleString() + '원' : '' }}</span></span>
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

      <!-- ③ 루틴 이름 · 탑승 시각 + 알림 설정 -->
      <template v-else-if="step === 3">
        <span class="qtitle">루틴 이름과<br />탑승 시간을 정해주세요</span>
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
    <!-- 버튼은 화면 하단 고정 — 왼쪽 이전(1단계에서는 취소) · 오른쪽 다음/저장 -->
    <div style="flex-shrink:0;display:grid;grid-template-columns:1fr 2fr;gap:10px;padding:12px 20px calc(24px + var(--safe-bottom));border-top:1px solid var(--surf)">
      <button type="button" class="btn s" @click="goBack">{{ step === 1 ? '취소' : '이전' }}</button>
      <button v-if="step === 1" type="button" class="btn p" :disabled="!f.from || !f.to || candLoading" @click="goNext">{{ candLoading ? '경로를 찾는 중…' : '다음' }}</button>
      <button v-else-if="step === 2" type="button" class="btn p" :disabled="!chosenList.length || candLoading" @click="goNext">다음</button>
      <button v-else type="button" class="btn p" :disabled="saving || !chosenList.length" @click="save">{{ saving ? '저장 중…' : edit ? '변경 저장' : '저장' }}</button>
    </div>
  </div>
</template>

<style scoped>
.numbox { height: 48px; padding: 0 10px; border: 1.5px solid var(--line); border-radius: 12px; gap: 4px; }
.numbox input { width: 100%; min-width: 0; border: 0; background: transparent; font-size: 14px; outline: none; }
.optrow { justify-content: space-between; gap: 12px; height: 48px; padding: 0 14px; cursor: pointer; }
.cand { padding: 12px 14px; gap: 6px; border: 1.5px solid transparent; }
.cand.on { border-color: var(--primary); background: #F7FAFF; }
/* ② 경로 정렬 칩 */
.sorts { gap: 6px; flex-wrap: wrap; }
.sortchip { height: 30px; padding: 0 12px; border-radius: 999px; border: 1.5px solid var(--line); background: #fff; font-size: 12.5px; font-weight: 700; color: var(--body); }
.sortchip:hover { background: var(--surf); }
.sortchip[aria-pressed="true"] { background: var(--primary); border-color: var(--primary); color: #fff; }
/* 아직 조건이 안 찬 [다음] 은 회색 (누를 수 있는지 한눈에) */
.btn.p:disabled { background: var(--surf2); color: var(--cap); }
/* 진행 표시 (1/3 · 2/3 · 3/3) */
.steps3 { gap: 8px; padding: 0 20px 10px; }
.sno { font-size: 12px; font-weight: 800; color: var(--primary); flex-shrink: 0; }
.sbar { flex: 1; height: 4px; border-radius: 2px; background: var(--line2); }
.sbar.on { background: var(--primary); }
/* 단계마다 맨 위 한 줄 질문 */
.qtitle { font-size: 19px; font-weight: 800; letter-spacing: -.4px; color: var(--navy); line-height: 1.35; }
/* 2·3단계 머리의 요약 줄 */
.sum { gap: 6px; padding: 9px 12px; border-radius: 10px; background: var(--surf); font-size: 13px; font-weight: 700; color: var(--navy); }
.sum .snum { color: var(--route-red); flex-shrink: 0; }
/* ① 출발·도착 입력 칸 */
.placerow { gap: 10px; height: 48px; padding: 0 14px; background: #fff; }
.placerow.on { background: #F7F7F7; }
.plabel { font-size: 12px; color: var(--sub); width: 36px; flex-shrink: 0; }
.placerow input { flex: 1; min-width: 0; border: 0; background: transparent; outline: none; font-size: 15px; font-weight: 700; }
.placerow input::placeholder { color: #66769A; font-weight: 500; }
</style>
