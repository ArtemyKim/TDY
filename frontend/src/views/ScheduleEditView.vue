<!-- 일정 추가/수정 — 프로토타입(일정 스케줄러)의 설정 행(그룹) 폼을 따른다.
     ① 제목 + 색  ② 출발·도착 장소(루틴과 같은 PlacePickerSheet) · 날짜 · 출발 시각  ③ 경로 찾기 → 하나 선택
     ④ 미리 알림 · 출발 알림(나갈 시각보다 n분 먼저) · 알림 받기
     저장 구조는 기존 그대로(출발·도착·출발 시각·경로 스냅샷). 계정별 서버 저장(stores/schedule.js, /api/schedules), 경로는 선택 시점 스냅샷을 지도에 그린다 (FR-02 재사용) -->
<script setup>
import { ref, computed, onMounted } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import Icon from '@/components/common/Icon.vue'
import Pill from '@/components/common/Pill.vue'
import Checkbox from '@/components/common/Checkbox.vue'
import TdyToggle from '@/components/common/TdyToggle.vue'
import LegList from '@/components/transit/LegList.vue'
import PlacePickerSheet from '@/components/routine/PlacePickerSheet.vue'
import { useScheduleStore, SCHEDULE_COLORS, PRE_OPTIONS, preText } from '@/stores/schedule'
import { useToast } from '@/composables/useToast'
import { findTransitRoutes } from '@/api/transit'
import { isoToHHMM, todayISO, minText } from '@/utils/time'
import { legColor } from '@/composables/useItineraryDraw'
import { links, syncScheduleAll, removeFromCalendars } from '@/composables/calendars'

const router = useRouter()
const route = useRoute()
const schedules = useScheduleStore()
const { toast } = useToast()

const editId = computed(() => (route.params.id ? String(route.params.id) : null))
const edit = computed(() => !!editId.value)
const today = todayISO()

const f = ref({
  title: '',
  color: SCHEDULE_COLORS[0],
  on: true,
  date: typeof route.query.date === 'string' && route.query.date ? route.query.date : today,
  time: '09:00',
  from: null,
  to: null,
  itinerary: null,
  source: '',
  pre: null,
  lead: 5,
  src: '직접',
})
const pickPlace = ref(null) // 'from' | 'to' | null — 열려 있는 장소 선택
const candidates = ref([])
const candLoading = ref(false)
const candKey = ref('')
const placeKey = computed(() => (f.value.from && f.value.to ? `${f.value.from.lat},${f.value.from.lng}>${f.value.to.lat},${f.value.to.lng}` : ''))
const stale = computed(() => !!placeKey.value && candKey.value !== placeKey.value)

/* ---------- 날짜 표시 ---------- */
const DOW = ['일', '월', '화', '수', '목', '금', '토']
const dateText = computed(() => {
  if (!f.value.date) return '선택'
  const d = new Date(f.value.date + 'T00:00:00')
  const diff = Math.round((d - new Date(today + 'T00:00:00')) / 86400000)
  const base = `${d.getMonth() + 1}월 ${d.getDate()}일 (${DOW[d.getDay()]})`
  return diff === 0 ? `오늘 · ${base}` : diff === 1 ? `내일 · ${base}` : base
})

/* ---------- 장소 ---------- */
function openPick(which) { pickPlace.value = pickPlace.value === which ? null : which }
function onPickPlace(p) { f.value[pickPlace.value] = p; pickPlace.value = null }
function swapPlaces() { const a = f.value.from; f.value.from = f.value.to; f.value.to = a }

/* ---------- 경로 찾기 (출발 날짜·시각 기준) ---------- */
async function findCandidates() {
  if (!f.value.from || !f.value.to) return toast('출발·도착 장소를 먼저 골라 주세요')
  candLoading.value = true
  try {
    const departAt = `${f.value.date}T${f.value.time}:00+09:00`
    const res = await findTransitRoutes({ start: f.value.from, end: f.value.to, departAt })
    candidates.value = res.itineraries || []
    f.value.source = res.source || ''
    candKey.value = placeKey.value
    f.value.itinerary = null
    if (!candidates.value.length) toast('경로를 찾지 못했어요')
  } catch (e) {
    toast(e?.message || '경로를 찾지 못했어요')
  } finally {
    candLoading.value = false
  }
}
const isChosen = (it) => f.value.itinerary && f.value.itinerary.id === it.id
function choose(it) { f.value.itinerary = isChosen(it) ? null : JSON.parse(JSON.stringify(it)) }
function segs(it) { return (it.legs || []).map((l) => ({ grow: Math.max(1, (l.min || 1) / 4), color: legColor(l) })) }
const hhmm = (iso) => (/^\d{2}:\d{2}$/.test(iso || '') ? iso : isoToHHMM(iso))
const routeLabel = computed(() => (candLoading.value ? '경로를 찾는 중…' : stale.value || candidates.value.length ? '경로 찾기' : '경로 찾기'))

/* ---------- 알림 ---------- */
const setOn = (v) => { f.value.on = v }
const stepLead = (d) => { f.value.lead = Math.max(0, Math.min(120, (Number(f.value.lead) || 0) + d)) }
const onPreChange = (e) => { const v = e.target.value; f.value.pre = v === '' ? null : Number(v) }
/** 나갈 시각(출발 시각) 기준으로 알림 시각 미리보기 */
const alarmPreview = computed(() => {
  if (!f.value.time) return ''
  const [h, m] = f.value.time.split(':').map(Number)
  const t = h * 60 + m - (Number(f.value.lead) || 0)
  const mm = ((t % 1440) + 1440) % 1440
  return `${String(Math.floor(mm / 60)).padStart(2, '0')}:${String(mm % 60).padStart(2, '0')}`
})

/* ---------- 저장 ---------- */
const canSave = computed(() => !!(f.value.date && f.value.time && f.value.from && f.value.to))
/* ---------- 외부 캘린더(구글·톡캘린더)에도 등록 — 연결한 적이 있는 캘린더만. 그 캘린더에서 가져온 일정은 원본을 건드리지 않으므로 뺀다 ---------- */
const calOn = ref(Object.fromEntries(links.map((l) => [l.key, l.connected.value]))) // 새 일정은 켠 채로 시작. 수정은 onMounted 에서 "이미 등록했는지"로 맞춘다
const calLinks = computed(() => links.filter((l) => l.connected.value && l.writable(f.value)))

const saving = ref(false)
async function save() {
  if (!canSave.value) return toast('날짜·시각·출발·도착을 채워 주세요')
  if (!f.value.itinerary) return toast('경로를 하나 골라 주세요')
  if (saving.value) return
  const title = f.value.title.trim() || `${f.value.to.name} 가기`
  saving.value = true
  try {
    const saved = await schedules.save({ ...f.value, title, lead: Number(f.value.lead) || 0, id: editId.value || undefined })
    const done = edit.value ? '일정을 수정했어요' : '일정을 추가했어요'
    const next = `/schedules/${saved.id}/map`
    // 외부 캘린더 반영: 로그인이 끊겨 있으면 그 로그인에 다녀온 뒤(캘린더 연동 화면이 처리) next 로 돌아온다
    const wants = Object.fromEntries(calLinks.value.map((l) => [l.key, !!calOn.value[l.key]]))
    const g = await syncScheduleAll(saved, wants, next)
    toast(done + g.note)
    if (!g.redirect) router.replace(next)
  } catch (e) {
    toast(e?.message || '일정을 저장하지 못했어요')
  } finally {
    saving.value = false
  }
}
async function remove() {
  if (!edit.value) return
  const s = schedules.get(editId.value)
  if (!s) return
  try {
    await schedules.remove(editId.value)
  } catch (e) {
    return toast(e?.message || '일정을 삭제하지 못했어요')
  }
  const g = await removeFromCalendars(s) // 우리가 구글·톡캘린더에 등록했던 일정이면 거기서도 지운다
  toast(`"${s.title || s.to?.name}" 일정을 삭제했어요${g.note}`, { actionLabel: '되돌리기', onAction: () => g.undo().catch(() => toast('되돌리지 못했어요')) })
  router.replace(`/schedules?date=${s.date}`)
}
function cancel() { router.push(`/schedules?date=${f.value.date || today}`) }

onMounted(async () => {
  if (!edit.value) return
  try { await schedules.ensureLoaded() } catch (e) { /* 아래에서 "찾을 수 없어요" */ }
  const s = schedules.get(editId.value)
  if (!s) { toast('일정을 찾을 수 없어요'); return router.replace('/schedules') }
  f.value = { ...f.value, ...s, title: s.title || '' }
  calOn.value = Object.fromEntries(links.map((l) => [l.key, l.writable(s) && !!s[l.idField]]))
  if (s.itinerary) { candidates.value = [s.itinerary]; candKey.value = placeKey.value }
})
</script>

<template>
  <div class="scr gray">
    <!-- 머리: 취소 · 제목 · 저장 -->
    <div class="row topbar">
      <button type="button" class="tb" @click="cancel">취소</button>
      <span style="font-size:16px;font-weight:800">{{ edit ? '일정 수정' : '새 일정' }}</span>
      <button type="button" class="tb save" :disabled="!canSave || !f.itinerary || saving" @click="save">저장</button>
    </div>

    <form class="scroll col" style="gap:12px;padding:2px 16px 24px" @submit.prevent="save">
      <!-- ① 제목 + 색 -->
      <div class="sgrp" style="padding:14px 16px 12px;gap:12px">
        <input v-model="f.title" class="title" placeholder="제목 (비우면 도착지 이름)" maxlength="40" aria-label="일정 제목" />
        <div class="row" style="gap:10px">
          <button v-for="c in SCHEDULE_COLORS" :key="c" type="button" class="cdot" :aria-pressed="f.color === c" aria-label="색상" :style="`background:${c};box-shadow:${f.color === c ? `0 0 0 2px #fff, 0 0 0 4px ${c}` : 'none'}`" @click="f.color = c"></button>
          <Pill v-if="f.src === 'google' || f.src === 'kakao'" bg="#DCE3F0" color="#4472B8" pill-style="margin-left:auto;padding:3px 8px">{{ f.src === 'google' ? 'Google 캘린더' : '톡캘린더' }}</Pill>
        </div>
      </div>

      <!-- ② 어디서 어디로 · 언제 -->
      <div class="sgrp">
        <button type="button" class="srw" :class="{ open: pickPlace === 'from' }" @click="openPick('from')">
          <span class="dot8" style="background:#4472B8"></span><span class="sl">출발</span>
          <span class="sv" :class="{ set: f.from }">{{ f.from?.name || '선택' }}</span><Icon name="chev" color="#B8C5DA" :size="16" />
        </button>
        <div v-if="pickPlace === 'from'" class="pickwrap"><PlacePickerSheet which="from" :current="f.from" @select="onPickPlace" /></div>
        <button type="button" class="srw" :class="{ open: pickPlace === 'to' }" @click="openPick('to')">
          <span class="dot8" style="background:#FFBE87"></span><span class="sl">도착</span>
          <span class="sv" :class="{ set: f.to }">{{ f.to?.name || '선택' }}</span><Icon name="chev" color="#B8C5DA" :size="16" />
        </button>
        <div v-if="pickPlace === 'to'" class="pickwrap"><PlacePickerSheet which="to" :current="f.to" @select="onPickPlace" /></div>
        <!-- 구글 캘린더에 적혀 있던 장소 원문 — 도착지를 못 찾았거나 다르게 잡혔을 때 보고 고를 수 있게 -->
        <div v-if="f.gcalLoc" class="srw sub" style="font-size:12px;color:var(--sub)">캘린더 장소 · {{ f.gcalLoc }}</div>
        <div v-if="f.from && f.to" class="srw sub"><button type="button" class="link" @click="swapPlaces"><Icon name="swap" color="#4472B8" :size="14" /> 출발·도착 바꾸기</button></div>
        <label class="srw">
          <Icon name="cal" color="#5A6B86" :size="16" /><span class="sl">날짜</span>
          <span class="sv set num" style="position:relative">{{ dateText }}<input v-model="f.date" type="date" :min="today" class="hidden-input" aria-label="날짜" required /></span><Icon name="chev" color="#B8C5DA" :size="16" />
        </label>
        <label class="srw">
          <Icon name="clock" color="#5A6B86" :size="16" /><span class="sl">출발 시각</span>
          <!-- 시계 아이콘뿐 아니라 행 어디를 눌러도 시간 선택이 열리게 (label 을 누르면 이 input 의 click 으로 전달된다) -->
          <input v-model="f.time" type="time" class="sv set num timeinp" aria-label="출발 시각" required @click="$event.target.showPicker?.()" />
        </label>
      </div>

      <!-- ③ 경로 -->
      <div class="sgrp">
        <button type="button" class="srw" :disabled="candLoading || !f.from || !f.to" @click="findCandidates">
          <Icon name="route" color="#5A6B86" :size="16" /><span class="sl">경로</span>
          <span class="sv" :class="{ set: f.itinerary }">{{ f.itinerary ? `${minText(f.itinerary.totalMin)} · 환승 ${f.itinerary.transfers}회` : '선택' }}</span>
          <span class="act" :class="{ dim: candLoading || !f.from || !f.to }">{{ routeLabel }}</span>
        </button>
        <div v-if="candidates.length && !stale" class="cands">
          <div class="row" style="justify-content:space-between;padding:0 2px 4px">
            <span style="font-size:12px;font-weight:700;color:var(--cap)">이날 탈 경로 · 하나 선택</span>
            <span style="font-size:11px;color:var(--cap)">{{ f.source === 'KAKAO' ? '카카오맵' : f.source }}</span>
          </div>
          <div v-for="it in candidates" :key="it.id" class="cand" :class="{ on: isChosen(it) }">
            <button type="button" class="row" style="gap:10px;text-align:left;width:100%" @click="choose(it)">
              <Checkbox :on="!!isChosen(it)" />
              <span class="col" style="flex:1;min-width:0;gap:2px">
                <span style="display:flex;align-items:baseline;gap:6px"><b class="num" style="font-size:18px;font-weight:800;white-space:nowrap">{{ minText(it.totalMin) }}</b><span style="font-size:12px;color:var(--sub)">· {{ hhmm(it.arriveAt) }} 도착 · 환승 {{ it.transfers }}회{{ it.fare ? ' · ' + it.fare.toLocaleString() + '원' : '' }}</span></span>
                <span class="row" style="gap:3px;height:8px"><span v-for="(s, i) in segs(it)" :key="i" :style="`flex-grow:${s.grow};height:100%;border-radius:4px;background:${s.color}`"></span></span>
              </span>
              <Pill v-if="it.tag" :bg="it.tag === '우회 추천' ? '#E7DFF8' : '#DCE3F0'" :color="it.tag === '우회 추천' ? '#5B3FA6' : '#4472B8'" pill-style="padding:3px 8px;flex-shrink:0">{{ it.tag }}</Pill>
            </button>
            <LegList :legs="it.legs" compact />
          </div>
        </div>
        <div v-else-if="stale && candidates.length" class="srw sub" style="color:var(--sub);font-size:12px">장소가 바뀌었어요. "경로 찾기"를 다시 눌러 주세요.</div>
        <div v-else-if="!candidates.length" class="srw sub" style="color:var(--cap);font-size:12px">출발·도착을 고른 뒤 "경로 찾기"를 누르면 후보가 나와요</div>
      </div>

      <!-- ④ 알림 -->
      <div class="sgrp">
        <label class="srw">
          <Icon name="bell" color="#5A6B86" :size="16" /><span class="sl">미리 알림</span>
          <select class="sv set sel" :value="f.pre == null ? '' : f.pre" aria-label="미리 알림" @change="onPreChange">
            <option v-for="o in PRE_OPTIONS" :key="String(o[0])" :value="o[0] == null ? '' : o[0]">{{ o[1] }}</option>
          </select><Icon name="chev" color="#B8C5DA" :size="16" />
        </label>
        <div class="srw">
          <Icon name="bus" color="#5A6B86" :size="16" />
          <span class="col" style="gap:1px;min-width:0"><span class="sl">출발 알림</span><span style="font-size:11px;color:var(--cap)">나갈 시각보다 먼저 · {{ alarmPreview }}에 알림</span></span>
          <span class="row" style="margin-left:auto;gap:4px;flex-shrink:0">
            <button type="button" class="step" aria-label="5분 줄이기" @click="stepLead(-5)">−</button>
            <input v-model="f.lead" class="num leadinp" type="number" inputmode="numeric" min="0" max="120" aria-label="출발 알림 분" /><span style="font-size:13px;color:var(--sub)">분</span>
            <button type="button" class="step" aria-label="5분 늘리기" @click="stepLead(5)">+</button>
          </span>
        </div>
        <div class="srw">
          <span style="width:16px"></span><span class="sl">알림 받기</span>
          <TdyToggle :model-value="f.on !== false" label="알림 받기" style="margin-left:auto" @update:model-value="setOn" />
        </div>
      </div>
      <!-- ⑤ 구글 캘린더·톡캘린더에도 등록 — 연결한 적이 있는 캘린더만. 그 캘린더에서 가져온 일정은 원본을 건드리지 않으므로 없다 -->
      <div v-if="calLinks.length" class="sgrp">
        <div v-for="l in calLinks" :key="l.key" class="srw">
          <Icon name="cal" color="#5A6B86" :size="16" />
          <span class="col" style="gap:1px;min-width:0"><span class="sl">{{ l.label }}에도 등록</span><span style="font-size:11px;color:var(--cap)">저장하면 {{ l.label }}에 반영 · 일정을 지우면 거기서도 삭제</span></span>
          <TdyToggle :model-value="!!calOn[l.key]" :label="`${l.label}에도 등록`" style="margin-left:auto" @update:model-value="(v) => (calOn[l.key] = v)" />
        </div>
      </div>
      <p style="font-size:12px;color:var(--cap);line-height:1.5;margin:0 4px">일정은 내 계정에 저장돼요. 미리 알림·출발 알림은 루틴 알림과 같은 방식으로 와요 — 이 화면이 열려 있으면 화면에서 울리고, 설정에서 알림을 켠 브라우저에는 푸시로도 가요.</p>

      <button v-if="edit" type="button" class="sgrp delbtn" @click="remove">일정 삭제</button>
    </form>
  </div>
</template>

<style scoped>
.scroll > * { flex-shrink: 0; }
.topbar { justify-content: space-between; padding: 0 8px 10px; }
.tb { height: 40px; padding: 0 10px; font-size: 15px; color: var(--sub); }
.tb.save { font-weight: 800; color: var(--primary); }
.tb.save:disabled { color: var(--line); }
.title { border: 0; outline: none; background: transparent; font-family: inherit; font-size: 22px; font-weight: 800; letter-spacing: -.4px; color: var(--navy); padding: 0; width: 100%; }
.title::placeholder { color: #B8C5DA; font-weight: 700; }
.cdot { width: 24px; height: 24px; border-radius: 50%; flex-shrink: 0; }

/* 설정 행 그룹 (프로토타입 .sgrp / .srw) */
.sgrp { background: #fff; border-radius: 16px; display: flex; flex-direction: column; overflow: hidden; }
.srw { flex-shrink: 0; height: auto; display: flex; align-items: center; gap: 12px; min-height: 52px; padding: 6px 16px; border-top: 1px solid #F1F3F7; text-align: left; width: 100%; color: var(--navy); }
.sgrp > .srw:first-child { border-top: 0; }
button.srw:hover:not(:disabled) { background: #FAFBFC; }
.srw.open { background: #F7FAFF; }
.srw.sub { min-height: 0; padding: 4px 16px 12px 44px; border-top: 0; margin-top: -6px; }
.sl { font-size: 15px; flex-shrink: 0; }
.sv { margin-left: auto; font-size: 15px; color: var(--sub); text-align: right; min-width: 0; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.sv.set { color: var(--navy); font-weight: 500; }
.act { flex-shrink: 0; font-size: 13px; font-weight: 700; color: var(--primary); padding: 6px 10px; border-radius: 8px; background: #F0F5FC; }
.act.dim { color: var(--cap); background: var(--surf); }
.link { display: inline-flex; align-items: center; gap: 4px; font-size: 12px; font-weight: 700; color: var(--primary); }
.dot8 { width: 8px; height: 8px; border-radius: 50%; flex-shrink: 0; margin: 0 4px; }
.pickwrap { padding: 0 8px 8px; border-top: 1px solid #F1F3F7; }
/* 날짜: 글자 위에 투명한 date 입력을 덮어 클릭하면 브라우저 달력이 뜨게 */
.hidden-input { position: absolute; inset: 0; opacity: 0; width: 100%; height: 100%; cursor: pointer; }
.timeinp, .sel { border: 0; background: transparent; font-family: inherit; font-size: 15px; outline: none; cursor: pointer; padding: 0; }
.sel { appearance: none; -webkit-appearance: none; }
.step { width: 28px; height: 28px; border-radius: 8px; background: #F1F3F7; font-size: 16px; font-weight: 700; color: var(--body); }
.leadinp { width: 34px; border: 0; background: transparent; font-size: 15px; font-weight: 700; text-align: right; outline: none; font-family: inherit; color: var(--navy); -moz-appearance: textfield; appearance: textfield; }
.leadinp::-webkit-inner-spin-button, .leadinp::-webkit-outer-spin-button { -webkit-appearance: none; margin: 0; }

.cands { display: flex; flex-direction: column; gap: 8px; padding: 6px 12px 12px; border-top: 1px solid #F1F3F7; }
.cand { padding: 12px 14px; display: flex; flex-direction: column; gap: 6px; border-radius: 14px; border: 1.5px solid var(--line2); }
.cand.on { border-color: var(--primary); background: #F7FAFF; }
.delbtn { height: 50px; align-items: center; justify-content: center; font-size: 15px; font-weight: 700; color: #D9534F; flex-direction: row; }
.delbtn:hover { background: #FFF5F5; }
</style>
